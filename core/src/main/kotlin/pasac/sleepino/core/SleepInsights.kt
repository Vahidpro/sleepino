package pasac.sleepino.core

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

private const val ON_TIME_TOLERANCE_MS = 900_000L
private const val SYNODIC_MONTH_SECONDS = 29.53058867 * 86_400.0
private val REFERENCE_NEW_MOON_EPOCH_SECONDS = Instant.parse("2000-01-06T18:14:00Z").epochSecond

data class SleepStreak(val current: Int, val best: Int, val activeToday: Boolean)

data class BedtimeTrendPoint(
    val date: LocalDate,
    val scheduledAxisMinutes: Int,
    val confirmedAxisMinutes: Int?,
    val deltaMinutes: Long?,
    val sleepDurationMinutes: Long?,
    val quality: Int?
)

data class TimelineSegment(
    val startFraction: Float,
    val endFraction: Float,
    val kind: Kind?,
    val start: Instant,
    val end: Instant
)

data class DailyTimeline(
    val date: LocalDate,
    val segments: List<TimelineSegment>,
    val caffeineCutoff: Instant?,
    val caffeineCutoffFraction: Float?,
    val nowFraction: Float?
)

fun isOnTimeRecord(record: SleepRecord): Boolean =
    !record.unscheduled && (record.confirmed - record.scheduled).absoluteValue <= ON_TIME_TOLERANCE_MS

fun computeStreak(
    config: Configuration,
    history: List<SleepRecord>,
    now: Instant
): SleepStreak {
    val zone = config.prefs.zone()
    val today = now.atZone(zone).toLocalDate()
    val byDate = history.associateBy { runCatching { LocalDate.parse(it.ownerDate) }.getOrNull() }
        .filterKeys { it != null }
        .mapKeys { it.key!! }

    val earliestDate = byDate.keys.minOrNull()
    var best = 0
    if (earliestDate != null && !earliestDate.isAfter(today)) {
        var run = 0
        var cursor: LocalDate = earliestDate
        while (!cursor.isAfter(today)) {
            val scheduled = TimeEngine.sleep(config, cursor)
            val record = byDate[cursor]
            if (scheduled != null) {
                if (record != null && isOnTimeRecord(record)) {
                    run++
                    if (run > best) best = run
                } else if (cursor < today || scheduled.start <= now) {
                    run = 0
                }
            }
            cursor = cursor.plusDays(1)
        }
    }

    val todayScheduled = TimeEngine.sleep(config, today)
    val todayRecord = byDate[today]
    val activeToday = todayScheduled != null && todayRecord != null && isOnTimeRecord(todayRecord)

    var current = 0
    if (earliestDate != null) {
        var cursor = today
        var started = false
        while (!cursor.isBefore(earliestDate)) {
            val scheduled = TimeEngine.sleep(config, cursor)
            val record = byDate[cursor]
            if (scheduled != null) {
                val onTime = record != null && isOnTimeRecord(record)
                if (!started && cursor == today && !onTime && scheduled.start > now) {
                    // Today's bedtime hasn't arrived yet; keep yesterday's streak alive.
                    cursor = cursor.minusDays(1)
                    continue
                }
                started = true
                if (onTime) {
                    current++
                } else {
                    break
                }
            }
            cursor = cursor.minusDays(1)
        }
    }

    return SleepStreak(current = current, best = maxOf(best, current), activeToday = activeToday)
}

/**
 * Maps local time-of-day onto a continuous noon-to-noon axis so bedtimes crossing midnight
 * plot adjacently without a 24-hour vertical discontinuity (12:00 -> 0, 23:30 -> 690, 00:30 -> 750).
 */
fun noonAxisMinutes(instant: Instant, zone: ZoneId): Int {
    val localTime = instant.atZone(zone).toLocalTime()
    val minuteOfDay = localTime.hour * 60 + localTime.minute
    return (minuteOfDay - 720).mod(1440)
}

fun buildBedtimeTrend(
    config: Configuration,
    history: List<SleepRecord>,
    endDate: LocalDate,
    days: Int = 14
): List<BedtimeTrendPoint> {
    require(days >= 1)
    val zone = config.prefs.zone()
    val byKey = history.associateBy { it.ownerDate }
    val startDate = endDate.minusDays(days - 1L)
    return buildList {
        var cursor = startDate
        while (!cursor.isAfter(endDate)) {
            val scheduled = TimeEngine.sleep(config, cursor)
            val record = byKey[cursor.toString()]
            if (scheduled != null || record != null) {
                val scheduledInstant = scheduled?.start ?: Instant.ofEpochMilli(record!!.scheduled)
                val confirmedInstant = record?.let { Instant.ofEpochMilli(it.confirmed) }
                val delta = if (record != null && !record.unscheduled) {
                    (record.confirmed - record.scheduled) / 60_000L
                } else null
                val durationMin = record?.wakeConfirmed?.let { wakeMs ->
                    ((wakeMs - record.confirmed) / 60_000L).takeIf { it in 30L..1440L }
                }
                add(
                    BedtimeTrendPoint(
                        date = cursor,
                        scheduledAxisMinutes = noonAxisMinutes(scheduledInstant, zone),
                        confirmedAxisMinutes = confirmedInstant?.let { noonAxisMinutes(it, zone) },
                        deltaMinutes = delta,
                        sleepDurationMinutes = durationMin,
                        quality = record?.quality
                    )
                )
            }
            cursor = cursor.plusDays(1)
        }
    }
}

