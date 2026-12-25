@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
package pasac.sleepino.ui

import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay
import pasac.sleepino.R
import pasac.sleepino.core.*
import pasac.sleepino.platform.CalmAudioEngine
import pasac.sleepino.sky.SkyIllustration
import pasac.sleepino.sky.skyPalette
import java.time.Instant

private enum class QuietStage { SETUP, ACTIVE, DONE }

@Composable
fun QuietMindOverlay(
 s: DashboardState,
 initialMinutes: Int = 10,
 showGoToSleep: Boolean,
 onSaveThought: (String, Int) -> Unit,
 onDeleteThought: (String) -> Unit,
 onGoToSleep: () -> Unit,
 onDismiss: () -> Unit
) {
 val p = s.config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val context = LocalContext.current
 val reduced = LocalReducedMotion.current
 val haptic = LocalHapticFeedback.current
 val palette = skyPalette(SkyPhase.RESTING)
 val lunar = remember(s.now) { lunarPhaseFraction(s.now) }

 var stage by remember { mutableStateOf(QuietStage.SETUP) }
 var durationMin by remember { mutableIntStateOf(initialMinutes.coerceIn(5, 30)) }
 var breezeEnabled by remember { mutableStateOf(false) }
 var paused by remember { mutableStateOf(false) }
 var showControls by remember { mutableStateOf(false) }
 var remainingSec by remember { mutableIntStateOf(durationMin * 60) }
 var noteText by remember { mutableStateOf("") }
 var showHistory by remember { mutableStateOf(false) }

 val audioScope = rememberCoroutineScope()
 val audioEngine = remember(audioScope) { CalmAudioEngine(audioScope) }
 DisposableEffect(audioEngine) {
  onDispose { audioEngine.release() }
 }

 LaunchedEffect(stage, breezeEnabled, paused) {
  audioEngine.setSoftBreeze(stage == QuietStage.ACTIVE && breezeEnabled && !paused)
 }

 LaunchedEffect(stage, paused) {
  if (stage != QuietStage.ACTIVE || paused) return@LaunchedEffect
  while (remainingSec > 0) {
   delay(1000L)
   remainingSec--
  }
  audioEngine.setSoftBreeze(false)
  audioEngine.playBowlChime(freqHz = 432.0, durationMs = 2400)
  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
  stage = QuietStage.DONE
 }

 LaunchedEffect(showControls, stage) {
  if (showControls && stage == QuietStage.ACTIVE) {
   delay(4500L)
   showControls = false
  }
 }

 Dialog(
  onDismissRequest = onDismiss,
  properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
 ) {
  val view = LocalView.current
  val window = remember(view) { (view.parent as? DialogWindowProvider)?.window }
  DisposableEffect(window, stage) {
   val w = window
   val hadKeepOn = ((w?.attributes?.flags ?: 0) and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
   if (stage == QuietStage.ACTIVE) w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
   onDispose {
    if (w != null && !hadKeepOn) w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
   }
  }

  Box(
   Modifier
    .fillMaxSize()
    .overlayEntryMotion()
    .background(Brush.verticalGradient(listOf(palette.top, palette.mid, palette.bottom)))
    .pointerInput(stage) {
     if (stage == QuietStage.ACTIVE) {
      detectTapGestures { showControls = !showControls }
     }
    }
  ) {
   SkyIllustration(
    phase = SkyPhase.RESTING,
    reduced = reduced,
    modifier = Modifier.fillMaxSize(),
    lunarPhase = lunar,
    interactive = p.interactiveSky && stage != QuietStage.ACTIVE
   )

   Column(
    Modifier
     .fillMaxSize()
     .windowInsetsPadding(WindowInsets.safeDrawing)
     .padding(horizontal = 22.dp, vertical = 14.dp),
    horizontalAlignment = Alignment.CenterHorizontally
   ) {
    // Top bar (fades away gently during active session unless tapped)
    AnimatedVisibility(
     visible = stage != QuietStage.ACTIVE || showControls,
     enter = minimalRevealEnter(reduced),
     exit = minimalRevealExit(reduced)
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
       stringResource(R.string.thinking),
       style = MaterialTheme.typography.titleMedium,
       color = palette.ink
      )
      val trailingMode = when {
       stage == QuietStage.SETUP && s.thoughts.isNotEmpty() -> 1
       stage == QuietStage.ACTIVE -> 2
       else -> 0
      }
      AnimatedContent(
       targetState = trailingMode,
       transitionSpec = { swapTransform(reduced, MotionTokens.FastMs, scale = 0.85f) },
       label = "quiet-top-trailing"
      ) { mode ->
       Box(Modifier.hideOutgoingContent(mode != trailingMode)) {
        when (mode) {
         1 -> LiquidGlassIconButton(
          onClick = { showHistory = true },
          overLightBackdrop = false,
          contentColor = palette.ink
         ) {
          Icon(Icons.Rounded.History, stringResource(R.string.thinking_notes_title), Modifier.size(20.dp))
         }
         2 -> {
          val breezeTint by animateColorAsState(
           if (breezeEnabled) palette.ink else palette.muted.copy(alpha = 0.55f),
           enterSpec(reduced, MotionTokens.FastMs),
           label = "quiet-breeze-tint"
          )
          LiquidGlassIconButton(
           onClick = { breezeEnabled = !breezeEnabled },
           overLightBackdrop = false,
           contentColor = breezeTint
          ) {
           AnimatedContent(
            targetState = breezeEnabled,
            transitionSpec = { swapTransform(reduced, MotionTokens.FastMs, scale = 0.78f) },
            label = "quiet-breeze-icon"
           ) { on ->
            Icon(
             if (on) Icons.Rounded.Air else Icons.AutoMirrored.Rounded.VolumeOff,
             stringResource(R.string.thinking_ambience_breeze),
             Modifier.size(20.dp).hideOutgoingContent(on != breezeEnabled)
            )
           }
          }
         }
         else -> Spacer(Modifier.size(48.dp))
        }
       }
      }
     }
    }

    AnimatedContent(
     targetState = stage,
     modifier = Modifier.weight(1f).fillMaxWidth(),
     transitionSpec = { swapTransform(reduced) },
     label = "quiet-mind-stage"
    ) { activeStage ->
     Box(
      Modifier.fillMaxSize().hideOutgoingContent(activeStage != stage),
      contentAlignment = Alignment.Center
     ) {
      when (activeStage) {
       QuietStage.SETUP -> {
        Column(
         Modifier.widthIn(max = 440.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
         horizontalAlignment = Alignment.CenterHorizontally,
         verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
         Icon(Icons.Rounded.SelfImprovement, null, tint = ThinkingColor, modifier = Modifier.size(46.dp))
         Text(
          stringResource(R.string.thinking_title),
          style = MaterialTheme.typography.headlineSmall,
          color = palette.ink,
          textAlign = TextAlign.Center
         )
         Text(
          stringResource(R.string.thinking_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = palette.muted,
          textAlign = TextAlign.Center
         )

         FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
          verticalArrangement = Arrangement.spacedBy(8.dp)
         ) {
          listOf(5, 10, 15, 20, 30).forEach { mins ->
           AppFilterChip(
            selected = durationMin == mins,
            onClick = { durationMin = mins },
            label = { Text(stringResource(R.string.n_min, number(mins, p, locale))) }
           )
          }
         }

         Box(Modifier.widthIn(max = 300.dp)) {
          AppSegmentedRow(
           labels = listOf(R.string.thinking_ambience_silence, R.string.thinking_ambience_breeze),
           selectedIndex = if (breezeEnabled) 1 else 0,
           onSelect = { breezeEnabled = (it == 1) }
          )
         }

         LiquidGlassButton(
          onClick = {
           remainingSec = durationMin * 60
           paused = false
           showControls = false
           audioEngine.playBowlChime(freqHz = 396.0, durationMs = 1900)
           haptic.performHapticFeedback(HapticFeedbackType.LongPress)
           stage = QuietStage.ACTIVE
          },
          containerTint = palette.actionColor,
          contentColor = palette.actionInk,
          shape = CircleShape,
          modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
         ) {
          Text(stringResource(R.string.thinking_start))
         }
        }
       }

       QuietStage.ACTIVE -> {
        val totalSec = (durationMin * 60).coerceAtLeast(1)
        val progress = 1f - (remainingSec.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f)
        Column(
         Modifier.fillMaxSize(),
         horizontalAlignment = Alignment.CenterHorizontally,
         verticalArrangement = Arrangement.SpaceBetween
        ) {
         Spacer(Modifier.height(12.dp))
         Box(Modifier.size(210.dp), contentAlignment = Alignment.Center) {
          AnimatedProgressRing(
           progress = progress,
           color = ThinkingColor.copy(alpha = 0.72f),
           trackColor = Color.White.copy(alpha = 0.08f),
           strokeWidth = 3.5.dp,
           modifier = Modifier.fillMaxSize()
          )
          androidx.compose.animation.AnimatedVisibility(
           visible = showControls || paused,
           enter = fadeIn(enterSpec(reduced, MotionTokens.FastMs)),
           exit = fadeOut(exitSpec(reduced, MotionTokens.FastMs))
          ) {
           val remMin = ((remainingSec + 59) / 60).coerceAtLeast(1)
           Text(
            stringResource(R.string.thinking_remaining, duration(context, remMin * 60L, p)),
            style = MaterialTheme.typography.titleMedium,
            color = palette.ink
           )
          }
         }

         Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.padding(bottom = 12.dp)
         ) {
          androidx.compose.animation.AnimatedVisibility(
           visible = showControls || paused,
           enter = fadeIn(enterSpec(reduced, MotionTokens.FastMs)),
           exit = fadeOut(exitSpec(reduced, MotionTokens.FastMs))
          ) {
           Row(
            Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
           ) {
            LiquidGlassOutlinedButton(
             onClick = { paused = !paused },
             overLightBackdrop = false,
             contentColor = palette.ink,
             shape = CircleShape,
             modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
             Icon(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null, Modifier.size(18.dp))
             Spacer(Modifier.width(6.dp))
             AnimatedValueText(
              stringResource(if (paused) R.string.breathing_resume else R.string.breathing_pause),
              label = "quiet-pause-label"
             )
            }
            LiquidGlassButton(
             onClick = {
              audioEngine.setSoftBreeze(false)
              audioEngine.playBowlChime(freqHz = 432.0, durationMs = 1800)
              stage = QuietStage.DONE
             },
             containerTint = palette.actionColor,
             contentColor = palette.actionInk,
             shape = CircleShape,
             modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
             Text(stringResource(R.string.thinking_finish))
            }
           }
          }
          androidx.compose.animation.AnimatedVisibility(
           visible = !showControls && !paused,
           enter = fadeIn(enterSpec(reduced, MotionTokens.FastMs)),
           exit = fadeOut(exitSpec(reduced, MotionTokens.FastMs))
          ) {
           Text(
            stringResource(R.string.thinking_active_hint),
            style = MaterialTheme.typography.labelSmall,
            color = palette.muted.copy(alpha = 0.45f),
            textAlign = TextAlign.Center
           )
          }
         }
        }
       }

       QuietStage.DONE -> {
        Column(
         Modifier.widthIn(max = 440.dp).fillMaxWidth().imePadding().verticalScroll(rememberScrollState()),
         horizontalAlignment = Alignment.CenterHorizontally,
         verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
         Icon(Icons.Rounded.Spa, null, tint = ThinkingColor, modifier = Modifier.size(44.dp))
         Text(
          stringResource(R.string.thinking_done_title),
          style = MaterialTheme.typography.headlineSmall,
          color = palette.ink,
          textAlign = TextAlign.Center
         )
         Text(
          stringResource(R.string.thinking_done_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = palette.muted,
          textAlign = TextAlign.Center
         )
         OutlinedTextField(
          value = noteText,
          onValueChange = { if (it.length <= 1800) noteText = it },
          modifier = Modifier.fillMaxWidth(),
          minLines = 3,
          maxLines = 5,
          shape = RoundedCornerShape(18.dp),
          placeholder = { Text(stringResource(R.string.thinking_note_hint), color = palette.muted.copy(alpha = 0.7f)) },
          colors = OutlinedTextFieldDefaults.colors(
           focusedTextColor = palette.ink,
           unfocusedTextColor = palette.ink,
           focusedBorderColor = ThinkingColor,
           unfocusedBorderColor = palette.ink.copy(alpha = 0.25f)
          )
         )
         Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          LiquidGlassOutlinedButton(
           onClick = onDismiss,
           overLightBackdrop = false,
           contentColor = palette.ink,
           shape = CircleShape,
           modifier = Modifier.weight(1f).heightIn(min = 48.dp)
          ) {
           Text(stringResource(R.string.thinking_skip_note), textAlign = TextAlign.Center)
          }
          LiquidGlassButton(
           onClick = {
            if (noteText.isNotBlank()) onSaveThought(noteText, durationMin)
            onDismiss()
           },
           enabled = noteText.isNotBlank(),
           containerTint = palette.actionColor,
           contentColor = palette.actionInk,
           shape = CircleShape,
           modifier = Modifier.weight(1f).heightIn(min = 48.dp)
          ) {
           Text(stringResource(R.string.thinking_save_note), textAlign = TextAlign.Center)
          }
         }
         if (showGoToSleep) {
          TextButton(onClick = {
           if (noteText.isNotBlank()) onSaveThought(noteText, durationMin)
           onDismiss()
           onGoToSleep()
          }) {
           Text(stringResource(R.string.go_to_sleep), color = palette.actionColor)
          }
         }
        }
       }
      }
     }
    }
   }
  }
 }

 if (showHistory) {
  ThoughtNotesSheet(
   notes = s.thoughts,
   p = p,
   locale = locale,
   onDelete = onDeleteThought,
   onDismiss = { showHistory = false }
  )
 }
}

