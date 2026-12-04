package pasac.sleepino.wear

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import pasac.sleepino.core.BedtimeDisplay
import pasac.sleepino.core.BedtimeStage
import pasac.sleepino.core.WatchPlan

internal fun watchResources(context: Context, plan: WatchPlan?): Resources {
    val language = plan?.config?.prefs?.language?.takeIf { it != "system" } ?: return context.resources
    val locale = Locale.forLanguageTag(language)
    return context.createConfigurationContext(Configuration(context.resources.configuration).apply {
        setLocales(LocaleList(locale))
        setLocale(locale)
        setLayoutDirection(locale)
    }).resources
}

internal fun watchLocale(resources: Resources, plan: WatchPlan?): Locale {
    val language = plan?.config?.prefs?.language?.takeIf { it != "system" }
    return if (language != null) Locale.forLanguageTag(language) else resources.configuration.locales[0]
}

internal fun BedtimeDisplay.label(): Int = when (stage) {
    BedtimeStage.UNCONFIGURED -> R.string.no_plan
    BedtimeStage.COUNTDOWN -> R.string.until_bedtime
    BedtimeStage.WIND_DOWN -> R.string.wind_down
    BedtimeStage.SNOOZED -> R.string.snoozed
    BedtimeStage.OVERDUE -> R.string.past_bedtime
    BedtimeStage.RESTING -> R.string.sleep_confirmed
}

internal fun BedtimeDisplay.caption(resources: Resources, plan: WatchPlan?): String {
    if (stage == BedtimeStage.SNOOZED) {
        val time = target
        if (time != null) return resources.getString(R.string.snoozed_until, formatClock(time, resources, plan))
    }
    return resources.getString(label())
}

internal fun BedtimeDisplay.bedtimeClock(resources: Resources, plan: WatchPlan?): String? {
    val prefs = plan?.config?.prefs ?: return null
    val time = occurrence?.start ?: target ?: return null
    if (stage == BedtimeStage.RESTING || !prefs.showBedtime) return null
    return formatClock(time, resources, plan)
}

internal fun formatDuration(totalMinutes: Long, resources: Resources, plan: WatchPlan?): String {
    val locale = watchLocale(resources, plan)
    val clamped = totalMinutes.coerceAtLeast(0L)
    val hours = (clamped / 60).toInt()
    val minutes = (clamped % 60).toInt()
    val hoursDigits = hours.toString().inDigits(locale)
    val minutesDigits = minutes.toString().inDigits(locale)
    if (hours == 0) return resources.getQuantityString(R.plurals.bedtime_minutes, minutes, minutesDigits)
    val hoursText = resources.getQuantityString(R.plurals.bedtime_hours, hours, hoursDigits)
    if (minutes == 0) return hoursText
    val minutesText = resources.getQuantityString(R.plurals.bedtime_minutes, minutes, minutesDigits)
    return resources.getString(R.string.bedtime_time_parts, hoursText, minutesText)
}

internal fun formatClock(time: Instant, resources: Resources, plan: WatchPlan?): String {
    val prefs = plan?.config?.prefs
    val locale = watchLocale(resources, plan)
    val formatter = DateTimeFormatter.ofPattern(if (prefs?.clock24 == false) "h:mm a" else "HH:mm", locale)
    return formatter.withZone(prefs?.zone() ?: ZoneId.systemDefault()).format(time).inDigits(locale)
}

internal fun bedtimeProgress(display: BedtimeDisplay, plan: WatchPlan?): Float = when (display.stage) {
    BedtimeStage.UNCONFIGURED -> 0f
    BedtimeStage.RESTING -> 1f
    BedtimeStage.OVERDUE -> (display.minutes / 120f).coerceIn(0.14f, 1f)
    BedtimeStage.SNOOZED -> {
        val snoozeTotal = (plan?.config?.prefs?.snoozeMinutes ?: 10).coerceAtLeast(1).toFloat()
        (1f - display.minutes / snoozeTotal).coerceIn(0.12f, 0.96f)
    }
    BedtimeStage.COUNTDOWN, BedtimeStage.WIND_DOWN -> {
        val sleepMinutes = display.occurrence?.let { Duration.between(it.start, it.end).toMinutes() }
            ?.takeIf { it in 180..960 } ?: 480L
        val wakingMinutes = (1440L - sleepMinutes).coerceIn(480L, 1200L).toFloat()
        (1f - display.minutes / wakingMinutes).coerceIn(0.06f, 0.98f)
    }
}

internal fun String.inDigits(locale: Locale): String = if (locale.language != "fa") this else map { char ->
    char.digitToIntOrNull()?.let { "۰۱۲۳۴۵۶۷۸۹"[it] } ?: char
}.joinToString("")