/**
 * Computes a 0..100 bedtime consistency score from the mean absolute deviation of confirmed bedtimes.
 * 0 minutes deviation -> 100; 90+ minutes mean deviation -> 0.
 */
fun consistencyScore(points: List<BedtimeTrendPoint>): Int? {
    val values = points.mapNotNull { it.confirmedAxisMinutes }
    if (values.size < 2) return null
    val mean = values.average()
    val mad = values.map { (it - mean).absoluteValue }.average()
    return (100.0 - (mad * 100.0 / 90.0)).roundToInt().coerceIn(0, 100)
}

fun buildDailyTimeline(
    config: Configuration,
    date: LocalDate,
    now: Instant,
    holidays: HolidayProvider
): DailyTimeline {
    val zone = config.prefs.zone()
    val dayStart = date.atStartOfDay(zone).toInstant()
    val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant()
    val dayMillis = Duration.between(dayStart, dayEnd).toMillis().coerceAtLeast(1L).toDouble()

    fun fractionOf(instant: Instant): Float =
        (Duration.between(dayStart, instant).toMillis().toDouble() / dayMillis).toFloat().coerceIn(0f, 1f)

    val rawSpans = TimeEngine.resolvedDay(config, date, holidays)
    val assigned = mutableListOf<Span>()
    val colored = mutableListOf<TimelineSegment>()
    for (kind in listOf(Kind.SLEEP, Kind.WORK, Kind.EXERCISE, Kind.THINKING)) {
        val own = TimeEngine.subtract(TimeEngine.merge(rawSpans.filter { it.kind == kind }), assigned)
        assigned += own
        own.forEach { span ->
            TimeEngine.clip(span, dayStart, dayEnd)?.let { clipped ->
                colored += TimelineSegment(fractionOf(clipped.start), fractionOf(clipped.end), kind, clipped.start, clipped.end)
            }
        }
    }
    val freeSpans = TimeEngine.subtract(listOf(Span(dayStart, dayEnd, Kind.WORK)), assigned)
    freeSpans.forEach { span ->
        TimeEngine.clip(span, dayStart, dayEnd)?.let { clipped ->
            colored += TimelineSegment(fractionOf(clipped.start), fractionOf(clipped.end), null, clipped.start, clipped.end)
        }
    }
    val segments = colored.filter { it.end > it.start }.sortedBy { it.start }

    val caffeineCutoff = if (config.prefs.caffeineCutoffEnabled) {
        TimeEngine.sleep(config, date)?.start?.minus(Duration.ofHours(config.prefs.caffeineCutoffHours.toLong()))
    } else null
    val caffeineFraction = caffeineCutoff?.takeIf { !it.isBefore(dayStart) && !it.isAfter(dayEnd) }?.let(::fractionOf)
    val nowFraction = now.takeIf { !it.isBefore(dayStart) && !it.isAfter(dayEnd) }?.let(::fractionOf)

    return DailyTimeline(
        date = date,
        segments = segments,
        caffeineCutoff = caffeineCutoff,
        caffeineCutoffFraction = caffeineFraction,
        nowFraction = nowFraction
    )
}

fun pendingMorningCheckIn(
    config: Configuration,
    now: Instant,
    history: List<SleepRecord>,
    dismissedKey: String?
): SleepRecord? {
    val zone = config.prefs.zone()
    val localHour = now.atZone(zone).hour
    val nowMs = now.toEpochMilli()
    val candidate = history
        .filter { it.wakeConfirmed == null && it.key != dismissedKey }
        .filter {
            val elapsed = nowMs - it.confirmed
            elapsed in (2L * 3_600_000L)..(18L * 3_600_000L)
        }
        .maxByOrNull { it.confirmed } ?: return null

    val ownerDate = runCatching { LocalDate.parse(candidate.ownerDate) }.getOrNull()
    val scheduledEnd = ownerDate?.let { TimeEngine.sleep(config, it)?.end }
    val inSolarMorning = localHour in 5..11
    val inWakeWindow = scheduledEnd != null &&
        !now.isBefore(scheduledEnd.minus(Duration.ofHours(2))) &&
        !now.isAfter(scheduledEnd.plus(Duration.ofHours(6)))
    return candidate.takeIf { inSolarMorning || inWakeWindow }
}

/**
 * Returns the astronomical lunar synodic phase fraction in [0f, 1f):
 * 0.0 = new moon, 0.25 = first quarter, 0.5 = full moon, 0.75 = last quarter.
 */
fun lunarPhaseFraction(instant: Instant): Float {
    val elapsed = (instant.epochSecond - REFERENCE_NEW_MOON_EPOCH_SECONDS).toDouble()
    val raw = (elapsed / SYNODIC_MONTH_SECONDS) % 1.0
    val normalized = if (raw < 0.0) raw + 1.0 else raw
    return normalized.toFloat().coerceIn(0f, 0.999999f)
}
