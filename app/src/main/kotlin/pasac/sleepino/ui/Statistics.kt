@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
package pasac.sleepino.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import pasac.sleepino.R
import pasac.sleepino.core.*
import pasac.sleepino.data.BedtimeEntity
import java.time.*
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.PI
import kotlin.math.absoluteValue
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class WeekReport(
 val records: List<BedtimeEntity>,
 val scheduled: List<SleepOccurrence>,
 val onTime: Int,
 val averageDelayMinutes: Long?,
 val projectedBudget: Pair<TimeBudget, List<Pair<LocalDate, TimeBudget>>>?,
 val streak: SleepStreak = SleepStreak(0, 0, false),
 val trend: List<BedtimeTrendPoint> = emptyList(),
 val consistency: Int? = null,
 val todayTimeline: DailyTimeline? = null,
 val avgSleepMinutes: Long? = null,
 val avgQuality: Double? = null
)

private enum class DayAdherenceStatus { ON_TIME, EARLY, LATE, OFF_SCHEDULE, MISSED, UPCOMING }

@Composable
fun StatisticsScreen(
 s: DashboardState,
 vm: AppViewModel,
 onBack: () -> Unit = {},
 onSettings: () -> Unit = {}
) {
 val p = s.config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val reduced = LocalReducedMotion.current
 var selectedWeekDay by rememberSaveable { mutableStateOf<Long?>(null) }
 var choosingWeek by rememberSaveable { mutableStateOf(false) }
 var entryDay by rememberSaveable { mutableStateOf<Long?>(null) }
 var editKey by rememberSaveable { mutableStateOf<String?>(null) }
 val currentWeek = TimeEngine.weekStart(s.now.atZone(p.zone()).toLocalDate(), p.weekStart)
 val first = selectedWeekDay?.let { TimeEngine.weekStart(LocalDate.ofEpochDay(it), p.weekStart) } ?: currentWeek
 val isCurrent = first == currentWeek
 fun selectWeek(week: LocalDate) { selectedWeekDay = week.takeUnless { it == currentWeek }?.toEpochDay() }

 var loadedReport by remember { mutableStateOf<Pair<LocalDate, WeekReport>?>(null) }
 LaunchedEffect(first, currentWeek, s.config, s.holidayRevision, s.history) {
  val computed = withContext(Dispatchers.Default) {
   val end = first.plusWeeks(1)
   val records = s.history.filter { record ->
    ensureActive()
    val date = LocalDate.parse(record.ownerDate)
    date in first..<end
   }
   val schedule = (0L..6L).mapNotNull { TimeEngine.sleep(s.config, first.plusDays(it)) }
   val scheduledRecords = records.filterNot { it.unscheduled }
   val onTime = scheduledRecords.count { (it.confirmed - it.scheduled).absoluteValue <= 900_000L }
   val average = scheduledRecords.takeIf { it.isNotEmpty() }
    ?.map { it.confirmed - it.scheduled }?.average()?.toLong()?.div(60_000L)
   val projected = if (first == currentWeek) null else {
    val at = (if (first < currentWeek) end else first).atStartOfDay(p.zone()).toInstant()
    val days = (0L..6L).map {
     val day = first.plusDays(it)
     day to TimeEngine.budget(s.config, day, 1, at, vm.holidays)
    }
    TimeEngine.budget(s.config, first, 7, at, vm.holidays) to days
   }
   val recordModels = s.history.map { it.record() }
   val streak = computeStreak(s.config, recordModels, s.now)
   val todayDate = s.now.atZone(p.zone()).toLocalDate()
   val trend = buildBedtimeTrend(s.config, recordModels, todayDate, days = 14)
   val consistency = consistencyScore(trend)
   val todayTimeline = buildDailyTimeline(s.config, todayDate, s.now, vm.holidays)
   val wakeRecords = records.filter { it.wakeConfirmed != null }
   val avgSleep = wakeRecords.mapNotNull { r ->
    r.wakeConfirmed?.let { ((it - r.confirmed) / 60_000L).takeIf { m -> m in 30L..1440L } }
   }.takeIf { it.isNotEmpty() }?.average()?.toLong()
   val avgQual = wakeRecords.mapNotNull { it.quality }.takeIf { it.isNotEmpty() }?.average()
   WeekReport(records, schedule, onTime, average, projected, streak, trend, consistency, todayTimeline, avgSleep, avgQual)
  }
  loadedReport = first to computed
 }
 val report = loadedReport?.second
 val reportIsCurrent = loadedReport?.first == currentWeek
 val records = report?.records.orEmpty()
 val budget = if (reportIsCurrent) s.week to s.days else report?.projectedBudget
 val expected = (report?.scheduled.orEmpty().filter { it.start <= s.now }.map { it.key }.toSet() +
  records.filterNot { it.unscheduled }.map { it.key }) - records.filter { it.unscheduled }.map { it.key }.toSet()
 val rate = if (expected.isEmpty()) null else report?.let { it.onTime * 100 / expected.size }

 val glass = LocalLiquidGlass.current
 val listState = rememberLazyListState()
 val reportContent: @Composable (PaddingValues) -> Unit = { padding ->
  LazyColumn(
   Modifier.fillMaxSize(),
   state = listState,
   contentPadding = padding,
   verticalArrangement = Arrangement.spacedBy(18.dp),
   horizontalAlignment = Alignment.CenterHorizontally
  ) {
   if (!glass) {
    item(key = "header", contentType = "header") {
     Row(
      Modifier.widthIn(max = 780.dp).fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically
     ) {
      IconButton(
       onClick = onBack,
       modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
      ) {
       AppIcon(Icons.AutoMirrored.Rounded.ArrowBack, R.string.back)
      }
      Text(
       stringResource(R.string.reports),
       Modifier.weight(1f).padding(horizontal = 4.dp),
       style = MaterialTheme.typography.headlineSmall
      )
      IconButton(
       onClick = onSettings,
       modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
      ) {
       AppIcon(Icons.Rounded.Settings, R.string.settings)
      }
     }
    }
   }
  item(key = "weeks", contentType = "week controls") {
   ReportWeekControls(
    first = first,
    isCurrent = isCurrent,
    isUpcoming = first > currentWeek,
    p = p,
    locale = locale,
    onSelect = ::selectWeek,
    onCurrent = { selectedWeekDay = null },
    onOpen = { choosingWeek = true }
   )
  }
  if (report == null || budget == null) {
   item(key = "loading", contentType = "loading") {
    CircularProgressIndicator(Modifier.padding(12.dp).then(if (reduced) Modifier else Modifier.animateItem()))
   }
  } else {
   val (week, days) = budget
   item(key = "adherence", contentType = "adherence") {
    AdherenceCard(
     days = days.map { it.first },
     records = records,
     scheduled = report.scheduled,
     onTime = report.onTime,
     expectedCount = expected.size,
     rate = rate,
     averageDelayMinutes = report.averageDelayMinutes,
     now = s.now,
     p = p,
     locale = locale,
     streak = report.streak,
     avgSleepMinutes = report.avgSleepMinutes,
     avgQuality = report.avgQuality,
     modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth().staggeredReveal(0).then(if (reduced) Modifier else Modifier.animateItem())
    )
   }
   if (report.trend.isNotEmpty()) {
    item(key = "trends", contentType = "trends") {
     SleepTrendCard(
      trend = report.trend,
      consistency = report.consistency,
      p = p,
      locale = locale,
      modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth().staggeredReveal(1).then(if (reduced) Modifier else Modifier.animateItem())
     )
    }
   }
   item(key = "weekly", contentType = "weekly") {
    WeeklyCard(
     budget = week,
     days = days,
     config = s.config,
     isCurrent = reportIsCurrent,
     modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth().staggeredReveal(2).then(if (reduced) Modifier else Modifier.animateItem())
    )
   }
   report.todayTimeline?.let { timeline ->
    item(key = "timeline", contentType = "timeline") {
     DailyTimelineCard(
      timeline = timeline,
      p = p,
      locale = locale,
      now = s.now,
      modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth().staggeredReveal(3).then(if (reduced) Modifier else Modifier.animateItem())
     )
    }
   }
   item(key = "history", contentType = "history") {
    BedtimeLogCard(
     records = records,
     scheduled = report.scheduled,
     now = s.now,
     p = p,
     locale = locale,
     onAdd = { date ->
      editKey = null
      entryDay = (date ?: ManualEntry.defaultDate(s.config, s.now)).toEpochDay()
     },
     onEdit = { record ->
      editKey = record.key
      entryDay = LocalDate.parse(record.ownerDate).toEpochDay()
     },
     modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth().staggeredReveal(4).then(if (reduced) Modifier else Modifier.animateItem())
    )
   }
  }
 }
 }
 if (glass) {
  val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
  val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  LiquidGlassScrollScreen(
   scrollTick = { listState.firstVisibleItemIndex * 100_000 + listState.firstVisibleItemScrollOffset },
   header = {
    LiquidGlassFloatingHeader(
     title = R.string.reports,
     onBack = onBack,
     modifier = Modifier.align(Alignment.TopCenter),
     trailing = {
      LiquidGlassIconButton(onClick = onSettings, tone = GlassTone.FLOATING_BAR) {
       AppIcon(
        Icons.Rounded.Settings,
        R.string.settings,
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(GlassMetrics.IconGlyphSize)
       )
      }
     }
    )
   }
  ) {
   reportContent(PaddingValues(start = 20.dp, top = statusTop + 68.dp, end = 20.dp, bottom = navBottom + 40.dp))
  }
 } else {
  reportContent(PaddingValues(start = 20.dp, top = 14.dp, end = 20.dp, bottom = 40.dp))
 }
 if (choosingWeek) {
  ReportWeekDialog(
   first = first,
   currentWeek = currentWeek,
   p = p,
   locale = locale,
   onSelect = ::selectWeek,
   onDismiss = { choosingWeek = false }
  )
 }
 entryDay?.let { epochDay ->
  val record = editKey?.let { key -> s.history.firstOrNull { it.key == key } }
  if (editKey == null || record != null) {
   ManualBedtimeSheet(
    date = LocalDate.ofEpochDay(epochDay),
    record = record,
    s = s,
    vm = vm,
    onSaved = { date ->
     val week = TimeEngine.weekStart(date, p.weekStart)
     if (week != first) selectWeek(week)
    },
    onDismiss = { entryDay = null; editKey = null }
   )
  }
 }
}

