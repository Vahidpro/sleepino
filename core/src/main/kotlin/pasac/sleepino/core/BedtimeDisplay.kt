package pasac.sleepino.core

import java.time.Duration
import java.time.Instant

enum class SkyPhase {
    DAWN, MORNING, DAY, GOLDEN_HOUR, TWILIGHT, NIGHT, WIND_DOWN, OVERDUE, RESTING
}

fun resolveSkyPhase(
    hour: Int,
    confirmed: Boolean,
    pastBedtime: Boolean,
    snoozed: Boolean,
    windDown: Boolean
): SkyPhase = when {
    confirmed -> SkyPhase.RESTING
    pastBedtime && !snoozed -> SkyPhase.OVERDUE
    windDown || snoozed -> SkyPhase.WIND_DOWN
    hour in 5..6 -> SkyPhase.DAWN
    hour in 7..10 -> SkyPhase.MORNING
    hour in 11..15 -> SkyPhase.DAY
    hour in 16..17 -> SkyPhase.GOLDEN_HOUR
    hour in 18..19 -> SkyPhase.TWILIGHT
    else -> SkyPhase.NIGHT
}

enum class BedtimeStage { UNCONFIGURED, COUNTDOWN, WIND_DOWN, SNOOZED, OVERDUE, RESTING }

data class BedtimeDisplay(
    val stage: BedtimeStage,
    val phase: SkyPhase,
    val occurrence: SleepOccurrence?,
    val target: Instant?,
    val duration: Duration
) {
    val minutes: Long get() = if (stage == BedtimeStage.OVERDUE) duration.toMinutes()
        else (duration.toMillis() + 59_999) / 60_000
}

val windDownLead: Duration = Duration.ofMinutes(30)

fun bedtimeDisplay(
    config: Configuration,
    now: Instant,
    occurrence: SleepOccurrence?,
    confirmed: Boolean,
    session: ActiveSession?,
    holidays: HolidayProvider?
): BedtimeDisplay {
    val snoozedUntil = session
        ?.takeIf { occurrence != null && it.key == occurrence.key && it.scheduled == occurrence.start.toEpochMilli() && !it.completed && !confirmed }
        ?.snoozedUntil?.let(Instant::ofEpochMilli)?.takeIf { it > now }
    val pastBedtime = occurrence != null && now >= occurrence.start && !confirmed
    val windDown = occurrence != null && !confirmed && !pastBedtime && now >= occurrence.start.minus(windDownLead)
    val phase = resolveSkyPhase(now.atZone(config.prefs.zone()).hour, confirmed, pastBedtime, snoozedUntil != null, windDown)
    val stage = when {
        occurrence == null -> BedtimeStage.UNCONFIGURED
        confirmed -> BedtimeStage.RESTING
        snoozedUntil != null -> BedtimeStage.SNOOZED
        pastBedtime -> BedtimeStage.OVERDUE
        windDown -> BedtimeStage.WIND_DOWN
        else -> BedtimeStage.COUNTDOWN
    }
    val duration = if (confirmed) Duration.ZERO else TimeEngine.remainingToBedtime(config, now, occurrence, snoozedUntil, holidays)
    return BedtimeDisplay(stage, phase, occurrence, snoozedUntil ?: occurrence?.start, duration)
}