@Composable
private fun ThoughtNotesSheet(
 notes: List<ThoughtNote>,
 p: Preferences,
 locale: java.util.Locale,
 onDelete: (String) -> Unit,
 onDismiss: () -> Unit
) {
 val reduced = LocalReducedMotion.current
 AppModalBottomSheet(onDismissRequest = onDismiss) {
  Column(
   Modifier.fillMaxWidth().fillMaxHeight(0.75f).padding(horizontal = 22.dp).padding(bottom = 24.dp),
   verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
   Text(stringResource(R.string.thinking_notes_title), style = glassSheetTitleStyle())
   AnimatedContent(
    targetState = notes.isEmpty(),
    modifier = Modifier.weight(1f).fillMaxWidth(),
    transitionSpec = { swapTransform(reduced) },
    label = "thought-notes-empty"
   ) { empty ->
    Box(Modifier.fillMaxSize().hideOutgoingContent(empty != notes.isEmpty())) {
     if (empty) {
      Text(
       stringResource(R.string.thinking_notes_empty),
       style = MaterialTheme.typography.bodyMedium,
       color = MaterialTheme.colorScheme.onSurfaceVariant
      )
     } else {
      LazyColumn(
       Modifier.fillMaxSize(),
       verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
       items(notes, key = { it.id }) { note ->
        val inst = Instant.ofEpochMilli(note.createdAt)
        val date = inst.atZone(p.zone()).toLocalDate()
        Surface(
         shape = RoundedCornerShape(16.dp),
         color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalLiquidGlass.current) 0.25f else 0.45f),
         modifier = Modifier.fillMaxWidth().then(if (reduced) Modifier else Modifier.animateItem())
        ) {
         Row(
          Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
          verticalAlignment = Alignment.Top
         ) {
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
           Text(note.text, style = MaterialTheme.typography.bodyMedium)
           Text(
            "${dateText(date, p, locale, short = true)} · ${clockText(inst, p, locale)} · ${stringResource(R.string.n_min, number(note.durationMinutes, p, locale))}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
           )
          }
          IconButton(onClick = { onDelete(note.id) }, modifier = Modifier.size(40.dp)) {
           Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
          }
         }
        }
       }
      }
     }
    }
   }
  }
 }
}