@Composable
internal fun AdherenceCard(
 days: List<LocalDate>,
 records: List<BedtimeEntity>,
 scheduled: List<SleepOccurrence>,
 onTime: Int,
 expectedCount: Int,
 rate: Int?,
 averageDelayMinutes: Long?,
 now: Instant,
 p: Preferences,
 locale: Locale,
 modifier: Modifier = Modifier,
 streak: SleepStreak = SleepStreak(0, 0, false),
 avgSleepMinutes: Long? = null,
 avgQuality: Double? = null
) {
 val reduced = LocalReducedMotion.current
 val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
 var inspectedDate by remember(days.firstOrNull()) { mutableStateOf<LocalDate?>(null) }
 var shownInspected by remember(days.firstOrNull()) { mutableStateOf<LocalDate?>(null) }
 if (inspectedDate != null) shownInspected = inspectedDate
 var lastAvgDelay by remember { mutableStateOf<Long?>(null) }
 if (averageDelayMinutes != null) lastAvgDelay = averageDelayMinutes

 Panel(modifier) {
  Text(stringResource(R.string.adherence), style = MaterialTheme.typography.titleLarge)
  Row(
   Modifier.fillMaxWidth(),
   verticalAlignment = Alignment.CenterVertically,
   horizontalArrangement = Arrangement.spacedBy(16.dp)
  ) {
   Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
    AnimatedProgressRing(
     progress = (rate ?: 0) / 100f,
     color = MaterialTheme.colorScheme.primary,
     trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
     strokeWidth = 6.dp,
     modifier = Modifier.fillMaxSize()
    )
    OdometerText(
     text = if (rate == null) "—" else number(rate, p, locale) + (if (locale.language == "fa") "٪" else "%"),
     style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
     color = MaterialTheme.colorScheme.primary,
     label = "adherence-rate"
    )
   }
   Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    AnimatedValueText(
     if (expectedCount == 0) stringResource(R.string.no_scheduled_nights)
     else stringResource(R.string.nights_on_time, number(onTime, p, locale), number(expectedCount, p, locale)),
     style = MaterialTheme.typography.titleSmall,
     label = "adherence-subtitle"
    )
    AnimatedVisibility(averageDelayMinutes != null, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
     val avg = lastAvgDelay ?: 0L
     val avgText = when {
      avg.absoluteValue <= 2L -> stringResource(R.string.avg_on_schedule)
      avg < -2L -> stringResource(R.string.avg_early, number(avg.absoluteValue, p, locale))
      else -> stringResource(R.string.avg_late, number(avg, p, locale))
     }
     AnimatedValueText(avgText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, label = "adherence-avg")
    }
   }
  }

  if (streak.best > 0 || avgSleepMinutes != null || avgQuality != null) {
   val context = LocalContext.current
   FlowRow(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
   ) {
    if (streak.best > 0) {
     BedtimeLabel(
      stringResource(R.string.streak_current, stringResource(R.string.streak_nights, number(streak.current, p, locale))),
      if (streak.current > 0) FreeColor else MaterialTheme.colorScheme.onSurfaceVariant
     )
     BedtimeLabel(
      stringResource(R.string.streak_best, stringResource(R.string.streak_nights, number(streak.best, p, locale))),
      MaterialTheme.colorScheme.primary
     )
    }
    avgSleepMinutes?.let { mins ->
     BedtimeLabel(stringResource(R.string.avg_sleep_duration, duration(context, mins * 60L, p)), SleepColor)
    }
    avgQuality?.let { q ->
     val formatted = String.format(Locale.US, "%.1f", q).let { number(it, p, locale) }
     BedtimeLabel(stringResource(R.string.avg_quality, formatted), qualityColor(q.roundToInt().coerceIn(1, 5)))
    }
   }
  }

  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
   days.forEachIndexed { index, date -> key(index) {
    val record = records.firstOrNull { it.ownerDate == date.toString() }
    val occurrence = scheduled.firstOrNull { it.owner == date }
    val status = when {
     record?.unscheduled == true -> DayAdherenceStatus.OFF_SCHEDULE
     record != null -> {
      val diff = record.confirmed - record.scheduled
      when {
       diff.absoluteValue <= 900_000L -> DayAdherenceStatus.ON_TIME
       diff < 0 -> DayAdherenceStatus.EARLY
       else -> DayAdherenceStatus.LATE
      }
     }
     occurrence != null && occurrence.start < now -> DayAdherenceStatus.MISSED
     else -> DayAdherenceStatus.UPCOMING
    }
    val tint = when (status) {
     DayAdherenceStatus.ON_TIME -> FreeColor
     DayAdherenceStatus.EARLY -> EarlyColor
     DayAdherenceStatus.LATE -> LateColor
     DayAdherenceStatus.OFF_SCHEDULE, DayAdherenceStatus.MISSED -> MaterialTheme.colorScheme.onSurfaceVariant
     DayAdherenceStatus.UPCOMING -> MaterialTheme.colorScheme.surfaceVariant
    }
    val glass = LocalLiquidGlass.current
    val glassTheme = LocalLiquidGlassTheme.current
    val cellBg by animateColorAsState(
     when (status) {
      DayAdherenceStatus.ON_TIME, DayAdherenceStatus.EARLY, DayAdherenceStatus.LATE, DayAdherenceStatus.OFF_SCHEDULE ->
       tint.copy(alpha = if (glass) 0.22f else 0.18f)
      DayAdherenceStatus.MISSED -> if (glass) {
       if (glassTheme.dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.44f)
      } else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
      DayAdherenceStatus.UPCOMING -> if (glass) {
       if (glassTheme.dark) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.26f)
      } else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f)
     },
     animationSpec = motionSpec(reduced),
     label = "adherence-day-bg"
    )
    val inspectable = status != DayAdherenceStatus.UPCOMING
    val isSelected = inspectedDate == date
    val cellAlpha by animateFloatAsState(
     if (status == DayAdherenceStatus.UPCOMING) 0.45f else 1f,
     enterSpec(reduced, MotionTokens.FastMs),
     label = "adherence-day-alpha"
    )
    val borderColor by animateColorAsState(
     when {
      isSelected -> MaterialTheme.colorScheme.primary
      glass -> Color.White.copy(alpha = if (glassTheme.dark) 0.16f else 0.72f)
      else -> Color.Transparent
     },
     enterSpec(reduced, MotionTokens.FastMs),
     label = "adherence-day-border-color"
    )
    val borderWidth by animateDpAsState(
     when {
      isSelected -> 1.5.dp
      glass -> 1.dp
      else -> 0.dp
     },
     enterSpec(reduced, MotionTokens.FastMs),
     label = "adherence-day-border-width"
    )
    val shape = RoundedCornerShape(if (glass) 16.dp else 14.dp)
    val dayNumber = number(if (isJalali(p, locale)) PersianDates.fromGregorian(date).day else date.dayOfMonth, p, locale)
    val weekdayLetter = date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale)
    val interactions = remember { MutableInteractionSource() }

    Surface(
     modifier = Modifier
      .weight(1f)
      .heightIn(min = 58.dp)
      .then(if (inspectable) Modifier.tactilePress(interactions, 0.94f) else Modifier)
      .clip(shape)
      .clickable(
       interactionSource = interactions,
       indication = LocalIndication.current,
       enabled = inspectable
      ) { inspectedDate = if (isSelected) null else date }
      .alpha(cellAlpha),
     shape = shape,
     color = cellBg,
     border = if (borderWidth > 0.dp) BorderStroke(borderWidth, borderColor) else null
    ) {
     Column(
      Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
     ) {
      Text(weekdayLetter, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Crossfade(dayNumber, animationSpec = enterSpec(reduced, MotionTokens.FastMs), label = "adherence-day-num") { shownDay ->
       Text(shownDay, Modifier.hideOutgoingContent(shownDay != dayNumber), style = MaterialTheme.typography.labelLarge)
      }
      AnimatedContent(
       targetState = status,
       transitionSpec = { swapTransform(reduced, MotionTokens.FastMs, scale = 0.6f) },
       label = "adherence-status"
      ) { shownStatus ->
       when (shownStatus) {
        DayAdherenceStatus.ON_TIME, DayAdherenceStatus.EARLY, DayAdherenceStatus.LATE, DayAdherenceStatus.OFF_SCHEDULE -> {
         Box(Modifier.size(6.dp).background(tint, CircleShape))
        }
        DayAdherenceStatus.MISSED -> {
         Box(Modifier.size(6.dp).border(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), CircleShape))
        }
        DayAdherenceStatus.UPCOMING -> {
         Spacer(Modifier.size(6.dp))
        }
       }
      }
     }
    }
   } }
  }

  FlowRow(
   Modifier.fillMaxWidth(),
   horizontalArrangement = Arrangement.spacedBy(12.dp),
   verticalArrangement = Arrangement.spacedBy(4.dp)
  ) {
   LegendDot(FreeColor, stringResource(R.string.on_time), filled = true)
   LegendDot(EarlyColor, stringResource(R.string.early), filled = true)
   LegendDot(LateColor, stringResource(R.string.late), filled = true)
   LegendDot(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), stringResource(R.string.missed), filled = false)
  }

  AnimatedVisibility(inspectedDate != null, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
   val activeDate = shownInspected
   if (activeDate != null) {
    AnimatedContent(
     targetState = activeDate,
     transitionSpec = { directionalSlideTransform(reduced, forward = targetState > initialState, isRtl = isRtl, slideFraction = 0.08f) },
     label = "adherence-inspect-banner"
    ) { date ->
     val record = records.firstOrNull { it.ownerDate == date.toString() }
     val occurrence = scheduled.firstOrNull { it.owner == date }
     val dayShort = dateText(date, p, locale, short = true)
     val weekdayShort = date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
     val header = "$weekdayShort, $dayShort"
     val line = if (record != null) {
      val planned = clockText(Instant.ofEpochMilli(record.scheduled), p, locale)
      val reported = clockText(Instant.ofEpochMilli(record.confirmed), p, locale)
      val base = if (record.unscheduled) {
       val time = stringResource(R.string.log_off_schedule_time, reported, planned)
       "$header · $time (${stringResource(R.string.log_off_schedule)})"
      } else {
       val diffMin = (record.confirmed - record.scheduled) / 60_000L
       val delta = when {
        diffMin.absoluteValue <= 15L -> stringResource(R.string.delta_on_time)
        diffMin < 0 -> stringResource(R.string.delta_early, number(diffMin.absoluteValue, p, locale))
        else -> stringResource(R.string.delta_late, number(diffMin, p, locale))
       }
       val arrow = stringResource(R.string.time_arrow, planned, reported)
       "$header · $arrow ($delta)"
      }
      if (record.snoozes > 0) "$base · ${stringResource(R.string.snoozed_count, number(record.snoozes, p, locale))}" else base
     } else if (occurrence != null) {
      stringResource(R.string.day_inspect_missed, header, clockText(occurrence.start, p, locale))
     } else ""
     if (line.isNotEmpty()) {
      val bannerModifier = Modifier.fillMaxWidth().hideOutgoingContent(date != activeDate)
      if (LocalLiquidGlass.current) {
       LiquidGlassSurface(bannerModifier, shape = RoundedCornerShape(16.dp), tone = GlassTone.INSET, cornerRadiusHint = 16.dp) {
        Text(
         line,
         Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
         style = MaterialTheme.typography.bodySmall,
         color = MaterialTheme.colorScheme.onSurface
        )
       }
      } else {
       Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = bannerModifier
       ) {
        Text(
         line,
         Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
         style = MaterialTheme.typography.bodySmall,
         color = MaterialTheme.colorScheme.onSurface
        )
       }
      }
     }
    }
   }
  }

  Text(
   stringResource(R.string.adherence_hint),
   style = MaterialTheme.typography.bodySmall,
   color = MaterialTheme.colorScheme.onSurfaceVariant
  )
 }
}

