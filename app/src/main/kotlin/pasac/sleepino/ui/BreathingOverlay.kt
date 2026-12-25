package pasac.sleepino.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import pasac.sleepino.R
import pasac.sleepino.core.Preferences
import pasac.sleepino.core.SkyPhase
import pasac.sleepino.core.lunarPhaseFraction
import pasac.sleepino.platform.BreathSoundKind
import pasac.sleepino.platform.CalmAudioEngine
import pasac.sleepino.sky.SkyIllustration
import pasac.sleepino.sky.skyPalette
import java.time.Instant

private enum class BreathingPattern(
 val labelRes: Int,
 val inhaleSec: Int,
 val holdSec: Int,
 val exhaleSec: Int,
 val holdAfterSec: Int
) {
 RELAX_478(R.string.breathing_pattern_relax, 4, 7, 8, 0),
 BOX_4444(R.string.breathing_pattern_box, 4, 4, 4, 4),
 CALM_46(R.string.breathing_pattern_calm, 4, 0, 6, 0)
}

private enum class BreathPhase(val labelRes: Int) {
 INHALE(R.string.breathing_inhale),
 HOLD(R.string.breathing_hold),
 EXHALE(R.string.breathing_exhale)
}

@Composable
fun BreathingOverlay(
 p: Preferences,
 now: Instant,
 showGoToSleep: Boolean,
 onGoToSleep: () -> Unit,
 onDismiss: () -> Unit
) {
 val reduced = LocalReducedMotion.current
 val locale = LocalConfiguration.current.locales[0]
 val haptic = LocalHapticFeedback.current
 val palette = skyPalette(SkyPhase.WIND_DOWN)
 var pattern by remember { mutableStateOf(BreathingPattern.RELAX_478) }
 var running by remember { mutableStateOf(true) }
 var hapticsEnabled by remember { mutableStateOf(true) }
 var soundEnabled by remember { mutableStateOf(true) }
 var currentPhase by remember { mutableStateOf(BreathPhase.INHALE) }
 var secondsLeft by remember { mutableIntStateOf(pattern.inhaleSec) }
 var cycles by remember { mutableIntStateOf(0) }
 val breathProgress = remember { Animatable(0.25f) }
 val lunar = remember(now) { lunarPhaseFraction(now) }
 val audioScope = rememberCoroutineScope()
 val audioEngine = remember(audioScope) { CalmAudioEngine(audioScope) }
 DisposableEffect(audioEngine) {
  onDispose { audioEngine.release() }
 }
 LaunchedEffect(soundEnabled, running) {
  if (!soundEnabled || !running) audioEngine.stopBreath()
 }

 val breathEasing = remember { CubicBezierEasing(0.37f, 0f, 0.63f, 1f) }

 LaunchedEffect(pattern, running, reduced) {
  if (!running) {
   audioEngine.stopBreath()
   return@LaunchedEffect
  }
  suspend fun runHold(durationSec: Int) {
   if (durationSec <= 0) return
   currentPhase = BreathPhase.HOLD
   if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
   if (soundEnabled) audioEngine.playBreathPhase(BreathSoundKind.HOLD, durationSec)
   for (s in durationSec downTo 1) {
    secondsLeft = s
    delay(1000L)
   }
  }
  while (true) {
   currentPhase = BreathPhase.INHALE
   if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
   if (soundEnabled) audioEngine.playBreathPhase(BreathSoundKind.INHALE, pattern.inhaleSec)
   secondsLeft = pattern.inhaleSec
   if (reduced) {
    breathProgress.snapTo(1f)
    for (s in pattern.inhaleSec downTo 1) { secondsLeft = s; delay(1000L) }
   } else {
    var remaining = pattern.inhaleSec
    while (remaining > 0) {
     secondsLeft = remaining
     val target = (pattern.inhaleSec - remaining + 1).toFloat() / pattern.inhaleSec.toFloat()
     breathProgress.animateTo(target, tween(1000, easing = LinearEasing))
     remaining--
    }
   }

   runHold(pattern.holdSec)

   currentPhase = BreathPhase.EXHALE
   if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
   if (soundEnabled) audioEngine.playBreathPhase(BreathSoundKind.EXHALE, pattern.exhaleSec)
   secondsLeft = pattern.exhaleSec
   if (reduced) {
    breathProgress.snapTo(0f)
    for (s in pattern.exhaleSec downTo 1) { secondsLeft = s; delay(1000L) }
   } else {
    var remaining = pattern.exhaleSec
    while (remaining > 0) {
     secondsLeft = remaining
     val target = (remaining - 1).toFloat() / pattern.exhaleSec.toFloat()
     breathProgress.animateTo(target, tween(1000, easing = breathEasing))
     remaining--
    }
   }

   runHold(pattern.holdAfterSec)
   cycles++
  }
 }

 Dialog(
  onDismissRequest = onDismiss,
  properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
 ) {
  Box(
   Modifier
    .fillMaxSize()
    .overlayEntryMotion()
    .background(Brush.verticalGradient(listOf(palette.top, palette.mid, palette.bottom)))
  ) {
   SkyIllustration(
    phase = SkyPhase.WIND_DOWN,
    reduced = reduced,
    modifier = Modifier.fillMaxSize(),
    lunarPhase = lunar,
    breathingScale = breathProgress.value,
    interactive = p.interactiveSky
   )

   Column(
    Modifier
     .fillMaxSize()
     .windowInsetsPadding(WindowInsets.safeDrawing)
     .padding(horizontal = 20.dp, vertical = 14.dp),
    horizontalAlignment = Alignment.CenterHorizontally
   ) {
    Row(
     Modifier.fillMaxWidth(),
     verticalAlignment = Alignment.CenterVertically,
     horizontalArrangement = Arrangement.SpaceBetween
    ) {
     LiquidGlassIconButton(
      onClick = onDismiss,
      overLightBackdrop = false,
      contentColor = palette.ink
     ) {
      Icon(Icons.Rounded.Close, stringResource(R.string.close), Modifier.size(20.dp))
     }
     Text(
      stringResource(R.string.breathing_title),
      style = MaterialTheme.typography.titleMedium,
      color = palette.ink
     )
     Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
      val soundTint by animateColorAsState(
       if (soundEnabled) palette.ink else palette.muted.copy(alpha = 0.55f),
       enterSpec(reduced, MotionTokens.FastMs),
       label = "breath-sound-tint"
      )
      val hapticsTint by animateColorAsState(
       if (hapticsEnabled) palette.ink else palette.muted.copy(alpha = 0.55f),
       enterSpec(reduced, MotionTokens.FastMs),
       label = "breath-haptics-tint"
      )
      LiquidGlassIconButton(
       onClick = { soundEnabled = !soundEnabled },
       overLightBackdrop = false,
       contentColor = soundTint
      ) {
       AnimatedContent(
        targetState = soundEnabled,
        transitionSpec = { swapTransform(reduced, MotionTokens.FastMs, scale = 0.78f) },
        label = "breath-sound-icon"
       ) { on ->
        Icon(
         if (on) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
         stringResource(R.string.breathing_sound),
         Modifier.size(20.dp).hideOutgoingContent(on != soundEnabled)
        )
       }
      }
      LiquidGlassIconButton(
       onClick = { hapticsEnabled = !hapticsEnabled },
       overLightBackdrop = false,
       contentColor = hapticsTint
      ) {
       AnimatedContent(
        targetState = hapticsEnabled,
        transitionSpec = { swapTransform(reduced, MotionTokens.FastMs, scale = 0.78f) },
        label = "breath-haptics-icon"
       ) { on ->
        Icon(
         if (on) Icons.Rounded.Vibration else Icons.Rounded.MobileOff,
         stringResource(R.string.breathing_haptics),
         Modifier.size(20.dp).hideOutgoingContent(on != hapticsEnabled)
        )
       }
      }
     }
    }

    Spacer(Modifier.height(14.dp))

    Box(Modifier.widthIn(max = 360.dp)) {
     AppSegmentedRow(
      labels = BreathingPattern.entries.map { it.labelRes },
      selectedIndex = pattern.ordinal,
      onSelect = { idx ->
       pattern = BreathingPattern.entries[idx]
       cycles = 0
      }
     )
    }

    Box(
     Modifier.weight(1f).fillMaxWidth(),
     contentAlignment = Alignment.Center
    ) {
     val scaleVal = breathProgress.value
     Canvas(Modifier.size(260.dp)) {
      val baseR = size.minDimension * 0.28f
      val outerR = baseR + size.minDimension * 0.20f * scaleVal
      drawCircle(
       brush = Brush.radialGradient(
        listOf(Color(0xFFC5B8FF).copy(alpha = 0.28f), Color.Transparent),
        center = center,
        radius = outerR * 1.15f
       ),
       radius = outerR * 1.15f,
       center = center
      )
      drawCircle(
       color = Color(0xFFDCD3FF).copy(alpha = 0.35f),
       radius = outerR,
       center = center,
       style = Stroke(width = 2.dp.toPx())
      )
      drawCircle(
       color = Color(0xFF9E8CFF).copy(alpha = 0.20f),
       radius = outerR * 0.80f,
       center = center,
       style = Stroke(width = 1.2.dp.toPx())
      )
     }

     Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp)
     ) {
      AnimatedValueText(
       stringResource(currentPhase.labelRes),
       style = MaterialTheme.typography.headlineSmall,
       color = palette.ink,
       label = "breathing-phase"
      )
      OdometerText(
       text = number(secondsLeft, p, locale),
       style = MaterialTheme.typography.displayLarge.copy(
        fontSize = 54.sp,
        fontWeight = FontWeight.Bold
       ),
       color = palette.ink,
       increasing = false,
       label = "breathing-seconds"
      )
      AnimatedValueText(
       stringResource(R.string.breathing_cycles, number(cycles, p, locale)),
       style = MaterialTheme.typography.labelMedium,
       color = palette.muted,
       label = "breathing-cycles"
      )
     }
    }

    Row(
     Modifier.widthIn(max = 420.dp).fillMaxWidth(),
     horizontalArrangement = Arrangement.spacedBy(10.dp),
     verticalAlignment = Alignment.CenterVertically
    ) {
     LiquidGlassOutlinedButton(
      onClick = { running = !running },
      overLightBackdrop = false,
      contentColor = palette.ink,
      shape = CircleShape,
      modifier = Modifier.weight(1f).heightIn(min = 48.dp)
     ) {
      AnimatedContent(
       targetState = running,
       transitionSpec = { swapTransform(reduced, MotionTokens.FastMs, scale = 0.78f) },
       label = "breath-run-icon"
      ) { isRunning ->
       Icon(
        if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
        null,
        Modifier.size(18.dp).hideOutgoingContent(isRunning != running)
       )
      }
      Spacer(Modifier.width(6.dp))
      AnimatedValueText(
       stringResource(if (running) R.string.breathing_pause else R.string.breathing_resume),
       textAlign = TextAlign.Center,
       label = "breath-run-label"
      )
     }
     if (showGoToSleep) {
      LiquidGlassButton(
       onClick = {
        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onDismiss()
        onGoToSleep()
       },
       containerTint = palette.actionColor,
       contentColor = palette.actionInk,
       shape = CircleShape,
       modifier = Modifier.weight(1f).heightIn(min = 48.dp)
      ) {
       Text(stringResource(R.string.go_to_sleep), textAlign = TextAlign.Center)
      }
     }
    }
    Spacer(Modifier.height(10.dp))
   }
  }
 }
}
