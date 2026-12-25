package pasac.sleepino.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import pasac.sleepino.R
import pasac.sleepino.core.Preferences
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class ArcDragTarget { NONE, BEDTIME, WAKE, ARC }

internal fun sleepSpanMinutes(bedtime: Int, wake: Int): Int {
 val diff = (wake - bedtime).mod(1440)
 return if (diff == 0) 1440 else diff
}

private fun snap15(minutes: Int): Int = ((minutes + 7) / 15 * 15).mod(1440)

private fun minutesToAngleDeg(minutes: Int): Float = (minutes / 1440f) * 360f - 90f

private fun offsetToMinutes(pos: Offset, center: Offset): Int {
 val angleRad = atan2((pos.y - center.y).toDouble(), (pos.x - center.x).toDouble())
 val degFromTop = ((Math.toDegrees(angleRad) + 90.0) % 360.0 + 360.0) % 360.0
 return ((degFromTop / 360.0) * 1440.0).roundToInt().mod(1440)
}

@Composable
internal fun SleepArcDial(
 bedtimeMinutes: Int,
 wakeMinutes: Int,
 p: Preferences,
 onChange: (bedtime: Int, wake: Int) -> Unit,
 modifier: Modifier = Modifier
) {
 val context = LocalContext.current
 val locale = LocalConfiguration.current.locales[0]
 val haptic = LocalHapticFeedback.current
 val reduced = LocalReducedMotion.current
 val curBed by rememberUpdatedState(bedtimeMinutes)
 val curWake by rememberUpdatedState(wakeMinutes)
 val curOnChange by rememberUpdatedState(onChange)

 val sleepMin = sleepSpanMinutes(bedtimeMinutes, wakeMinutes)
 val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalLiquidGlass.current) 0.45f else 0.72f)
 val tickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
 val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
 val surfaceColor = MaterialTheme.colorScheme.surface

 var activeDrag by remember { mutableStateOf(ArcDragTarget.NONE) }
 var dragStartMinutes by remember { mutableIntStateOf(0) }
 var dragOrigBed by remember { mutableIntStateOf(0) }
 var dragOrigWake by remember { mutableIntStateOf(0) }

 val targetStartDeg = minutesToAngleDeg(bedtimeMinutes)
 val targetSweepDeg = (sleepMin / 1440f) * 360f
 val animStartDeg = remember { Animatable(targetStartDeg) }
 LaunchedEffect(targetStartDeg, activeDrag, reduced) {
  if (reduced || activeDrag != ArcDragTarget.NONE) {
   animStartDeg.snapTo(targetStartDeg)
  } else {
   val current = animStartDeg.value
   var delta = (targetStartDeg - current) % 360f
   if (delta > 180f) delta -= 360f
   if (delta < -180f) delta += 360f
   animStartDeg.animateTo(current + delta, enterSpec(false, MotionTokens.StandardMs))
  }
 }
 val animatedSweepDeg by animateFloatAsState(
  targetValue = targetSweepDeg,
  animationSpec = if (reduced || activeDrag != ArcDragTarget.NONE) snap() else enterSpec(false, MotionTokens.StandardMs),
  label = "arc-sweep-deg"
 )
 val bedHandleActive by animateFloatAsState(
  if (activeDrag == ArcDragTarget.BEDTIME) 1f else 0f,
  enterSpec(reduced, MotionTokens.FastMs),
  label = "arc-bed-handle"
 )
 val wakeHandleActive by animateFloatAsState(
  if (activeDrag == ArcDragTarget.WAKE) 1f else 0f,
  enterSpec(reduced, MotionTokens.FastMs),
  label = "arc-wake-handle"
 )

 Column(
  modifier.fillMaxWidth(),
  horizontalAlignment = Alignment.CenterHorizontally,
  verticalArrangement = Arrangement.spacedBy(6.dp)
 ) {
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
   Box(
    Modifier.size(232.dp),
    contentAlignment = Alignment.Center
   ) {
    Canvas(
     Modifier
      .fillMaxSize()
      .pointerInput(Unit) {
       detectDragGestures(
        onDragStart = { startPos ->
         val center = Offset(size.width / 2f, size.height / 2f)
         val radius = minOf(size.width, size.height) / 2f - 22.dp.toPx()
         val bedRad = Math.toRadians(minutesToAngleDeg(curBed).toDouble())
         val wakeRad = Math.toRadians(minutesToAngleDeg(curWake).toDouble())
         val bedPt = Offset(center.x + (cos(bedRad) * radius).toFloat(), center.y + (sin(bedRad) * radius).toFloat())
         val wakePt = Offset(center.x + (cos(wakeRad) * radius).toFloat(), center.y + (sin(wakeRad) * radius).toFloat())
         val hitPx = 38.dp.toPx()
         val dBed = (startPos - bedPt).getDistance()
         val dWake = (startPos - wakePt).getDistance()
         activeDrag = when {
          dBed <= hitPx && dBed <= dWake -> ArcDragTarget.BEDTIME
          dWake <= hitPx -> ArcDragTarget.WAKE
          else -> {
           val distCenter = (startPos - center).getDistance()
           if (distCenter in (radius - 32.dp.toPx())..(radius + 32.dp.toPx())) ArcDragTarget.ARC
           else ArcDragTarget.NONE
          }
         }
         dragStartMinutes = offsetToMinutes(startPos, center)
         dragOrigBed = curBed
         dragOrigWake = curWake
        },
        onDragEnd = { activeDrag = ArcDragTarget.NONE },
        onDragCancel = { activeDrag = ArcDragTarget.NONE },
        onDrag = { change, _ ->
         if (activeDrag == ArcDragTarget.NONE) return@detectDragGestures
         change.consume()
         val center = Offset(size.width / 2f, size.height / 2f)
         val posMinutes = offsetToMinutes(change.position, center)
         when (activeDrag) {
          ArcDragTarget.BEDTIME -> {
           val nextBed = snap15(posMinutes)
           val nextSpan = sleepSpanMinutes(nextBed, curWake)
           if (nextBed != curBed && nextSpan in 60..1200) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            curOnChange(nextBed, curWake)
           }
          }
          ArcDragTarget.WAKE -> {
           val nextWake = snap15(posMinutes)
           val nextSpan = sleepSpanMinutes(curBed, nextWake)
           if (nextWake != curWake && nextSpan in 60..1200) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            curOnChange(curBed, nextWake)
           }
          }
          ArcDragTarget.ARC -> {
           val delta = snap15(posMinutes - dragStartMinutes)
           val nextBed = (dragOrigBed + delta).mod(1440)
           val nextWake = (dragOrigWake + delta).mod(1440)
           if (nextBed != curBed || nextWake != curWake) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            curOnChange(nextBed, nextWake)
           }
          }
          ArcDragTarget.NONE -> Unit
         }
        }
       )
      }
    ) {
     val strokePx = 22.dp.toPx()
     val radius = size.minDimension / 2f - strokePx
     val topLeft = Offset(center.x - radius, center.y - radius)
     val arcSize = Size(radius * 2f, radius * 2f)

     // Base 24h ring track
     drawArc(
      color = trackColor,
      startAngle = 0f,
      sweepAngle = 360f,
      useCenter = false,
      topLeft = topLeft,
      size = arcSize,
      style = Stroke(width = strokePx, cap = StrokeCap.Round)
     )

     // Subtle 24-hour inner ticks
     val tickInner = radius - strokePx * 0.72f
     val tickOuter = radius - strokePx * 0.56f
     for (hr in 0 until 24) {
      val rad = ((-90f + hr * 15f) * PI / 180.0)
      val isCardinal = hr % 6 == 0
      val len = if (isCardinal) 1.35f else 1f
      drawLine(
       color = tickColor.copy(alpha = if (isCardinal) 0.75f else 0.30f),
       start = Offset(center.x + (cos(rad) * tickInner).toFloat(), center.y + (sin(rad) * tickInner).toFloat()),
       end = Offset(center.x + (cos(rad) * (tickInner + (tickOuter - tickInner) * len)).toFloat(), center.y + (sin(rad) * (tickInner + (tickOuter - tickInner) * len)).toFloat()),
       strokeWidth = (if (isCardinal) 2f else 1.2f).dp.toPx(),
       cap = StrokeCap.Round
      )
     }

     // Active sleep arc
     val startDeg = animStartDeg.value
     val sweepDeg = animatedSweepDeg
     drawArc(
      brush = Brush.sweepGradient(listOf(SleepColor, FreeColor, SleepColor)),
      startAngle = startDeg,
      sweepAngle = sweepDeg,
      useCenter = false,
      topLeft = topLeft,
      size = arcSize,
      style = Stroke(width = strokePx, cap = StrokeCap.Round)
     )

     // Bedtime (Moon) and Wake (Sun) handles
     fun drawHandle(deg: Float, accent: Color, activeAmt: Float) {
      val rad = deg * PI / 180.0
      val pt = Offset(center.x + (cos(rad) * radius).toFloat(), center.y + (sin(rad) * radius).toFloat())
      val haloR = (16f + 4f * activeAmt).dp.toPx()
      drawCircle(accent.copy(alpha = 0.22f + 0.12f * activeAmt), haloR, pt)
      drawCircle(surfaceColor, (11f + 1.5f * activeAmt).dp.toPx(), pt)
      drawCircle(accent, (7.5f + 1f * activeAmt).dp.toPx(), pt)
     }
     drawHandle(startDeg, SleepColor, bedHandleActive)
     drawHandle(startDeg + sweepDeg, ExerciseColor, wakeHandleActive)
    }

    // Cardinal 00 / 06 / 12 / 18 markers
    Text(
     number(if (p.clock24) "00" else "12", p, locale),
     Modifier.align(Alignment.TopCenter).padding(top = 36.dp),
     style = MaterialTheme.typography.labelSmall,
     color = labelColor
    )
    Text(
     number(if (p.clock24) "12" else "12", p, locale),
     Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp),
     style = MaterialTheme.typography.labelSmall,
     color = labelColor
    )
    Text(
     number(if (p.clock24) "06" else "6", p, locale),
     Modifier.align(Alignment.CenterEnd).padding(end = 36.dp),
     style = MaterialTheme.typography.labelSmall,
     color = labelColor
    )
    Text(
     number(if (p.clock24) "18" else "6", p, locale),
     Modifier.align(Alignment.CenterStart).padding(start = 36.dp),
     style = MaterialTheme.typography.labelSmall,
     color = labelColor
    )

    // Center live sleep duration readout
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
     AnimatedValueText(
      duration(context, sleepMin * 60L, p),
      style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
      color = MaterialTheme.colorScheme.onSurface,
      label = "arc-sleep-duration"
     )
     Text(
      stringResource(R.string.sleep),
      style = MaterialTheme.typography.labelSmall,
      color = labelColor
     )
    }
   }
  }
  Text(
   stringResource(R.string.sleep_drag_hint),
   style = MaterialTheme.typography.bodySmall,
   color = MaterialTheme.colorScheme.onSurfaceVariant
  )
 }
}

@Composable
internal fun QuickTimeCard(
 label: Int,
 minutes: Int,
 p: Preferences,
 modifier: Modifier = Modifier,
 onChange: (Int) -> Unit
) {
 val haptic = LocalHapticFeedback.current
 val bg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalLiquidGlass.current) 0.24f else 0.42f)
 Row(
  modifier
   .fillMaxWidth()
   .clip(RoundedCornerShape(18.dp))
   .background(bg)
   .padding(horizontal = 8.dp, vertical = 6.dp),
  verticalAlignment = Alignment.CenterVertically,
  horizontalArrangement = Arrangement.spacedBy(6.dp)
 ) {
  IconButton(
   onClick = {
    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    onChange((minutes - 15).mod(1440))
   },
   modifier = Modifier.size(44.dp)
  ) {
   Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(20.dp))
  }
  Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
   TimeButton(label = label, minutes = minutes, p = p, onChange = onChange)
  }
  IconButton(
   onClick = {
    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    onChange((minutes + 15).mod(1440))
   },
   modifier = Modifier.size(44.dp)
  ) {
   Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
  }
 }
}