@Composable
private fun LegendDot(color: Color, label: String, filled: Boolean) {
 Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
  Box(
   Modifier.size(7.dp).then(
    if (filled) Modifier.background(color, CircleShape)
    else Modifier.border(1.5.dp, color, CircleShape)
   )
  )
  Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
 }
}

@Composable
internal fun WeeklyCard(
 budget: TimeBudget,
 days: List<Pair<LocalDate, TimeBudget>>,
 config: Configuration,
 isCurrent: Boolean,
 modifier: Modifier = Modifier
) {
 val context = LocalContext.current
 val p = config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val reduced = LocalReducedMotion.current
 val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
 var selectedDate by remember(days.firstOrNull()?.first) { mutableStateOf<LocalDate?>(null) }
 var lastSelected by remember(days.firstOrNull()?.first) { mutableStateOf<LocalDate?>(null) }
 if (selectedDate != null) lastSelected = selectedDate

 val workDuration = budget.breakdown[Kind.WORK] ?: Duration.ZERO
 val exerciseDuration = budget.breakdown[Kind.EXERCISE] ?: Duration.ZERO
 val thinkingDuration = budget.breakdown[Kind.THINKING] ?: Duration.ZERO
 val showWork = workDuration > Duration.ZERO || config.work.any { it.slots.isNotEmpty() }
 val showExercise = exerciseDuration > Duration.ZERO || config.exercise.any { it.slots.isNotEmpty() }
 val showThinking = thinkingDuration > Duration.ZERO || config.thinking.any { it.slots.isNotEmpty() }

 val visibleKinds = remember(showWork, showExercise, showThinking) {
  buildList<Kind?> {
   add(Kind.SLEEP)
   if (showWork) add(Kind.WORK)
   if (showExercise) add(Kind.EXERCISE)
   if (showThinking) add(Kind.THINKING)
   add(null)
  }
 }

 Panel(modifier) {
  Text(stringResource(R.string.report_week_budget), style = MaterialTheme.typography.titleLarge)

  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
   AnimatedContent(
    targetState = budget.free.seconds,
    transitionSpec = { verticalTickerTransform(reduced, increasing = targetState >= initialState, slideFraction = 0.16f) },
    label = "weekly-free-time"
   ) { seconds ->
    Text(
     stringResource(R.string.week_free_hero, duration(context, seconds, p)),
     Modifier.hideOutgoingContent(seconds != budget.free.seconds),
     style = MaterialTheme.typography.headlineLarge,
     color = MaterialTheme.colorScheme.secondary
    )
   }
   AnimatedVisibility(isCurrent, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
    AnimatedValueText(
     stringResource(R.string.report_week_remaining, duration(context, budget.remainingFree.seconds, p)),
     style = MaterialTheme.typography.bodySmall,
     color = MaterialTheme.colorScheme.onSurfaceVariant,
     label = "weekly-remaining"
    )
   }
  }

  Row(
   Modifier.fillMaxWidth().height(18.dp).clip(CircleShape).liquidBarSheen(CircleShape),
   horizontalArrangement = Arrangement.spacedBy(3.dp)
  ) {
   for (kind in visibleKinds) {
    val seconds = if (kind == null) budget.free.seconds else budget.breakdown[kind]?.seconds ?: 0L
    val segmentTitle = stringResource(kindTitle(kind))
    val weight by animateFloatAsState(seconds.toFloat(), animationSpec = enterSpec(reduced, MotionTokens.ChartMs), label = "budget-segment")
    if (weight > 0f) {
     Box(
      Modifier
       .weight(weight)
       .fillMaxHeight()
       .clip(RectangleShape)
       .background(kindColor(kind))
       .semantics {
        if (seconds > 0) contentDescription = "$segmentTitle: ${duration(context, seconds, p)}"
        else hideFromAccessibility()
       }
     )
    }
   }
  }

  FlowRow(
   Modifier.fillMaxWidth(),
   horizontalArrangement = Arrangement.spacedBy(16.dp),
   verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
   for (kind in visibleKinds) {
    val seconds = if (kind == null) budget.free.seconds else budget.breakdown[kind]?.seconds ?: 0L
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
     Box(Modifier.size(8.dp).clip(CircleShape).background(kindColor(kind)))
     AnimatedValueText(
      stringResource(R.string.category_summary, stringResource(kindTitle(kind)), duration(context, seconds, p)),
      style = MaterialTheme.typography.labelMedium,
      label = "weekly-legend-$kind"
     )
    }
   }
  }

  Row(
   Modifier.fillMaxWidth().height(92.dp),
   horizontalArrangement = Arrangement.spacedBy(8.dp),
   verticalAlignment = Alignment.Bottom
  ) {
   val today = LocalDate.now(p.zone())
   days.forEachIndexed { index, (date, day) -> key(index) {
    val isSelected = selectedDate == date
    val isToday = date == today
    val interactions = remember { MutableInteractionSource() }
    Column(
     Modifier
      .weight(1f)
      .fillMaxHeight()
      .tactilePress(interactions, 0.96f)
      .clip(RoundedCornerShape(10.dp))
      .clickable(interactionSource = interactions, indication = LocalIndication.current) {
       selectedDate = if (isSelected) null else date
      },
     horizontalAlignment = Alignment.CenterHorizontally,
     verticalArrangement = Arrangement.Bottom
    ) {
     val totalSec = Duration.between(day.start, day.end).seconds.coerceAtLeast(1L)
     val fraction = (day.free.seconds.toFloat() / totalSec).coerceIn(.02f, 1f)
     val height by animateDpAsState((fraction * 56 + 4).dp, animationSpec = enterSpec(reduced, MotionTokens.ChartMs), label = "daily-budget")
     val barColor by animateColorAsState(
      when {
       isSelected -> FreeColor
       isToday -> FreeColor.copy(alpha = 0.85f)
       else -> FreeColor.copy(alpha = 0.42f)
      },
      enterSpec(reduced, MotionTokens.FastMs),
      label = "daily-bar-color"
     )
     val borderColor by animateColorAsState(
      if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
      enterSpec(reduced, MotionTokens.FastMs),
      label = "daily-bar-border-color"
     )
     val borderWidth by animateDpAsState(if (isSelected) 1.5.dp else 0.dp, enterSpec(reduced, MotionTokens.FastMs), label = "daily-bar-border-w")
     val labelColor by animateColorAsState(
      if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
      enterSpec(reduced, MotionTokens.FastMs),
      label = "daily-bar-label"
     )
     val barCorner = if (LocalLiquidGlass.current) 8.dp else 7.dp
     val barShape = RoundedCornerShape(barCorner)
     Box(
      Modifier
       .fillMaxWidth(.65f)
       .height(height)
       .clip(barShape)
       .background(barColor)
       .liquidBarSheen(barShape)
       .then(if (borderWidth > 0.dp) Modifier.border(borderWidth, borderColor, barShape) else Modifier)
     )
     Spacer(Modifier.height(10.dp))
     Text(
      date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
      style = MaterialTheme.typography.labelMedium,
      fontWeight = if (isSelected) FontWeight.Bold else null,
      color = labelColor
     )
    }
   } }
  }

  AnimatedVisibility(selectedDate != null, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
   val activeDate = lastSelected
   if (activeDate != null) {
    AnimatedContent(
     targetState = activeDate,
     transitionSpec = { directionalSlideTransform(reduced, forward = targetState > initialState, isRtl = isRtl, slideFraction = 0.08f) },
     label = "weekly-day-banner"
    ) { date ->
     val day = days.firstOrNull { it.first == date }?.second
     if (day != null) {
      val header = "${date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)}, ${dateText(date, p, locale, short = true)}"
      val parts = buildList {
       add(stringResource(R.string.category_summary, stringResource(R.string.free), duration(context, day.free.seconds, p)))
       val sleepSec = day.breakdown[Kind.SLEEP]?.seconds ?: 0L
       if (sleepSec > 0L) add(stringResource(R.string.category_summary, stringResource(R.string.sleep), duration(context, sleepSec, p)))
       val dayWorkSec = day.breakdown[Kind.WORK]?.seconds ?: 0L
       if (dayWorkSec > 0L) add(stringResource(R.string.category_summary, stringResource(R.string.work), duration(context, dayWorkSec, p)))
       val dayExSec = day.breakdown[Kind.EXERCISE]?.seconds ?: 0L
       if (dayExSec > 0L) add(stringResource(R.string.category_summary, stringResource(R.string.exercise), duration(context, dayExSec, p)))
       val dayThinkSec = day.breakdown[Kind.THINKING]?.seconds ?: 0L
       if (dayThinkSec > 0L) add(stringResource(R.string.category_summary, stringResource(R.string.thinking), duration(context, dayThinkSec, p)))
      }
      val bannerModifier = Modifier.fillMaxWidth().hideOutgoingContent(date != activeDate)
      if (LocalLiquidGlass.current) {
       LiquidGlassSurface(bannerModifier, shape = RoundedCornerShape(16.dp), tone = GlassTone.INSET, cornerRadiusHint = 16.dp) {
        Text(
         "$header · ${parts.joinToString(" · ")}",
         Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
         style = MaterialTheme.typography.bodySmall
        )
       }
      } else {
       Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = bannerModifier
       ) {
        Text(
         "$header · ${parts.joinToString(" · ")}",
         Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
         style = MaterialTheme.typography.bodySmall
        )
       }
      }
     }
    }
   }
  }

  val footnote = if (budget.workdays > 0 || budget.holidaysAffectingWork > 0) {
   buildList {
    if (budget.workdays > 0) add(pluralStringResource(R.plurals.workdays_count, budget.workdays, number(budget.workdays, p, locale)))
    if (budget.holidaysAffectingWork > 0) add(pluralStringResource(R.plurals.holidays_off_count, budget.holidaysAffectingWork, number(budget.holidaysAffectingWork, p, locale)))
   }.joinToString(" · ")
  } else ""
  var lastFootnote by remember { mutableStateOf("") }
  if (footnote.isNotEmpty()) lastFootnote = footnote
  AnimatedVisibility(footnote.isNotEmpty(), enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
   AnimatedValueText(lastFootnote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, label = "weekly-footnote")
  }

  AnimatedVisibility(budget.uncertainDates.isNotEmpty(), enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
   Text(
    stringResource(R.string.holiday_unknown),
    Modifier.hideOutgoingContent(budget.uncertainDates.isEmpty()),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant
   )
  }
 }
}

