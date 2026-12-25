package pasac.sleepino.platform

import android.app.*
import android.content.*
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import pasac.sleepino.core.*
import pasac.sleepino.data.*
import pasac.sleepino.widgets.refreshWidgets
import java.time.*
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class ManualResult { Saved, Replaced, Future, Conflict, Failed }

@Singleton class ReminderController @Inject constructor(
 @param:ApplicationContext private val context: Context,
 private val store: ConfigurationStore, private val history: HistoryDao, private val clock: Clock,
 private val notices: Notifications, private val activity: DeviceActivity, val dnd: DndController
) {
 private val mutex = Mutex()
 private val alarm get() = context.getSystemService(AlarmManager::class.java)
 private fun pending(action: String, owner: String = "", key: String = "", fingerprint: Int = 0) = PendingIntent.getBroadcast(context,0,Intent(context,AlarmReceiver::class.java).setAction(action).putExtra("owner",owner).putExtra("event",key).putExtra("fingerprint",fingerprint),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
 private data class Candidate(val at: Instant, val owner: String, val key: String)
 private var nextDndAlarmAt: Instant? = null
 fun canBePrecise(): Boolean = Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()
 suspend fun reconcile() = mutex.withLock { scheduleLocked() }
 private suspend fun scheduleLocked(updateDnd: Boolean = true) {
  val config = store.get(); val now = clock.instant()
  // Leave a due DND alarm in place when a history edit skips applying DND state.
  if (!updateDnd && nextDndAlarmAt?.let { it <= now } == true) return
  alarm.cancel(pending(ACTION_ALARM))
  nextDndAlarmAt = null
  if (!config.prefs.notifications && !config.prefs.dnd) { if (updateDnd) dnd.setActive(false); return }
  val reported = history.all().associateBy { it.key }
  val stored = store.session()
  val candidates = mutableListOf<Candidate>()
  var dndActiveNow = false
  if(updateDnd && !config.prefs.dnd) dnd.setActive(false)
  for (occurrence in TimeEngine.occurrences(config,now)) {
   if (occurrence.key !in reported && config.prefs.notifications) {
    val session = stored?.takeIf { it.key == occurrence.key && it.scheduled == occurrence.start.toEpochMilli() }
    ReminderEngine.events(config,occurrence,session).filter { it.at > now }.forEach { candidates += Candidate(it.at,occurrence.key,it.key) }
   }
   if (config.prefs.dnd) {
    val reportedStart=reported[occurrence.key]?.takeUnless { it.manual }?.let {Instant.ofEpochMilli(it.confirmed)}
    val nominalStart=occurrence.start.plusSeconds(config.prefs.dndStartOffset * 60L)
    val start = minOf(nominalStart,reportedStart?:nominalStart).let { if(config.prefs.dndFollowsSnooze && stored?.key==occurrence.key && stored.snoozedUntil != null) maxOf(it,Instant.ofEpochMilli(stored.snoozedUntil!!)) else it }
    var end = TimeEngine.localInstant(start.atZone(config.prefs.zone()).toLocalDate(),config.prefs.dndEndMinutes,config.prefs.zone())
    if (end <= start) end = TimeEngine.localInstant(start.atZone(config.prefs.zone()).toLocalDate().plusDays(1),config.prefs.dndEndMinutes,config.prefs.zone())
    if (start > now) candidates += Candidate(start,occurrence.key,"dnd:start")
    if (end > now) candidates += Candidate(end,occurrence.key,"dnd:end")
    if (start <= now && now < end) dndActiveNow = true
   }
  }
  if(updateDnd && config.prefs.dnd) dnd.setActive(dndActiveNow)
  val next = candidates.minByOrNull { it.at } ?: return
  val pi = pending(ACTION_ALARM,next.owner,next.key,config.hashCode())
  try {
   if (config.prefs.preciseAlarms && canBePrecise()) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next.at.toEpochMilli(),pi)
   else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next.at.toEpochMilli(),pi)
  } catch (_: SecurityException) { alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next.at.toEpochMilli(),pi) }
  if (next.key.startsWith("dnd:")) nextDndAlarmAt = next.at
 }
 suspend fun fire(owner: String, key: String, fingerprint: Int) = mutex.withLock {
  val config = store.get(); val now = clock.instant()
  if (config.hashCode() == fingerprint) {
   if (key.startsWith("dnd:")) { if(config.prefs.dnd) dnd.setActive(key=="dnd:start") }
   else if (config.prefs.notifications && history.all().none { it.key == owner }) {
    val occurrence = runCatching { TimeEngine.sleep(config,LocalDate.parse(owner)) }.getOrNull()
    if (occurrence != null && now < occurrence.end) {
     val session = store.session()?.takeIf { it.key == owner && it.scheduled == occurrence.start.toEpochMilli() } ?: ActiveSession(owner,occurrence.start.toEpochMilli())
     val event = ReminderEngine.events(config,occurrence,session).firstOrNull { it.key == key }
     if (event != null && event.at <= now.plusSeconds(5)) {
      val coincident=ReminderEngine.events(config,occurrence,session).filter {it.at==event.at}
      val snapshot = if(config.prefs.smartReminders || config.prefs.distractionPackages.isNotEmpty()) activity.snapshot(now) else DeviceActivity.Snapshot(null,null)
      if(ReminderEngine.shouldEmit(event,config.prefs.smartReminders,snapshot.lastInteraction,now,config.prefs.inactivityMinutes)) notices.show(config,event,snapshot.foregroundPackage in config.prefs.distractionPackages)
      store.setSession(session.copy(emitted=session.emitted + coincident.map {it.key}))
     }
    }
   }
  }
  scheduleLocked()
 }
 suspend fun confirm(owner: String? = null, expected: WatchNight? = null): String? = mutex.withLock {
  val config = store.get(); val now = clock.instant()
  val occurrence = if(owner != null) TimeEngine.sleep(config,LocalDate.parse(owner)) else TimeEngine.activeSleep(config,now)
  if (occurrence == null) return@withLock null
  // A stale notification cannot confirm a different night.
  if (owner != null && TimeEngine.activeSleep(config,now)?.key != owner) return@withLock null
  if (expected != null && (now < occurrence.start.minus(windDownLead) || !matchesWatchNight(occurrence, expected))) return@withLock null
  val session = store.session()?.takeIf { it.key == occurrence.key } ?: ActiveSession(occurrence.key,occurrence.start.toEpochMilli())
  val inserted = history.confirm(BedtimeEntity(occurrence.key,occurrence.owner.toString(),occurrence.start.toEpochMilli(),now.toEpochMilli(),session.snoozes))
  if(inserted == -1L) return@withLock null
  store.setSession(session.copy(completed=true)); notices.dismiss()
  if(config.prefs.dnd) dnd.setActive(true)
  scheduleLocked(); refreshWidgets(context); occurrence.key
 }
 suspend fun recordManual(
  date: LocalDate,
  clockMinutes: Int,
  replace: Boolean,
  wakeConfirmed: Long? = null,
  quality: Int? = null,
  clearWake: Boolean = false
 ): ManualResult = mutex.withLock {
  val config = store.get(); val now = clock.instant()
  if (date > now.atZone(config.prefs.zone()).toLocalDate()) return@withLock ManualResult.Future
  val (scheduled, unscheduled) = ManualEntry.referenceBedtime(config, date)
  val confirmed = ManualEntry.resolve(config, date, clockMinutes)
  if (confirmed > now) return@withLock ManualResult.Future
  // Keep records compatible with backup validation, which requires positive epoch milliseconds.
  if (scheduled.toEpochMilli() <= 0 || confirmed.toEpochMilli() <= 0) return@withLock ManualResult.Failed
  val key = date.toString()
  val existing = history.find(key)
  if (existing != null && !replace) return@withLock ManualResult.Conflict
  val session = currentSession(config, now, key)
  val nextWake = if (clearWake) null else (wakeConfirmed ?: existing?.wakeConfirmed)?.takeIf { it > confirmed.toEpochMilli() }
  val nextQuality = if (clearWake) null else (quality ?: existing?.quality)?.takeIf { it in 1..5 }
  history.save(BedtimeEntity(key, key, scheduled.toEpochMilli(), confirmed.toEpochMilli(),
   existing?.snoozes ?: session?.snoozes ?: 0, manual = true, unscheduled = unscheduled,
   wakeConfirmed = nextWake, quality = nextQuality))
  session?.let { store.setSession(it.copy(completed = true)); notices.dismiss() }
  scheduleLocked(updateDnd = false); refreshWidgets(context)
  if (existing == null) ManualResult.Saved else ManualResult.Replaced
 }
 suspend fun undo(key: String, expected: WatchNight? = null): BedtimeEntity? = mutex.withLock {
  if (expected != null) {
   val occurrence = TimeEngine.activeSleep(store.get(), clock.instant()) ?: return@withLock null
   if (occurrence.key != key || !matchesWatchNight(occurrence, expected)) return@withLock null
  }
  val removed = history.find(key)
  history.undo(key)
  store.session()?.takeIf { it.key == key }?.let { store.setSession(it.copy(completed = false)) }
  scheduleLocked(updateDnd = removed?.manual != true); refreshWidgets(context)
  removed
 }
 suspend fun restoreRecord(record: BedtimeEntity) = mutex.withLock {
  if (history.confirm(record) == -1L) return@withLock
  currentSession(store.get(), clock.instant(), record.key)?.let {
   store.setSession(it.copy(completed = true)); notices.dismiss()
  }
  scheduleLocked(updateDnd = !record.manual); refreshWidgets(context)
 }
 suspend fun recordWakeCheckIn(key: String, wakeConfirmed: Long, quality: Int?): Boolean = mutex.withLock {
  val existing = history.find(key) ?: return@withLock false
  if (wakeConfirmed <= existing.confirmed || (quality != null && quality !in 1..5)) return@withLock false
  history.recordWakeCheckIn(key, wakeConfirmed, quality)
  refreshWidgets(context)
  true
 }
 private suspend fun currentSession(config: Configuration, now: Instant, key: String): ActiveSession? {
  val occurrence = TimeEngine.activeSleep(config, now)?.takeIf { it.key == key } ?: return null
  val scheduled = occurrence.start.toEpochMilli()
  return store.session()?.takeIf { it.key == key && it.scheduled == scheduled } ?: ActiveSession(key, scheduled)
 }
 suspend fun snooze(minutes: Int? = null, owner: String? = null, expected: WatchNight? = null): Boolean = mutex.withLock {
  val config = store.get(); val now = clock.instant()
  val occurrence = TimeEngine.activeSleep(config,now) ?: return@withLock false
  if (owner != null && owner != occurrence.key) return@withLock false
  if (expected != null && (now < occurrence.start.minus(windDownLead) || !matchesWatchNight(occurrence, expected))) return@withLock false
  if (history.all().any { it.key == occurrence.key }) return@withLock false
  val current = store.session()?.takeIf { it.key == occurrence.key && it.scheduled == occurrence.start.toEpochMilli() } ?: ActiveSession(occurrence.key,occurrence.start.toEpochMilli())
  val next = ReminderEngine.snooze(config,current,maxOf(now,occurrence.start),minutes ?: config.prefs.snoozeMinutes) ?: return@withLock false
  if(next.snoozedUntil!! >= occurrence.end.toEpochMilli()) return@withLock false
  store.setSession(next); notices.dismiss()
  if(config.prefs.dndFollowsSnooze) dnd.setActive(false)
  scheduleLocked(); refreshWidgets(context); true
 }
 suspend fun cancelSnooze(key: String, expected: WatchNight? = null): Boolean = mutex.withLock {
  val config = store.get()
  val now = clock.instant()
  val occurrence = TimeEngine.activeSleep(config,now) ?: return@withLock false
  if (occurrence.key != key || (expected != null && !matchesWatchNight(occurrence, expected))) return@withLock false
  val current = store.session()?.takeIf { it.key == key && it.scheduled == occurrence.start.toEpochMilli() }
   ?: return@withLock false
  val restored = ReminderEngine.cancelSnooze(current,now) ?: return@withLock false
  store.setSession(restored)
  scheduleLocked()
  refreshWidgets(context)
  true
 }

 private suspend fun matchesWatchNight(occurrence: SleepOccurrence, expected: WatchNight): Boolean =
  expected == watchNight(occurrence, store.session(), history.find(occurrence.key)?.confirmed)
 companion object { const val ACTION_ALARM = "pasac.sleepino.ALARM" }
}
