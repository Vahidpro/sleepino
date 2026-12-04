package pasac.sleepino.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class WatchNight(
    val key: String,
    val scheduled: Long,
    val confirmedAt: Long?,
    val snoozedUntil: Long?,
    val snoozes: Int
) {
    fun matches(occurrence: SleepOccurrence): Boolean =
        key == occurrence.key && scheduled == occurrence.start.toEpochMilli()

    fun session(): ActiveSession = ActiveSession(key, scheduled, snoozedUntil, snoozes, completed = confirmedAt != null)
}

fun watchNight(occurrence: SleepOccurrence, session: ActiveSession?, confirmedAt: Long?): WatchNight {
    val scheduled = occurrence.start.toEpochMilli()
    val active = session?.takeIf { it.key == occurrence.key && it.scheduled == scheduled }
    return WatchNight(occurrence.key, scheduled, confirmedAt, active?.snoozedUntil, active?.snoozes ?: 0)
}

@Serializable
data class WatchPlan(
    val config: Configuration,
    val night: WatchNight?,
    val holidaysFrom: String,
    val holidaysThrough: String,
    val holidays: Set<String>
) {
    fun holidayProvider(): HolidayProvider {
        val first = LocalDate.parse(holidaysFrom)
        val last = LocalDate.parse(holidaysThrough)
        return object : HolidayProvider {
            override fun status(date: LocalDate, region: HolidayRegion): HolidayState = when {
                date.toString() in holidays -> HolidayState.HOLIDAY
                date in first..last -> HolidayState.WORKDAY
                else -> HolidayState.UNKNOWN
            }

            override fun getDataStatus(region: HolidayRegion, year: Int) =
                HolidayDataStatus(first, last, "phone", year in first.year..last.year)
        }
    }

    fun display(now: Instant, provider: HolidayProvider = holidayProvider()): BedtimeDisplay {
        val occurrence = TimeEngine.activeSleep(config, now)
        val current = occurrence?.let(::stateFor)
        return bedtimeDisplay(config, now, occurrence, current?.confirmedAt != null, current?.session(), provider)
    }

    fun stateFor(occurrence: SleepOccurrence): WatchNight = night?.takeIf { it.matches(occurrence) }
        ?: watchNight(occurrence, null, null)
}

@Serializable enum class WatchAction { CONFIRM, SNOOZE, CANCEL_SNOOZE, UNDO }
@Serializable data class WatchCommand(val action: WatchAction, val expected: WatchNight)

@Serializable
data class WatchRequest(
    val credential: String,
    val pairingCode: String? = null,
    val command: WatchCommand? = null,
    val version: Int = 1
)

@Serializable enum class WatchReplyStatus { OK, PAIRING_REJECTED, UNPAIRED, ACTION_REJECTED, INCOMPATIBLE }
@Serializable data class WatchReply(val status: WatchReplyStatus, val plan: WatchPlan? = null)

object WatchProtocol {
    val serviceId: UUID = UUID.fromString("cf285ada-c60e-4487-ae67-806521e55ebc")
    const val version = 1
    const val maxRequestBytes = 4_096
    const val maxReplyBytes = 2_000_000
    val json = Json { ignoreUnknownKeys = true }

    fun read(input: InputStream, maxBytes: Int): String = DataInputStream(input).let { stream ->
        val size = stream.readInt()
        if (size !in 1..maxBytes) throw IOException("Invalid watch message length")
        ByteArray(size).also(stream::readFully).decodeToString(throwOnInvalidSequence = true)
    }

    fun write(output: OutputStream, value: String, maxBytes: Int) {
        val bytes = value.encodeToByteArray()
        if (bytes.size !in 1..maxBytes) throw IOException("Invalid watch message length")
        DataOutputStream(output).apply {
            writeInt(bytes.size)
            write(bytes)
            flush()
        }
    }
}

data class WatchTileSlice(
    val start: Instant,
    val end: Instant,
    val display: BedtimeDisplay,
    // An adjusted target makes the renderer count only time outside future work spans.
    val clockTarget: Instant?
)

fun watchTileTimeline(plan: WatchPlan?, now: Instant, zone: ZoneId): List<WatchTileSlice> {
    val config = plan?.config ?: Configuration(prefs = Preferences(zoneId = zone.id, baseSleep = false))
    val scheduleZone = config.prefs.zone()
    val until = now.plus(Duration.ofHours(36))
    val dates = generateSequence(now.atZone(scheduleZone).toLocalDate()) { it.plusDays(1) }
        .takeWhile { it <= until.atZone(scheduleZone).toLocalDate() }.toList()
    val holidays = plan?.holidayProvider()
    val work = if (plan != null && holidays != null && !config.prefs.countWorkRemaining) {
        TimeEngine.merge(dates.flatMap { TimeEngine.resolvedDay(config, it, holidays) }.filter { it.kind == Kind.WORK })
    } else emptyList()

    val boundaries = buildSet {
        add(now)
        add(until)
        dates.forEach { date ->
            listOf(0, 5, 7, 11, 16, 18, 20).forEach { hour ->
                val local = date.atTime(hour, 0)
                add(local.atZone(scheduleZone).toInstant())
                scheduleZone.rules.getValidOffsets(local).forEach { add(local.toInstant(it)) }
            }
        }
        generateSequence(scheduleZone.rules.nextTransition(now)) { scheduleZone.rules.nextTransition(it.instant) }
            .takeWhile { it.instant < until }.forEach { add(it.instant) }
        TimeEngine.occurrences(config, now).forEach { sleep ->
            add(sleep.start.minus(windDownLead))
            add(sleep.start)
            add(sleep.end)
        }
        plan?.night?.snoozedUntil?.let { add(Instant.ofEpochMilli(it)) }
        work.forEach { add(it.start); add(it.end) }
    }.filter { it in now..until }.sorted()

    return boundaries.zipWithNext { start, end ->
        val display = if (plan != null && holidays != null) plan.display(start, holidays)
        else bedtimeDisplay(config, start, null, false, null, null)
        val clockTarget = when (display.stage) {
            BedtimeStage.OVERDUE -> display.target
            BedtimeStage.COUNTDOWN, BedtimeStage.WIND_DOWN, BedtimeStage.SNOOZED ->
                start.plus(display.duration).takeIf { display.duration > Duration.ZERO && work.none { start >= it.start && start < it.end } }
            BedtimeStage.RESTING, BedtimeStage.UNCONFIGURED -> null
        }
        WatchTileSlice(start, end, display, clockTarget)
    }
}