@Composable
internal fun BedtimeLogCard(
 records: List<BedtimeEntity>,
 scheduled: List<SleepOccurrence>,
 now: Instant,
 p: Preferences,
 locale: Locale,
 onAdd: (LocalDate?) -> Unit,
 onEdit: (BedtimeEntity) -> Unit,
 modifier: Modifier = Modifier
) {
 val zone = p.zone()
 val today = now.atZone(zone).toLocalDate()
 val logged = records.associateBy { LocalDate.parse(it.ownerDate) }
  .filter { (date, record) -> date <= today && Instant.ofEpochMilli(record.confirmed) <= now }
 val missed = scheduled.filter { it.start < now && it.owner !in logged }.associateBy { it.owner }
 val nights = (logged.keys + missed.keys).sortedDescending()
 val summary = remember(logged, zone) {
  val times = logged.values.filterNot { it.unscheduled }.map {
   val time = Instant.ofEpochMilli(it.confirmed).atZone(zone)
   time.hour * 60 + time.minute
  }
  if (times.size >= 2) bedtimeSummary(times) else null
 }

 val reduced = LocalReducedMotion.current
 var lastSummary by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
 if (summary != null) lastSummary = summary

 Panel(modifier) {
  Row(
   Modifier.fillMaxWidth(),
   verticalAlignment = Alignment.CenterVertically,
   horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
   Text(stringResource(R.string.reported_history), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
   TextButton(onClick = { onAdd(null) }, modifier = Modifier.heightIn(min = 48.dp)) {
    AppIcon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(4.dp))
    Text(stringResource(R.string.log_add_manual))
   }
  }
  AnimatedVisibility(summary != null, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
   lastSummary?.let { (mean, earliest, latest) ->
    AnimatedValueText(
     stringResource(R.string.log_avg_range, minutesText(mean, p, locale), minutesText(earliest, p, locale), minutesText(latest, p, locale)),
     style = MaterialTheme.typography.bodySmall,
     color = MaterialTheme.colorScheme.onSurfaceVariant,
     label = "log-avg-range"
    )
   }
  }
  AnimatedContent(
   targetState = nights.isEmpty(),
   transitionSpec = { swapTransform(reduced) },
   label = "log-empty"
  ) { isEmpty ->
   if (isEmpty) {
    Text(
     stringResource(R.string.no_history),
     Modifier.hideOutgoingContent(!nights.isEmpty()),
     color = MaterialTheme.colorScheme.onSurfaceVariant
    )
   } else {
    val sizeMod = if (reduced || LocalInspectionMode.current) Modifier else Modifier.animateContentSize(enterSpec(false))
    Column(Modifier.hideOutgoingContent(nights.isEmpty()).then(sizeMod)) {
     nights.forEachIndexed { index, date -> key(date) {
      if (index > 0) {
       AppDivider(Modifier.padding(vertical = 10.dp))
      }
      val record = logged[date]
      AnimatedContent(
       targetState = record,
       transitionSpec = { swapTransform(reduced, MotionTokens.StandardMs, scale = 0.98f) },
       contentKey = { it != null },
       label = "log-row-$date"
      ) { shownRecord ->
       Box(Modifier.hideOutgoingContent((shownRecord != null) != (record != null))) {
        if (shownRecord != null) {
         RecordedBedtimeRow(date, shownRecord, p, locale) { onEdit(shownRecord) }
        } else {
         missed[date]?.let { occ ->
          MissedBedtimeRow(date, occ.start, p, locale) { onAdd(date) }
         }
        }
       }
      }
     } }
    }
   }
  }
 }
}

