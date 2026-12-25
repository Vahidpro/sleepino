package pasac.sleepino.ui

import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay
import pasac.sleepino.R
import pasac.sleepino.core.Preferences
import pasac.sleepino.core.SleepOccurrence
import java.time.Instant
import kotlin.math.roundToInt

private val burnInOffsets = listOf(
 Offset(0f, 0f),
 Offset(16f, -12f),
 Offset(-14f, 14f),
 Offset(12f, 16f),
 Offset(-16f, -10f),
 Offset(8f, -18f)
)

@Composable
fun NightstandOverlay(
 p: Preferences,
 now: Instant,
 occurrence: SleepOccurrence?,
 onDismiss: () -> Unit
) {
 val reduced = LocalReducedMotion.current
 val locale = LocalConfiguration.current.locales[0]
 var brightness by remember { mutableFloatStateOf(0.14f) }
 var showBrightnessPill by remember { mutableStateOf(false) }
 var showControls by remember { mutableStateOf(true) }
 var driftStep by remember { mutableIntStateOf(0) }

 // Periodically shift clock gently to prevent OLED burn-in
 LaunchedEffect(reduced) {
  if (reduced) return@LaunchedEffect
  while (true) {
   delay(60_000L)
   driftStep = (driftStep + 1) % burnInOffsets.size
  }
 }

 LaunchedEffect(showBrightnessPill, brightness) {
  if (showBrightnessPill) {
   delay(1500L)
   showBrightnessPill = false
  }
 }

 LaunchedEffect(showControls) {
  if (showControls) {
   delay(4500L)
   showControls = false
  }
 }

 val driftOffset by animateOffsetAsState(
  targetValue = if (reduced) Offset.Zero else burnInOffsets[driftStep],
  animationSpec = if (reduced) snap() else tween(durationMillis = 2400),
  label = "nightstand-burnin-drift"
 )
 val dimAlpha by animateFloatAsState(
  targetValue = 0.28f + 0.55f * ((brightness - 0.02f) / 0.43f).coerceIn(0f, 1f),
  animationSpec = enterSpec(reduced, MotionTokens.FastMs),
  label = "nightstand-dim-alpha"
 )

 Dialog(
  onDismissRequest = onDismiss,
  properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
 ) {
  val view = LocalView.current
  val window = remember(view) { (view.parent as? DialogWindowProvider)?.window }
  DisposableEffect(window) {
   val w = window
   val prevBrightness = w?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
   val hadKeepOn = ((w?.attributes?.flags ?: 0) and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
   w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
   onDispose {
    if (w != null) {
     if (!hadKeepOn) w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
     val lp = w.attributes
     lp.screenBrightness = prevBrightness
     w.attributes = lp
    }
   }
  }
  LaunchedEffect(window, brightness) {
   window?.let { w ->
    val lp = w.attributes
    lp.screenBrightness = brightness
    w.attributes = lp
   }
  }

  val clockInk = Color(0xFFFFD8A8).copy(alpha = dimAlpha)
  val mutedInk = Color(0xFFD6B996).copy(alpha = dimAlpha * 0.65f)

  Box(
   Modifier
    .fillMaxSize()
    .background(Color.Black)
    .pointerInput(Unit) {
     detectTapGestures { showControls = !showControls }
    }
    .pointerInput(Unit) {
     detectVerticalDragGestures { _, dragAmount ->
      val delta = -dragAmount / 900f
      brightness = (brightness + delta).coerceIn(0.02f, 0.45f)
      showBrightnessPill = true
     }
    }
    .windowInsetsPadding(WindowInsets.safeDrawing)
  ) {
   Column(
    Modifier
     .align(Alignment.Center)
     .offset {
      IntOffset(driftOffset.x.dp.roundToPx(), driftOffset.y.dp.roundToPx())
     }
     .padding(horizontal = 24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(10.dp)
   ) {
    Icon(Icons.Rounded.Bedtime, null, tint = mutedInk, modifier = Modifier.size(28.dp))
    OdometerText(
     text = clockText(now, p, locale),
     style = MaterialTheme.typography.displayLarge.copy(
      fontSize = 84.sp,
      fontWeight = FontWeight.Light,
      letterSpacing = 2.sp
     ),
     color = clockInk,
     label = "nightstand-clock"
    )
    occurrence?.let { occ ->
     Text(
      stringResource(R.string.nightstand_wake_at, clockText(occ.end, p, locale)),
      style = MaterialTheme.typography.titleMedium,
      color = mutedInk
     )
    }
   }

   AnimatedVisibility(
    visible = showBrightnessPill,
    enter = fadeIn(enterSpec(reduced, MotionTokens.FastMs)),
    exit = fadeOut(exitSpec(reduced, MotionTokens.FastMs)),
    modifier = Modifier.align(Alignment.TopCenter).padding(top = 20.dp)
   ) {
    Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.08f)) {
     val pct = ((brightness / 0.45f) * 100f).roundToInt().coerceIn(5, 100)
     Text(
      stringResource(R.string.nightstand_brightness, number(pct, p, locale)),
      Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
      style = MaterialTheme.typography.labelMedium,
      color = Color(0xFFFFE5C2).copy(alpha = 0.72f)
     )
    }
   }

   AnimatedVisibility(
    visible = showControls,
    enter = fadeIn(enterSpec(reduced, MotionTokens.FastMs)),
    exit = fadeOut(exitSpec(reduced, MotionTokens.FastMs)),
    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp, start = 20.dp, end = 20.dp)
   ) {
    Column(
     horizontalAlignment = Alignment.CenterHorizontally,
     verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
     Text(
      stringResource(R.string.nightstand_hint),
      style = MaterialTheme.typography.labelSmall,
      color = Color.White.copy(alpha = 0.36f),
      textAlign = TextAlign.Center
     )
     OutlinedButton(
      onClick = onDismiss,
      shape = CircleShape,
      colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFFE5C2).copy(alpha = 0.78f))
     ) {
      Icon(Icons.Rounded.Close, null, Modifier.size(16.dp))
      Spacer(Modifier.width(6.dp))
      Text(stringResource(R.string.exit_nightstand))
     }
    }
   }
  }
 }
}
