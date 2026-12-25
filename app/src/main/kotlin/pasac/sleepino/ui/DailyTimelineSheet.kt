@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
package pasac.sleepino.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import pasac.sleepino.R
import pasac.sleepino.core.*
import java.time.Duration
import java.time.Instant
import java.util.Locale

@Composable
internal fun DailyTimelineCard(
 timeline: DailyTimeline,
 p: Preferences,
 locale: Locale,
 now: Instant,
 modifier: Modifier = Modifier,
 wrappedInPanel: Boolean = true
) {
 val reduced = LocalReducedMotion.current || LocalInspectionMode.current
 val reveal = remember { Animatable(if (reduced) 1f else 0f) }
 LaunchedEffect(timeline.date, reduced) {
  if (reduced) reveal.snapTo(1f)
  else {
   reveal.snapTo(0f)
   reveal.animateTo(1f, enterSpec(false, MotionTokens.ChartMs + 100))
  }
 }
 val content: @Composable ColumnScope.() -> Unit = {
  Row(
   Modifier.fillMaxWidth(),
   verticalAlignment = Alignment.CenterVertically,
   horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
   Text(stringResource(R.string.daily_timeline), Modifier.weight(1f), style = if (wrappedInPanel) MaterialTheme.typography.titleLarge else glassSheetTitleStyle())
   timeline.caffeineCutoff?.takeIf { p.caffeineCutoffEnabled }?.let { cutoff ->
    Surface(
     shape = CircleShape,
     color = WarningAmber.copy(alpha = 0.18f)
    ) {
     Row(
      Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp)
     ) {
      Icon(Icons.Rounded.LocalCafe, null, tint = WarningAmber, modifier = Modifier.size(13.dp))
      Text(clockText(cutoff, p, locale), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
     }
    }
   }
  }

  val barShape = RoundedCornerShape(12.dp)
  val surfaceBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
  val markerLineColor = MaterialTheme.colorScheme.onSurface
  // Always plot the 24h clock axis left-to-right (00:00 -> 24:00) for universal timeline legibility.
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
   Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Box(Modifier.fillMaxWidth().height(34.dp)) {
     Canvas(
      Modifier
       .fillMaxWidth()
       .height(22.dp)
       .align(Alignment.Center)
       .clip(barShape)
       .background(surfaceBg)
     ) {
      val drawWidth = size.width * reveal.value
      clipRect(right = drawWidth) {
       timeline.segments.forEach { seg ->
        val left = seg.startFraction * size.width
        val right = seg.endFraction * size.width
        val segColor = kindColor(seg.kind).copy(alpha = if (seg.kind == null) 0.42f else 0.90f)
        if (right > left) {
         drawRect(
          color = segColor,
          topLeft = Offset(left, 0f),
          size = Size(right - left, size.height)
         )
        }
       }
      }
      timeline.caffeineCutoffFraction?.let { frac ->
       val x = frac * size.width
       drawRoundRect(
        color = WarningAmber,
        topLeft = Offset(x - 2.dp.toPx(), 0f),
        size = Size(4.dp.toPx(), size.height),
        cornerRadius = CornerRadius(2.dp.toPx())
       )
      }
      timeline.nowFraction?.let { frac ->
       val x = frac * size.width
       drawRoundRect(
        color = markerLineColor,
        topLeft = Offset(x - 1.5.dp.toPx(), 0f),
        size = Size(3.dp.toPx(), size.height),
        cornerRadius = CornerRadius(1.5.dp.toPx())
       )
      }
     }
     // Small triangular/circular top pins for Caffeine and Now markers
     Canvas(Modifier.fillMaxSize()) {
      timeline.caffeineCutoffFraction?.let { frac ->
       drawCircle(WarningAmber, radius = 3.5.dp.toPx(), center = Offset(frac * size.width, 3.5.dp.toPx()))
      }
      timeline.nowFraction?.let { frac ->
       drawCircle(markerLineColor, radius = 3.5.dp.toPx(), center = Offset(frac * size.width, size.height - 3.5.dp.toPx()))
      }
     }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
     listOf(0, 6, 12, 18, 24).forEach { hr ->
      Text(
       number(if (p.clock24) hr.toString().padStart(2, '0') else if (hr == 0 || hr == 24) "12" else if (hr > 12) "${hr - 12}" else "$hr", p, locale),
       style = MaterialTheme.typography.labelSmall,
       color = MaterialTheme.colorScheme.onSurfaceVariant
      )
     }
    }
   }
  }

  val hasThinking = remember(timeline.segments) { timeline.segments.any { it.kind == Kind.THINKING } }
  FlowRow(
   Modifier.fillMaxWidth(),
   horizontalArrangement = Arrangement.spacedBy(14.dp),
   verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
   buildList<Kind?> {
    add(Kind.SLEEP); add(Kind.WORK); add(Kind.EXERCISE)
    if (hasThinking) add(Kind.THINKING)
    add(null)
   }.forEach { kind ->
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
     Box(Modifier.size(8.dp).clip(CircleShape).background(kindColor(kind).copy(alpha = if (kind == null) 0.5f else 1f)))
     Text(stringResource(kindTitle(kind)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
   }
  }

  val context = LocalContext.current
  timeline.caffeineCutoff?.takeIf { p.caffeineCutoffEnabled }?.let { cutoff ->
   val cutoffClock = clockText(cutoff, p, locale)
   val text = if (now.isBefore(cutoff)) {
    val remSec = Duration.between(now, cutoff).seconds
    stringResource(R.string.caffeine_last_in, duration(context, remSec, p), cutoffClock)
   } else {
    stringResource(R.string.caffeine_passed, cutoffClock)
   }
   Surface(
    shape = RoundedCornerShape(14.dp),
    color = WarningAmber.copy(alpha = if (now.isBefore(cutoff)) 0.14f else 0.08f)
   ) {
    Row(
     Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
     verticalAlignment = Alignment.CenterVertically,
     horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
     Icon(Icons.Rounded.LocalCafe, null, tint = WarningAmber, modifier = Modifier.size(18.dp))
     Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
   }
  }
 }

 if (wrappedInPanel) {
  Panel(modifier, content = content)
 } else {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
 }
}

@Composable
fun DailyTimelineSheet(
 s: DashboardState,
 onDismiss: () -> Unit
) {
 val p = s.config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val context = LocalContext.current
 val today = s.now.atZone(p.zone()).toLocalDate()
 val holidays = s.holidays ?: remember {
  object : HolidayProvider {
   override fun status(date: java.time.LocalDate, region: HolidayRegion) = HolidayState.WORKDAY
   override fun getDataStatus(region: HolidayRegion, year: Int) = HolidayDataStatus(null, null, "", true)
  }
 }
 val timeline = remember(s.config, today, s.now, holidays, s.holidayRevision) {
  buildDailyTimeline(s.config, today, s.now, holidays)
 }

 AppModalBottomSheet(onDismissRequest = onDismiss) {
  Column(
   Modifier
    .fillMaxWidth()
    .verticalScroll(rememberScrollState())
    .padding(horizontal = 22.dp)
    .padding(bottom = 28.dp),
   verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
   DailyTimelineCard(
    timeline = timeline,
    p = p,
    locale = locale,
    now = s.now,
    wrappedInPanel = false
   )

   AppDivider()

   FlowRow(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp)
   ) {
    val rows = listOf(
     Kind.SLEEP to (s.today.breakdown[Kind.SLEEP]?.seconds ?: 0L),
     Kind.WORK to (s.today.breakdown[Kind.WORK]?.seconds ?: 0L),
     Kind.EXERCISE to (s.today.breakdown[Kind.EXERCISE]?.seconds ?: 0L),
     Kind.THINKING to (s.today.breakdown[Kind.THINKING]?.seconds ?: 0L),
     null to s.today.free.seconds
    ).filter { (kind, sec) -> kind == null || kind == Kind.SLEEP || sec > 0L }

    rows.forEach { (kind, sec) ->
     Surface(
      shape = RoundedCornerShape(12.dp),
      color = kindColor(kind).copy(alpha = 0.14f)
     ) {
      Row(
       Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
       verticalAlignment = Alignment.CenterVertically,
       horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
       Box(Modifier.size(8.dp).clip(CircleShape).background(kindColor(kind)))
       Text(
        stringResource(R.string.category_summary, stringResource(kindTitle(kind)), duration(context, sec, p)),
        style = MaterialTheme.typography.labelMedium
       )
      }
     }
    }
   }
  }
 }
}