private fun bedtimeSummary(times: List<Int>): Triple<Int, Int, Int> {
 val minutesPerDay = 24 * 60
 val radiansPerMinute = 2 * PI / minutesPerDay
 val x = times.sumOf { cos(it * radiansPerMinute) }
 val y = times.sumOf { sin(it * radiansPerMinute) }
 val sorted = times.sorted()
 // The largest gap is the segment outside the reported range.
 val (end, start) = (sorted + (sorted.first() + minutesPerDay)).zipWithNext().maxBy { (a, b) -> b - a }
 val midpoint = (start + (end - start).mod(minutesPerDay) / 2).mod(minutesPerDay)
 val mean = if (x.absoluteValue + y.absoluteValue < 1e-9) midpoint
  else (atan2(y, x) / radiansPerMinute).roundToInt().mod(minutesPerDay)
 return Triple(mean, start.mod(minutesPerDay), end)
}

@Composable
internal fun bedtimeNightTitle(date: LocalDate, locale: Locale): String =
 stringResource(R.string.night_of, date.dayOfWeek.getDisplayName(TextStyle.FULL, locale))

@Composable
internal fun bedtimeNightDate(date: LocalDate, p: Preferences, locale: Locale): String {
 val year = if (isJalali(p, locale)) PersianDates.fromGregorian(date).year else date.year
 val fullDate = dateText(date, p, locale, short = true) + " " + number(year, p, locale)
 return stringResource(R.string.weekday_date, bedtimeNightTitle(date, locale), fullDate)
}

@Composable
private fun bedtimeStatusText(delayMs: Long, unscheduled: Boolean, p: Preferences, preview: Boolean = false): String = when {
 unscheduled -> stringResource(R.string.log_off_schedule)
 delayMs.absoluteValue <= 900_000L -> stringResource(R.string.log_on_time)
 else -> {
  val length = duration(LocalResources.current, delayMs.absoluteValue / 1000L, p)
  val label = if (delayMs < 0) {
   if (preview) R.string.log_early_preview else R.string.log_early
  } else {
   if (preview) R.string.log_late_preview else R.string.log_late
  }
  stringResource(label, length)
 }
}

@Composable
private fun bedtimeStatusColor(delayMs: Long, unscheduled: Boolean): Color = when {
 unscheduled -> MaterialTheme.colorScheme.onSurfaceVariant
 delayMs.absoluteValue <= 900_000L -> FreeColor
 delayMs < 0 -> EarlyColor
 else -> LateColor
}

@Composable
internal fun BedtimeStatusChip(delayMs: Long, unscheduled: Boolean, p: Preferences, preview: Boolean = false) {
 BedtimeLabel(bedtimeStatusText(delayMs, unscheduled, p, preview), bedtimeStatusColor(delayMs, unscheduled))
}

@Composable
internal fun BedtimeLabel(label: String, color: Color) {
 val glass = LocalLiquidGlass.current
 val theme = LocalLiquidGlassTheme.current
 val reduced = LocalReducedMotion.current
 val bgColor by animateColorAsState(color.copy(alpha = if (glass) 0.20f else 0.16f), enterSpec(reduced), label = "bedtime-label-bg")
 Surface(
  shape = if (glass) CircleShape else RoundedCornerShape(10.dp),
  color = bgColor,
  border = if (glass) BorderStroke(0.75.dp, Color.White.copy(alpha = if (theme.dark) 0.16f else 0.55f)) else null
 ) {
  AnimatedValueText(label, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, label = "bedtime-label-text")
 }
}

@Composable
private fun RecordedBedtimeRow(
 date: LocalDate,
 record: BedtimeEntity,
 p: Preferences,
 locale: Locale,
 onEdit: () -> Unit
) {
 val delayMs = record.confirmed - record.scheduled
 val color = bedtimeStatusColor(delayMs, record.unscheduled)
 val confirmed = Instant.ofEpochMilli(record.confirmed)
 val planned = clockText(Instant.ofEpochMilli(record.scheduled), p, locale)
 val slept = clockText(confirmed, p, locale)
 val times = if (record.unscheduled) {
  stringResource(R.string.log_off_schedule_time, slept, planned)
 } else stringResource(R.string.time_arrow, stringResource(R.string.log_planned, planned), stringResource(R.string.log_slept, slept))
 val nextDay = if (confirmed.atZone(p.zone()).toLocalDate() > date) stringResource(R.string.log_next_day) else null
 val snoozed = if (record.snoozes > 0) stringResource(R.string.snoozed_count, number(record.snoozes, p, locale)) else null
 val manual = if (record.manual) stringResource(R.string.log_manual) else null
 val status = bedtimeStatusText(delayMs, record.unscheduled, p)
 val description = listOfNotNull(bedtimeNightDate(date, p, locale), times, nextDay, status, snoozed, manual).joinToString(" · ")
 val interactions = remember { MutableInteractionSource() }
 Row(
  Modifier.fillMaxWidth().heightIn(min = 48.dp).tactilePress(interactions).clip(RoundedCornerShape(12.dp))
   .clickable(interactionSource = interactions, indication = LocalIndication.current, role = Role.Button, onClick = onEdit)
   .semantics(mergeDescendants = true) { contentDescription = description }
   .padding(vertical = 4.dp),
  verticalAlignment = Alignment.CenterVertically,
  horizontalArrangement = Arrangement.spacedBy(12.dp)
 ) {
  BedtimeDateBlock(date, p, locale, color)
  Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
   val neutral = MaterialTheme.colorScheme.onSurfaceVariant
   FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
    if (record.unscheduled) {
     BedtimeClock(Icons.Rounded.Bedtime, slept)
     Text("·", style = MaterialTheme.typography.bodySmall, color = neutral)
     BedtimeClock(Icons.Rounded.Schedule, planned)
    } else {
     BedtimeClock(Icons.Rounded.Schedule, planned)
     Text(stringResource(R.string.time_arrow, "", "").trim(), style = MaterialTheme.typography.bodySmall, color = neutral)
     BedtimeClock(Icons.Rounded.Bedtime, slept)
    }
   }
   FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    BedtimeLabel(status, color)
    if (nextDay != null) BedtimeLabel(nextDay, neutral)
    if (manual != null) BedtimeLabel(manual, neutral)
    if (snoozed != null) BedtimeLabel("⏰ $snoozed", neutral)
    val wakeMs = record.wakeConfirmed
    if (wakeMs != null) {
     val actualSec = ((wakeMs - record.confirmed) / 1000L).coerceAtLeast(0L)
     if (actualSec in 1800L..86400L) {
      BedtimeLabel(duration(LocalContext.current, actualSec, p), SleepColor)
     }
    }
    record.quality?.takeIf { it in 1..5 }?.let { q ->
     BedtimeLabel("${number(q, p, locale)}/5", qualityColor(q))
    }
   }
  }
 }
}

