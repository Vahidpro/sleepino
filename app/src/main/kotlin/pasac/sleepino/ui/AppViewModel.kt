package pasac.sleepino.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import pasac.sleepino.core.*
import pasac.sleepino.data.*
import pasac.sleepino.R
import pasac.sleepino.platform.ManualResult
import pasac.sleepino.platform.ReminderController
import pasac.sleepino.widgets.refreshWidgets
import java.time.*
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withLock

data class DashboardState(val config: Configuration, val now: Instant, val occurrence: SleepOccurrence?, val confirmed: Boolean, val nextWork: Span?, val today: TimeBudget, val week: TimeBudget, val days: List<Pair<LocalDate,TimeBudget>>, val history: List<BedtimeEntity>, val activeSession: ActiveSession?, val holidayRevision: Int = 0, val holidays: HolidayProvider? = null, val routines: List<RoutineEntity> = emptyList(), val dismissedMorningKey: String? = null, val thoughts: List<ThoughtNote> = emptyList())
@HiltViewModel class AppViewModel @Inject constructor(
 val store: ConfigurationStore, private val historyDao: HistoryDao, val holidays: HolidayRepository,
 val controller: ReminderController, private val backup: BackupManager, val clock: Clock,
 @param:ApplicationContext private val context: Context
): ViewModel() {
 private val dataMutex=kotlinx.coroutines.sync.Mutex()
 private val refresh = MutableStateFlow(0)
 private val dismissedMorning = MutableStateFlow<String?>(null)
 val message = MutableSharedFlow<Int>(extraBufferCapacity=8)
 private val deletions = Channel<BedtimeEntity>(Channel.UNLIMITED)
 val deletedRecords = deletions.receiveAsFlow()
 val pendingBackup = MutableStateFlow<Backup?>(null)

 private data class CombinedInputs(
  val config: Configuration,
  val history: List<BedtimeEntity>,
  val session: ActiveSession?,
  val revision: Int,
  val routines: List<RoutineEntity>,
  val dismissedMorningKey: String?,
  val thoughts: List<ThoughtNote>
 )

 @OptIn(ExperimentalCoroutinesApi::class)
 val state: StateFlow<DashboardState?> = combine(
  combine(store.configuration, historyDao.history(), store.activeSession, refresh) { config, history, session, revision ->
   listOf<Any?>(config, history, session, revision)
  },
  historyDao.routines(),
  dismissedMorning,
  store.thoughts
 ) { base, routines, dismissedKey, thoughts ->
  @Suppress("UNCHECKED_CAST")
  CombinedInputs(
   config = base[0] as Configuration,
   history = base[1] as List<BedtimeEntity>,
   session = base[2] as ActiveSession?,
   revision = base[3] as Int,
   routines = routines,
   dismissedMorningKey = dismissedKey,
   thoughts = thoughts
  )
 }.flatMapLatest { input ->
  val (config, history, session, revision, routines, dismissedKey, thoughts) = input
  flow {
   val zone = config.prefs.zone()
   var budgetDate: LocalDate? = null
   var budgets: Triple<TimeBudget,TimeBudget,List<Pair<LocalDate,TimeBudget>>>? = null
   while (currentCoroutineContext().isActive) {
    val now = clock.instant()
    val date = now.atZone(zone).toLocalDate()
    if (budgetDate != date) {
     val first = TimeEngine.weekStart(date,config.prefs.weekStart)
     val days = (0L..6L).map {
      val day = first.plusDays(it)
      day to TimeEngine.budget(config,day,1,now,holidays)
     }
     budgets = Triple(days.first { it.first == date }.second,TimeEngine.budget(config,first,7,now,holidays),days)
     budgetDate = date
    }
    val (today,week,days) = checkNotNull(budgets)
    val occurrence = TimeEngine.activeSleep(config,now)
    val active = session?.takeIf { it.key == occurrence?.key && it.scheduled == occurrence.start.toEpochMilli() }
    emit(DashboardState(config,now,occurrence,history.any { it.key == occurrence?.key },TimeEngine.activeOrNextWork(config,now,holidays),
     today.at(now),week.at(now),days,history,active,revision,holidays,routines,dismissedKey,thoughts))
    val clockNow = clock.millis()
    val displayNow = now.toEpochMilli()
    val nextMinute = displayNow - displayNow.mod(60_000L) + 60_000L
    val minuteDelay = (nextMinute - clockNow).coerceAtLeast(1L)
    val snoozeDelay = active?.snoozedUntil?.takeIf { it > displayNow }
     ?.let { (it - clockNow).coerceAtLeast(1L) }
    delay(minOf(minuteDelay,snoozeDelay ?: minuteDelay))
   }
  }
 }.flowOn(Dispatchers.Default).stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),null)

 init {
  viewModelScope.launch(Dispatchers.IO) {
   var first = true
   store.configuration.collect {
    controller.reconcile()
    if (!first) refreshWidgets(context)
    first = false
   }
  }
 }
 fun update(transform: (Configuration) -> Configuration) = action { store.update(transform) }
 fun confirm(onRecorded: (String) -> Unit = {}) = action { controller.confirm()?.let { withContext(Dispatchers.Main) { onRecorded(it) } } }
 fun undo(key: String) = action { controller.undo(key) }
 fun recordManual(
  date: LocalDate,
  minutes: Int,
  replace: Boolean,
  wakeConfirmed: Long? = null,
  quality: Int? = null,
  clearWake: Boolean = false,
  onDone: (ManualResult) -> Unit
 ) =
  action(onError = { onDone(ManualResult.Failed) }) {
   val result = controller.recordManual(date, minutes, replace, wakeConfirmed, quality, clearWake)
   withContext(Dispatchers.Main) { onDone(result) }
   when (result) {
    ManualResult.Saved -> message.emit(R.string.log_saved)
    ManualResult.Replaced -> message.emit(R.string.log_edited)
    else -> Unit
   }
  }
 fun deleteRecord(key: String) = action { controller.undo(key)?.let { deletions.send(it) } }
 fun restoreRecord(record: BedtimeEntity) = action { controller.restoreRecord(record) }
 fun snooze(minutes: Int) = action { if(!controller.snooze(minutes)) message.emit(pasac.sleepino.R.string.snooze_limit) }
 fun cancelSnooze(key: String) = action { controller.cancelSnooze(key) }
 fun toggleRoutine(ownerDate: LocalDate, itemId: String, done: Boolean) = action {
  if (done) historyDao.complete(RoutineEntity(ownerDate.toString(), itemId, clock.millis()))
  else historyDao.uncomplete(ownerDate.toString(), itemId)
 }
 fun recordWakeCheckIn(key: String, wakeConfirmedMillis: Long, quality: Int?, onDone: () -> Unit = {}) = action {
  if (controller.recordWakeCheckIn(key, wakeConfirmedMillis, quality)) {
   withContext(Dispatchers.Main) { onDone() }
   message.emit(R.string.morning_checkin_saved)
  }
 }
 fun dismissMorningCheckIn(key: String) { dismissedMorning.value = key }
 fun addThought(text: String, durationMinutes: Int) = action {
  val trimmed = text.trim()
  if (trimmed.isEmpty()) return@action
  val current = store.allThoughts()
  val note = ThoughtNote("thought_${clock.millis()}", clock.millis(), trimmed.take(1800), durationMinutes.coerceIn(1, 240))
  store.setThoughts(listOf(note) + current)
  message.emit(R.string.thinking_note_saved)
 }
 fun deleteThought(id: String) = action {
  store.setThoughts(store.allThoughts().filterNot { it.id == id })
 }
 fun resume() = action { refresh.update { it + 1 }; controller.reconcile() }
 fun export(uri: Uri) = action { context.contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use { it.write(backup.export()) }; message.emit(pasac.sleepino.R.string.success) }
 fun readBackup(uri: Uri) = action { pendingBackup.value = backup.validate(readBounded(uri,10_000_000)) }
 fun restore() = action { pendingBackup.value?.let { backup.restore(it); pendingBackup.value=null; refresh.update { revision -> revision + 1 }; message.emit(pasac.sleepino.R.string.success) } }
 fun importHolidays(uri: Uri) = action { holidays.install(readBounded(uri,2_000_000)); refresh.update { it + 1 }; controller.reconcile(); refreshWidgets(context); message.emit(pasac.sleepino.R.string.success) }
 fun reset() = action { backup.reset(); refresh.update { it + 1 } }
 private fun readBounded(uri: Uri, limit: Int): String = context.contentResolver.openInputStream(uri)!!.use { stream -> val out=java.io.ByteArrayOutputStream(); val chunk=ByteArray(8192); var total=0; while(true) { val n=stream.read(chunk); if(n<0) break; total+=n; require(total<=limit); out.write(chunk,0,n) }; out.toString("UTF-8") }
 private fun action(onError: () -> Unit = {}, block: suspend () -> Unit) {
  viewModelScope.launch(Dispatchers.IO) {
   try { dataMutex.withLock { block() } }
   catch (c: CancellationException) { throw c }
   catch (_: Exception) { withContext(Dispatchers.Main) { onError() }; message.emit(R.string.error) }
  }
 }
}

private fun TimeBudget.at(now: Instant): TimeBudget =
 copy(remainingFree=TimeEngine.remainingFree(freeSpans,now))