@Composable
private fun BedtimeClock(icon: ImageVector, time: String) {
 Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
  val color = MaterialTheme.colorScheme.onSurfaceVariant
  AppIcon(icon, null, tint = color, modifier = Modifier.size(16.dp))
  Text(time, style = MaterialTheme.typography.bodySmall, color = color)
 }
}

@Composable
private fun MissedBedtimeRow(date: LocalDate, start: Instant, p: Preferences, locale: Locale, onAdd: () -> Unit) {
 val color = MaterialTheme.colorScheme.onSurfaceVariant
 val planned = clockText(start, p, locale)
 val detail = stringResource(R.string.log_not_recorded, planned)
 val description = "${bedtimeNightDate(date, p, locale)} · $detail"
 Row(
  Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) { contentDescription = description },
  verticalAlignment = Alignment.CenterVertically,
  horizontalArrangement = Arrangement.spacedBy(12.dp)
 ) {
  BedtimeDateBlock(date, p, locale, color, missed = true)
  FlowRow(
   Modifier.weight(1f).alpha(0.75f),
   horizontalArrangement = Arrangement.spacedBy(6.dp),
   itemVerticalAlignment = Alignment.CenterVertically
  ) {
   Text(stringResource(R.string.missed), style = MaterialTheme.typography.bodySmall, color = color)
   BedtimeClock(Icons.Rounded.Schedule, planned)
  }
  TextButton(onClick = onAdd, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.log_record)) }
 }
}

@Composable
private fun BedtimeDateBlock(date: LocalDate, p: Preferences, locale: Locale, tint: Color, missed: Boolean = false) {
 val jalali = if (isJalali(p, locale)) PersianDates.fromGregorian(date) else null
 val month = jalali?.let { jalaliMonthName(it.month, locale) } ?: date.month.getDisplayName(TextStyle.SHORT, locale)
 val day = number(jalali?.day ?: date.dayOfMonth, p, locale)
 val weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
 val glass = LocalLiquidGlass.current
 val theme = LocalLiquidGlassTheme.current
 val reduced = LocalReducedMotion.current
 val blockColor by animateColorAsState(
  if (missed) Color.Transparent else tint.copy(alpha = if (glass) 0.20f else 0.16f),
  enterSpec(reduced),
  label = "date-block-bg"
 )
 val borderColor by animateColorAsState(
  when {
   missed -> tint.copy(alpha = 0.55f)
   glass -> Color.White.copy(alpha = if (theme.dark) 0.18f else 0.65f)
   else -> Color.Transparent
  },
  enterSpec(reduced),
  label = "date-block-border"
 )
 Surface(
  shape = RoundedCornerShape(if (glass) 14.dp else 12.dp),
  color = blockColor,
  border = if (missed || glass) BorderStroke(if (missed) 1.dp else 0.85.dp, borderColor) else null
 ) {
  Column(
   Modifier.widthIn(min = 66.dp, max = 96.dp).padding(horizontal = 6.dp, vertical = 6.dp),
   horizontalAlignment = Alignment.CenterHorizontally
  ) {
   Text(weekday, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
   Text("$day $month", style = MaterialTheme.typography.labelSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
  }
 }
}

@Composable
internal fun ReportWeekControls(
 first: LocalDate,
 isCurrent: Boolean,
 isUpcoming: Boolean,
 p: Preferences,
 locale: Locale,
 onSelect: (LocalDate) -> Unit,
 onCurrent: () -> Unit,
 onOpen: () -> Unit
) {
 val reduced = LocalReducedMotion.current
 val glass = LocalLiquidGlass.current
 val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
 Column(Modifier.widthIn(max = 780.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
  Row(
   Modifier.fillMaxWidth(),
   verticalAlignment = Alignment.CenterVertically,
   horizontalArrangement = Arrangement.spacedBy(if (glass) 8.dp else 0.dp)
  ) {
   if (glass) {
    LiquidGlassIconButton(onClick = { onSelect(first.minusWeeks(1)) }) {
     AppIcon(
      Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
      R.string.previous_week,
      tint = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.size(GlassMetrics.IconGlyphSize)
     )
    }
    LiquidGlassPill(
     modifier = Modifier.weight(1f).heightIn(min = GlassMetrics.ControlPillHeight),
     onClick = onOpen,
     contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
    ) {
     AppIcon(Icons.Rounded.DateRange, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
     Spacer(Modifier.width(8.dp))
     AnimatedContent(
      targetState = first,
      transitionSpec = { directionalSlideTransform(reduced, forward = targetState > initialState, isRtl = isRtl) },
      label = "week-range-glass"
     ) { weekFirst ->
      Text(
       weekRangeText(weekFirst, p, locale),
       modifier = Modifier.hideOutgoingContent(weekFirst != first),
       textAlign = TextAlign.Center,
       style = MaterialTheme.typography.labelLarge,
       maxLines = 2,
       overflow = TextOverflow.Ellipsis
      )
     }
    }
    LiquidGlassIconButton(onClick = { onSelect(first.plusWeeks(1)) }) {
     AppIcon(
      Icons.AutoMirrored.Rounded.KeyboardArrowRight,
      R.string.next_week,
      tint = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.size(GlassMetrics.IconGlyphSize)
     )
    }
   } else {
    val prevInt = remember { MutableInteractionSource() }
    val nextInt = remember { MutableInteractionSource() }
    val pillInt = remember { MutableInteractionSource() }
    IconButton(
     onClick = { onSelect(first.minusWeeks(1)) },
     interactionSource = prevInt,
     modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).pressScale(prevInt)
    ) {
     AppIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, R.string.previous_week)
    }
    Surface(
     onClick = onOpen,
     interactionSource = pillInt,
     modifier = Modifier.weight(1f).heightIn(min = 48.dp).pressScale(pillInt),
     shape = RoundedCornerShape(16.dp),
     color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
     Row(
      Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center
     ) {
      AppIcon(Icons.Rounded.DateRange, null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(8.dp))
      AnimatedContent(
       targetState = first,
       transitionSpec = { directionalSlideTransform(reduced, forward = targetState > initialState, isRtl = isRtl) },
       label = "week-range-classic"
      ) { weekFirst ->
       Text(
        weekRangeText(weekFirst, p, locale),
        modifier = Modifier.hideOutgoingContent(weekFirst != first),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
       )
      }
     }
    }
    IconButton(
     onClick = { onSelect(first.plusWeeks(1)) },
     interactionSource = nextInt,
     modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).pressScale(nextInt)
    ) {
     AppIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, R.string.next_week)
    }
   }
  }
  AnimatedVisibility(!isCurrent, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
   Row(
    Modifier.padding(top = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
   ) {
    androidx.compose.animation.AnimatedVisibility(isUpcoming, enter = pillEnter(reduced), exit = pillExit(reduced)) {
     Text(
      stringResource(R.string.upcoming_week),
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant
     )
    }
    TextButton(onClick = onCurrent) { Text(stringResource(R.string.this_week)) }
   }
  }
 }
}

@Composable
internal fun weekRangeText(first: LocalDate, p: Preferences, locale: Locale): String {
 val (start, end) = remember(first, p, locale) {
  val last = first.plusDays(6)
  val startYear = if (isJalali(p, locale)) PersianDates.fromGregorian(first).year else first.year
  val endYear = if (isJalali(p, locale)) PersianDates.fromGregorian(last).year else last.year
  val startLabel = dateText(first, p, locale, true)
  val endLabel = dateText(last, p, locale, true) + " " + number(endYear, p, locale)
  (if (startYear == endYear) startLabel else startLabel + " " + number(startYear, p, locale)) to endLabel
 }
 return stringResource(R.string.week_date_range, start, end)
}

@Composable
internal fun ReportWeekDialog(
 first: LocalDate,
 currentWeek: LocalDate,
 p: Preferences,
 locale: Locale,
 onSelect: (LocalDate) -> Unit,
 onDismiss: () -> Unit
) {
 if (isJalali(p, locale)) {
  JalaliDatePickerDialog(
   initialDate = first,
   p = p,
   locale = locale,
   highlightWeek = true,
   todayActionLabel = R.string.this_week,
   onSelect = { picked -> onSelect(TimeEngine.weekStart(picked, p.weekStart)) },
   onDismiss = onDismiss
  )
  return
 }
 val size = LocalWindowInfo.current.containerSize
 val compact = with(LocalDensity.current) { size.height.toDp() < 560.dp || size.width.toDp() < 360.dp }
 val years = DatePickerDefaults.YearRange
 val state = rememberDatePickerState(
  initialSelectedDateMillis = first.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
  yearRange = minOf(years.first, first.year, currentWeek.year)..maxOf(years.last, first.year, currentWeek.year),
  initialDisplayMode = if (compact) DisplayMode.Input else DisplayMode.Picker
 )
 val week = state.selectedDateMillis?.let { weekStartFromCalendarSelection(it, p.weekStart) }
 DatePickerDialog(
  onDismissRequest = onDismiss,
  confirmButton = {
   TextButton(onClick = { week?.let(onSelect); onDismiss() }, enabled = week != null) {
    Text(stringResource(R.string.done))
   }
  },
  dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
 ) {
  DatePicker(
   state = state,
   modifier = Modifier.verticalScroll(rememberScrollState()),
   title = { Text(stringResource(R.string.choose_week), Modifier.padding(start = 24.dp, top = 16.dp, end = 12.dp)) },
   headline = {
    if (week != null) {
     Text(
      weekRangeText(week, p, locale),
      Modifier.padding(start = 24.dp, end = 4.dp, bottom = 8.dp),
      style = MaterialTheme.typography.titleLarge
     )
    }
   },
   focusRequester = null
  )
 }
}

@Composable
internal fun JalaliDatePickerDialog(
 initialDate: LocalDate,
 p: Preferences,
 locale: Locale,
 highlightWeek: Boolean,
 todayActionLabel: Int,
 onSelect: (LocalDate) -> Unit,
 onDismiss: () -> Unit,
 maxDate: LocalDate? = null
) {
 val initialJalali = remember(initialDate) { PersianDates.fromGregorian(initialDate) }
 var jYear by remember { mutableIntStateOf(initialJalali.year) }
 var jMonth by remember { mutableIntStateOf(initialJalali.month) }
 var selectedDate by remember { mutableStateOf(initialDate) }
 val today = maxDate ?: remember(p.zoneId) { LocalDate.now(p.zone()) }
 val selectedWeek = remember(selectedDate, p.weekStart) { TimeEngine.weekStart(selectedDate, p.weekStart) }
 val weekdays = remember(p.weekStart) { List(7) { DayOfWeek.of((p.weekStart - 1 + it) % 7 + 1) } }
 val firstOfMonth = remember(jYear, jMonth) { PersianDates.toGregorian(jYear, jMonth, 1) }
 val daysInMonth = remember(jYear, jMonth) {
  when {
   jMonth <= 6 -> 31
   jMonth <= 11 -> 30
   else -> ChronoUnit.DAYS.between(PersianDates.newYear(jYear), PersianDates.newYear(jYear + 1)).toInt() - 336
  }
 }
 val reduced = LocalReducedMotion.current
 val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
 val currentMonthKey = jYear * 12 + (jMonth - 1)

 Dialog(onDismissRequest = onDismiss) {
  AppDialogSurface(
   shape = RoundedCornerShape(28.dp),
   modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth()
  ) {
   Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(
     stringResource(if (highlightWeek) R.string.choose_week else R.string.choose_date),
     style = MaterialTheme.typography.labelLarge,
     color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    AnimatedValueText(
     if (highlightWeek) weekRangeText(selectedWeek, p, locale) else dateText(selectedDate, p, locale),
     style = MaterialTheme.typography.titleLarge,
     label = "jalali-picked-header"
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
     IconButton(
      onClick = {
       if (jMonth == 1) { jYear -= 1; jMonth = 12 } else { jMonth -= 1 }
      },
      modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
     ) {
      AppIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, R.string.previous_week)
     }
     AnimatedContent(
      targetState = currentMonthKey,
      modifier = Modifier.weight(1f),
      transitionSpec = { directionalSlideTransform(reduced, forward = targetState > initialState, isRtl = isRtl) },
      label = "jalali-month-label"
     ) { monthKey ->
      val y = monthKey / 12
      val m = monthKey % 12 + 1
      Text(
       "${jalaliMonthName(m, locale)} ${number(y, p, locale)}",
       Modifier.fillMaxWidth().hideOutgoingContent(monthKey != currentMonthKey),
       textAlign = TextAlign.Center,
       style = MaterialTheme.typography.titleMedium
      )
     }
     IconButton(
      onClick = {
       if (jMonth == 12) { jYear += 1; jMonth = 1 } else { jMonth += 1 }
      },
      enabled = maxDate == null || firstOfMonth.plusDays(daysInMonth.toLong()) <= maxDate,
      modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
     ) {
      AppIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, R.string.next_week)
     }
    }
    Row(Modifier.fillMaxWidth()) {
     for (day in weekdays) {
      Text(
       day.getDisplayName(TextStyle.NARROW, locale),
       Modifier.weight(1f),
       textAlign = TextAlign.Center,
       style = MaterialTheme.typography.labelSmall,
       color = MaterialTheme.colorScheme.onSurfaceVariant
      )
     }
    }
    AnimatedContent(
     targetState = currentMonthKey,
     transitionSpec = { directionalSlideTransform(reduced, forward = targetState > initialState, isRtl = isRtl) },
     label = "jalali-month-grid"
    ) { monthKey ->
     val y = monthKey / 12
     val m = monthKey % 12 + 1
     val mFirst = remember(y, m) { PersianDates.toGregorian(y, m, 1) }
     val mDays = remember(y, m) {
      when {
       m <= 6 -> 31
       m <= 11 -> 30
       else -> ChronoUnit.DAYS.between(PersianDates.newYear(y), PersianDates.newYear(y + 1)).toInt() - 336
      }
     }
     val leading = (mFirst.dayOfWeek.value - p.weekStart + 7) % 7
     val rows = (leading + mDays + 6) / 7
     val activeMonth = monthKey == currentMonthKey
     Column(
      Modifier.fillMaxWidth().hideOutgoingContent(!activeMonth),
      verticalArrangement = Arrangement.spacedBy(4.dp)
     ) {
      for (row in 0 until rows) {
       Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (col in 0 until 7) {
         val dayNum = row * 7 + col - leading + 1
         if (dayNum !in 1..mDays) {
          Spacer(Modifier.weight(1f).height(40.dp))
         } else {
          val cellDate = mFirst.plusDays((dayNum - 1).toLong())
          val isSelected = if (highlightWeek) {
           cellDate >= selectedWeek && cellDate < selectedWeek.plusDays(7)
          } else {
           cellDate == selectedDate
          }
          val isToday = cellDate == today
          val cellBg by animateColorAsState(
           if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
           enterSpec(reduced, MotionTokens.FastMs),
           label = "jalali-cell-bg"
          )
          val cellInk by animateColorAsState(
           if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
           enterSpec(reduced, MotionTokens.FastMs),
           label = "jalali-cell-ink"
          )
          val cellInt = remember { MutableInteractionSource() }
          val cellEnabled = activeMonth && (maxDate == null || cellDate <= maxDate)
          Surface(
           onClick = { selectedDate = cellDate },
           enabled = cellEnabled,
           interactionSource = cellInt,
           modifier = Modifier.weight(1f).height(40.dp).tactilePress(cellInt, 0.94f),
           shape = RoundedCornerShape(10.dp),
           color = cellBg,
           border = if (isToday) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
          ) {
           Box(contentAlignment = Alignment.Center) {
            Text(
             number(dayNum, p, locale),
             style = MaterialTheme.typography.labelLarge,
             color = cellInk
            )
           }
          }
         }
        }
       }
      }
     }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
     TextButton(onClick = {
      val jd = PersianDates.fromGregorian(today)
      jYear = jd.year
      jMonth = jd.month
      selectedDate = today
     }) {
      Text(stringResource(todayActionLabel))
     }
     Spacer(Modifier.weight(1f))
     TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
     TextButton(onClick = { onSelect(selectedDate); onDismiss() }, enabled = maxDate == null || selectedDate <= maxDate) { Text(stringResource(R.string.done)) }
    }
   }
  }
 }
}

internal fun weekStartFromCalendarSelection(utcMillis: Long, firstDay: Int): LocalDate =
 TimeEngine.weekStart(Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate(), firstDay)

@Composable
internal fun SleepTrendCard(
 trend: List<BedtimeTrendPoint>,
 consistency: Int?,
 p: Preferences,
 locale: Locale,
 modifier: Modifier = Modifier
) {
 val reduced = LocalReducedMotion.current || LocalInspectionMode.current
 val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
 val drawProgress = remember { androidx.compose.animation.core.Animatable(if (reduced) 1f else 0f) }
 LaunchedEffect(trend, reduced) {
  if (reduced) drawProgress.snapTo(1f)
  else {
   drawProgress.snapTo(0f)
   drawProgress.animateTo(1f, enterSpec(false, MotionTokens.ChartMs + 140))
  }
 }
 var selectedIndex by remember(trend) { mutableStateOf<Int?>(null) }
 var shownIndex by remember(trend) { mutableStateOf<Int?>(null) }
 if (selectedIndex != null) shownIndex = selectedIndex

 val allAxis = remember(trend) {
  trend.flatMap { listOfNotNull(it.scheduledAxisMinutes, it.confirmedAxisMinutes) }
 }
 val minVal = remember(allAxis) { (allAxis.minOrNull() ?: 600) - 30 }
 val maxVal = remember(allAxis) { (allAxis.maxOrNull() ?: 780) + 30 }
 val range = (maxVal - minVal).coerceAtLeast(60).toFloat()

 Panel(modifier) {
  Row(
   Modifier.fillMaxWidth(),
   verticalAlignment = Alignment.CenterVertically,
   horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
   Text(stringResource(R.string.sleep_trends), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
   consistency?.let { score ->
    val tint = when {
     score >= 80 -> FreeColor
     score >= 55 -> EarlyColor
     else -> LateColor
    }
    BedtimeLabel(stringResource(R.string.consistency_score, number(score, p, locale)), tint)
   }
  }

  val schedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.50f)
  val neutralDotColor = MaterialTheme.colorScheme.onSurfaceVariant
  val lineColor = MaterialTheme.colorScheme.primary
  val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
  val surfaceBg = MaterialTheme.colorScheme.surface
  val count = trend.size.coerceAtLeast(1)

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
   Canvas(
    Modifier
     .fillMaxWidth()
     .height(168.dp)
     .pointerInput(trend) {
      detectTapGestures { offset ->
       if (trend.isEmpty() || size.width <= 0) return@detectTapGestures
       val padX = 12.dp.toPx()
       val innerW = (size.width - padX * 2f).coerceAtLeast(1f)
       val idx = (((offset.x - padX) / innerW) * (trend.size - 1).coerceAtLeast(1))
        .roundToInt()
        .coerceIn(0, trend.lastIndex)
       selectedIndex = if (selectedIndex == idx) null else idx
      }
     }
   ) {
    val padX = 12.dp.toPx()
    val padY = 14.dp.toPx()
    val innerW = (size.width - padX * 2f).coerceAtLeast(1f)
    val innerH = (size.height - padY * 2f).coerceAtLeast(1f)
    fun xOf(index: Int): Float = if (count == 1) size.width / 2f else padX + innerW * (index.toFloat() / (count - 1))
    fun yOf(axisMinutes: Int): Float = padY + innerH * (1f - ((axisMinutes - minVal).toFloat() / range).coerceIn(0f, 1f))

    // Subtle horizontal guide lines
    for (i in 0..2) {
     val y = padY + innerH * (i / 2f)
     drawLine(gridColor, Offset(padX, y), Offset(size.width - padX, y), strokeWidth = 1.dp.toPx())
    }

    // Dashed scheduled bedtime line
    val schedPath = Path()
    trend.forEachIndexed { idx, pt ->
     val pOff = Offset(xOf(idx), yOf(pt.scheduledAxisMinutes))
     if (idx == 0) schedPath.moveTo(pOff.x, pOff.y) else schedPath.lineTo(pOff.x, pOff.y)
    }
    drawPath(
     schedPath,
     color = schedColor,
     style = Stroke(
      width = 1.6.dp.toPx(),
      cap = StrokeCap.Round,
      join = StrokeJoin.Round,
      pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
     )
    )

    // Animated actual bedtime line clipped progressively left-to-right
    val clipRight = padX + innerW * drawProgress.value
    val confirmedPoints = trend.mapIndexedNotNull { idx, pt ->
     pt.confirmedAxisMinutes?.let { axis -> Triple(idx, pt, Offset(xOf(idx), yOf(axis))) }
    }
    if (confirmedPoints.size >= 2) {
     val actualPath = Path()
     confirmedPoints.forEachIndexed { i, (_, _, pos) ->
      if (i == 0) actualPath.moveTo(pos.x, pos.y) else actualPath.lineTo(pos.x, pos.y)
     }
     clipRect(right = clipRight) {
      drawPath(
       actualPath,
       color = lineColor,
       style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
      )
     }
    }

    // Points revealed as the line passes them
    confirmedPoints.forEach { (idx, pt, pos) ->
     if (pos.x <= clipRight + 2.dp.toPx()) {
      val dotColor = when {
       pt.deltaMinutes == null -> neutralDotColor
       pt.deltaMinutes!!.absoluteValue <= 15L -> FreeColor
       pt.deltaMinutes!! < 0L -> EarlyColor
       else -> LateColor
      }
      val isSel = selectedIndex == idx
      if (isSel) {
       drawCircle(dotColor.copy(alpha = 0.25f), radius = 10.dp.toPx(), center = pos)
      }
      drawCircle(surfaceBg, radius = (if (isSel) 6.5f else 5f).dp.toPx(), center = pos)
      drawCircle(dotColor, radius = (if (isSel) 4.8f else 3.6f).dp.toPx(), center = pos)
     }
    }
   }
  }

  AnimatedVisibility(selectedIndex != null, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
   val idx = shownIndex?.coerceIn(0, trend.lastIndex)
   if (idx != null) {
    val pt = trend[idx]
    val context = LocalContext.current
    val header = "${pt.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)}, ${dateText(pt.date, p, locale, short = true)}"
    val parts = buildList {
     add(header)
     val d = pt.deltaMinutes
     if (d != null) {
      add(
       when {
        d.absoluteValue <= 15L -> stringResource(R.string.delta_on_time)
        d < 0L -> stringResource(R.string.delta_early, number(d.absoluteValue, p, locale))
        else -> stringResource(R.string.delta_late, number(d, p, locale))
       }
      )
     } else if (pt.confirmedAxisMinutes == null) {
      add(stringResource(R.string.missed))
     }
     pt.sleepDurationMinutes?.let { mins ->
      add(duration(context, mins * 60L, p))
     }
     pt.quality?.let { q ->
      add("${number(q, p, locale)}/5")
     }
    }
    AnimatedContent(
     targetState = idx,
     transitionSpec = { directionalSlideTransform(reduced, forward = targetState > initialState, isRtl = isRtl, slideFraction = 0.08f) },
     label = "trend-inspect"
    ) { shownIdx ->
     val shape = RoundedCornerShape(if (LocalLiquidGlass.current) 16.dp else 12.dp)
     Surface(
      modifier = Modifier.fillMaxWidth().hideOutgoingContent(shownIdx != idx),
      shape = shape,
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
     ) {
      Text(
       parts.joinToString(" · "),
       Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
       style = MaterialTheme.typography.bodySmall,
       color = MaterialTheme.colorScheme.onSurface
      )
     }
    }
   }
  }

  Text(
   stringResource(R.string.consistency_hint),
   style = MaterialTheme.typography.bodySmall,
   color = MaterialTheme.colorScheme.onSurfaceVariant
  )
 }
}
