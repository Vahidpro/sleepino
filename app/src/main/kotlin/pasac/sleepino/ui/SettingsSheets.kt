@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
package pasac.sleepino.ui

import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pasac.sleepino.R
import pasac.sleepino.core.*
import pasac.sleepino.sky.SkyIllustration
import pasac.sleepino.sky.skyPalette
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

private enum class AppListState { LOADING, EMPTY, READY }

@Composable
internal fun RemindersSheet(
 config: Configuration,
 notificationsAllowed: Boolean,
 usageAllowed: Boolean,
 onRequestNotifications: () -> Unit,
 onRequestUsageAccess: () -> Unit,
 onPickSound: () -> Unit,
 onUpdate: ((Configuration) -> Configuration) -> Unit,
 onDismiss: () -> Unit
) {
 val context = LocalContext.current
 val p = config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val reduced = LocalReducedMotion.current
 val presetOffsets = listOf(-60, -30, -15, -10, 0)
 val customStages = config.reminders.filter { it.offsetMinutes !in presetOffsets || it.text.isNotBlank() }

 var showCustomBuilder by remember { mutableStateOf(false) }
 var showAdvanced by remember { mutableStateOf(false) }
 var customBefore by remember { mutableStateOf(true) }
 var customMinutes by remember { mutableIntStateOf(20) }
 var customText by remember { mutableStateOf("") }

 AppModalBottomSheet(
  onDismissRequest = onDismiss,
  sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
 ) {
  Column(
   Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
    .padding(horizontal = 22.dp).padding(bottom = 30.dp),
   verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
   Text(stringResource(R.string.bedtime_reminders), style = glassSheetTitleStyle())

   AnimatedVisibility(!notificationsAllowed, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
    InlineWarningBanner(
     text = stringResource(R.string.notifications_blocked),
     actionLabel = stringResource(R.string.notification_access),
     onAction = onRequestNotifications
    )
   }

   Panel(Modifier.fillMaxWidth()) {
    Text(stringResource(R.string.when_to_remind), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
     for (offset in presetOffsets) {
      val selected = if (offset == 0) {
       config.reminders.any { it.enabled && it.offsetMinutes == 0 && it.text.isBlank() } || p.minimumScheduledReminder
      } else {
       config.reminders.any { it.enabled && it.offsetMinutes == offset && it.text.isBlank() }
      }
      AppFilterChip(
       selected = selected,
       onClick = {
        onUpdate { cfg ->
         val withoutPreset = cfg.reminders.filterNot { it.offsetMinutes == offset && it.text.isBlank() }
         val nextReminders = if (selected) {
          withoutPreset
         } else if (withoutPreset.size < 20) {
          val id = (1..1000).first { cand -> withoutPreset.none { it.id == cand } }
          withoutPreset + ReminderStage(id, offset, "", true)
         } else withoutPreset
         val nextPrefs = if (offset == 0) cfg.prefs.copy(minimumScheduledReminder = !selected) else cfg.prefs
         cfg.copy(prefs = nextPrefs, reminders = nextReminders)
        }
       },
       label = { Text(offsetLabel(offset, p, locale, context)) }
      )
     }
    }

    AppDivider()

    Text(stringResource(R.string.alert_sound_vibration), style = MaterialTheme.typography.titleMedium)
    val alertMode = when {
     !p.silent -> 0
     p.vibration -> 1
     else -> 2
    }
    AppSegmentedRow(
     labels = listOf(R.string.sound_and_vibrate, R.string.vibrate_only, R.string.silent_mode),
     selectedIndex = alertMode,
     onSelect = { idx ->
      onUpdate {
       it.copy(
        prefs = when (idx) {
         0 -> it.prefs.copy(silent = false, vibration = true)
         1 -> it.prefs.copy(silent = true, vibration = true)
         else -> it.prefs.copy(silent = true, vibration = false)
        }
       )
      }
     }
    )

    AppDivider()

    Text(stringResource(R.string.snooze), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
     for (min in listOf(5, 10, 15, 30)) {
      AppFilterChip(
       selected = p.snoozeMinutes == min,
       onClick = { onUpdate { it.copy(prefs = it.prefs.copy(snoozeMinutes = min)) } },
       label = { Text(stringResource(R.string.n_min, number(min, p, locale))) }
      )
     }
    }
   }

   Panel(Modifier.fillMaxWidth()) {
    SettingsLink(title = R.string.advanced_reminder_options, expanded = showAdvanced) {
     showAdvanced = !showAdvanced
    }
    AnimatedVisibility(showAdvanced, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
     Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
      for (stage in customStages) key(stage.id) {
       Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
         Text(offsetLabel(stage.offsetMinutes, p, locale, context), style = MaterialTheme.typography.bodyMedium)
         if (stage.text.isNotBlank()) Text(stage.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = {
         onUpdate { cfg -> cfg.copy(reminders = cfg.reminders.filterNot { it.id == stage.id }) }
        }) {
         AppIcon(Icons.Rounded.DeleteOutline, R.string.delete)
        }
       }
      }

      AnimatedContent(
       targetState = showCustomBuilder,
       transitionSpec = { swapTransform(reduced) },
       label = "custom-reminder-builder"
      ) { showingBuilder ->
       Box(Modifier.fillMaxWidth().hideOutgoingContent(showingBuilder != showCustomBuilder)) {
        if (showingBuilder) {
         val glass = LocalLiquidGlass.current
         val customContent: @Composable ColumnScope.() -> Unit = {
          AppSegmentedRow(
           labels = listOf(R.string.before, R.string.after),
           selectedIndex = if (customBefore) 0 else 1,
           onSelect = { customBefore = (it == 0) },
           showCheckIcon = true
          )
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
           IconButton(
            onClick = { customMinutes = (customMinutes - 5).coerceAtLeast(5) },
            enabled = customMinutes > 5
           ) { AppIcon(Icons.Rounded.Remove, null) }
           AnimatedContent(
            targetState = customMinutes,
            modifier = Modifier.weight(1f),
            transitionSpec = { verticalTickerTransform(reduced, increasing = targetState > initialState) },
            label = "custom-reminder-min"
           ) { mins ->
            Text(
             stringResource(R.string.n_min, number(mins, p, locale)),
             Modifier.fillMaxWidth().hideOutgoingContent(mins != customMinutes),
             style = MaterialTheme.typography.titleMedium,
             textAlign = TextAlign.Center
            )
           }
           IconButton(
            onClick = { customMinutes = (customMinutes + 5).coerceAtMost(720) },
            enabled = customMinutes < 720
           ) { AppIcon(Icons.Rounded.Add, null) }
          }
          OutlinedTextField(
           value = customText,
           onValueChange = { if (it.length <= 500) customText = it },
           label = { Text(stringResource(R.string.custom_text)) },
           singleLine = true,
           shape = RoundedCornerShape(14.dp),
           modifier = Modifier.fillMaxWidth()
          )
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
           TextButton(onClick = { showCustomBuilder = false }) { Text(stringResource(R.string.cancel)) }
           val onAddCustom = {
            val signedOffset = if (customBefore) -customMinutes else customMinutes
            onUpdate { cfg ->
             val id = (1..1000).first { cand -> cfg.reminders.none { it.id == cand } }
             cfg.copy(reminders = cfg.reminders + ReminderStage(id, signedOffset, customText.trim(), true))
            }
            customText = ""
            showCustomBuilder = false
           }
           if (glass) {
            LiquidGlassTonalButton(enabled = config.reminders.size < 20, onClick = onAddCustom) {
             Text(stringResource(R.string.add))
            }
           } else {
            FilledTonalButton(enabled = config.reminders.size < 20, onClick = onAddCustom) {
             Text(stringResource(R.string.add))
            }
           }
          }
         }
         if (glass) {
          LiquidGlassSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), tone = GlassTone.INSET, cornerRadiusHint = 20.dp) {
           Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = customContent)
          }
         } else {
          Column(
           Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(12.dp),
           verticalArrangement = Arrangement.spacedBy(10.dp),
           content = customContent
          )
         }
        } else if (config.reminders.size < 20) {
         TextButton(onClick = { showCustomBuilder = true }) {
          Text(stringResource(R.string.add_custom_reminder))
         }
        }
       }
      }

      AppDivider()

      val repeatEnabled = p.maxRepeats > 0
      SwitchRow(
       title = R.string.repeat_if_awake,
       checked = repeatEnabled,
       onChecked = { on -> onUpdate { it.copy(prefs = it.prefs.copy(maxRepeats = if (on) 4 else 0)) } }
      )
      AnimatedVisibility(repeatEnabled, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
       Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
         for (min in listOf(10, 15, 30)) {
          AppFilterChip(
           selected = p.repeatMinutes == min,
           onClick = { onUpdate { it.copy(prefs = it.prefs.copy(repeatMinutes = min)) } },
           label = { Text(stringResource(R.string.every_n_min, number(min, p, locale))) }
          )
         }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
         for (limit in listOf(2, 4, 6)) {
          AppFilterChip(
           selected = p.maxRepeats == limit,
           onClick = { onUpdate { it.copy(prefs = it.prefs.copy(maxRepeats = limit)) } },
           label = { Text(stringResource(R.string.times_limit, number(limit, p, locale))) }
          )
         }
        }
       }
      }

      AppDivider()

      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
       for (limit in listOf(1, 3, 5)) {
        AppFilterChip(
         selected = p.maxSnoozes == limit,
         onClick = { onUpdate { it.copy(prefs = it.prefs.copy(maxSnoozes = limit)) } },
         label = { Text(stringResource(R.string.times_limit, number(limit, p, locale))) }
        )
       }
      }

      AppDivider()

      SwitchRow(
       title = R.string.skip_if_idle,
       checked = p.smartReminders,
       onChecked = { on -> onUpdate { it.copy(prefs = it.prefs.copy(smartReminders = on)) } },
       description = R.string.smart_explanation
      )
      AnimatedVisibility(p.smartReminders && !usageAllowed, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
       InlineWarningBanner(
        text = stringResource(R.string.usage_access),
        actionLabel = stringResource(R.string.grant_usage_access),
        onAction = onRequestUsageAccess
       )
      }
      AnimatedVisibility(p.smartReminders, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
       FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (min in listOf(10, 20, 30, 45)) {
         AppFilterChip(
          selected = p.inactivityMinutes == min,
          onClick = { onUpdate { it.copy(prefs = it.prefs.copy(inactivityMinutes = min)) } },
          label = { Text(stringResource(R.string.n_min, number(min, p, locale))) }
         )
        }
       }
      }

      AppDivider()

      val soundEnabled = !p.silent
      val soundAlpha by animateFloatAsState(if (soundEnabled) 1f else 0.45f, enterSpec(reduced, MotionTokens.FastMs), label = "sound-alpha")
      Row(
       Modifier.fillMaxWidth().alpha(soundAlpha),
       verticalAlignment = Alignment.CenterVertically
      ) {
       Column(
        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
         .clickable(enabled = soundEnabled, onClick = onPickSound)
         .padding(vertical = 8.dp)
       ) {
        Text(stringResource(R.string.sound), style = MaterialTheme.typography.bodyLarge)
        AnimatedValueText(
         stringResource(if (p.soundUri == "default") R.string.sound_default else R.string.sound_custom),
         style = MaterialTheme.typography.bodySmall,
         color = MaterialTheme.colorScheme.onSurfaceVariant,
         label = "sound-label"
        )
       }
       AnimatedVisibility(
        visible = p.soundUri != "default",
        enter = pillEnter(reduced),
        exit = pillExit(reduced)
       ) {
        IconButton(
         enabled = soundEnabled,
         onClick = { onUpdate { it.copy(prefs = it.prefs.copy(soundUri = "default")) } },
         modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        ) {
         AppIcon(Icons.Rounded.RestartAlt, R.string.reset_sound)
        }
       }
      }
     }
    }
   }
  }
 }
}

@Composable
internal fun DndSheet(
 p: Preferences,
 locale: Locale,
 dndAllowed: Boolean,
 onRequestDndAccess: () -> Unit,
 onUpdate: ((Preferences) -> Preferences) -> Unit,
 onDismiss: () -> Unit
) {
 val context = LocalContext.current
 val reduced = LocalReducedMotion.current
 AppModalBottomSheet(
  onDismissRequest = onDismiss,
  sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
 ) {
  Column(
   Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
    .padding(horizontal = 22.dp).padding(bottom = 30.dp),
   verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
   Text(stringResource(R.string.dnd), style = glassSheetTitleStyle())
   Text(stringResource(R.string.dnd_explanation), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

   AnimatedVisibility(!dndAllowed, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
    InlineWarningBanner(
     text = stringResource(R.string.dnd_access),
     actionLabel = stringResource(R.string.grant_dnd_access),
     onAction = onRequestDndAccess
    )
   }

   Panel(Modifier.fillMaxWidth()) {
    Text(stringResource(R.string.dnd_starts), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
     for (offset in listOf(-30, -15, 0)) {
      AppFilterChip(
       selected = p.dndStartOffset == offset,
       onClick = { onUpdate { it.copy(dndStartOffset = offset) } },
       label = { Text(offsetLabel(offset, p, locale, context)) }
      )
     }
    }
    Row(
     Modifier.fillMaxWidth(),
     verticalAlignment = Alignment.CenterVertically,
     horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
     TimeButton(R.string.dnd_ends, p.dndEndMinutes, p) { v -> onUpdate { it.copy(dndEndMinutes = v) } }
     AppFilterChip(
      selected = p.dndEndMinutes == p.baseWake,
      onClick = { onUpdate { it.copy(dndEndMinutes = it.baseWake) } },
      label = { Text(stringResource(R.string.dnd_match_wake)) }
     )
    }
    SwitchRow(R.string.dnd_snooze, p.dndFollowsSnooze, { v -> onUpdate { it.copy(dndFollowsSnooze = v) } })
   }
  }
 }
}

@Composable
internal fun AppPickerSheet(
 p: Preferences,
 locale: Locale,
 usageAllowed: Boolean,
 onRequestUsageAccess: () -> Unit,
 onOpenDigitalWellbeing: () -> Unit,
 onChange: (Set<String>) -> Unit,
 onDismiss: () -> Unit
) {
 val context = LocalContext.current
 val reduced = LocalReducedMotion.current
 var query by remember { mutableStateOf("") }
 val apps by produceState<List<Pair<String, String>>?>(null, context) {
  value = withContext(Dispatchers.IO) {
   val manager = context.packageManager
   manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
    .asSequence()
    .filter { it.activityInfo.packageName != context.packageName }
    .map { it.activityInfo.packageName to it.loadLabel(manager).toString() }
    .distinctBy { it.first }
    .sortedBy { it.second.lowercase(locale) }
    .toList()
  }
 }
 val hasDigitalWellbeing = remember(context) {
  Intent("android.settings.WELLBEING_SETTINGS").resolveActivity(context.packageManager) != null
 }
 val filtered = remember(apps, query, p.distractionPackages) {
  val list = apps.orEmpty()
  val q = query.trim().lowercase(locale)
  val matching = if (q.isEmpty()) list else list.filter { it.second.lowercase(locale).contains(q) || it.first.lowercase(locale).contains(q) }
  matching.sortedByDescending { it.first in p.distractionPackages }
 }

 AppModalBottomSheet(
  onDismissRequest = onDismiss,
  sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
 ) {
  Column(
   Modifier.fillMaxWidth().fillMaxHeight(0.85f).imePadding()
    .padding(horizontal = 22.dp).padding(bottom = 20.dp),
   verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
   Text(stringResource(R.string.late_night_app_reminders), style = glassSheetTitleStyle())
   Text(stringResource(R.string.distraction_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

   AnimatedVisibility(!usageAllowed, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
    InlineWarningBanner(
     text = stringResource(R.string.usage_access),
     actionLabel = stringResource(R.string.grant_usage_access),
     onAction = onRequestUsageAccess
    )
   }

   OutlinedTextField(
    value = query,
    onValueChange = { query = it },
    label = { Text(stringResource(R.string.search_apps)) },
    leadingIcon = { AppIcon(Icons.Rounded.Search, null) },
    trailingIcon = {
     AnimatedVisibility(query.isNotEmpty(), enter = badgeEnter(reduced), exit = badgeExit(reduced)) {
      IconButton(onClick = { query = "" }) { AppIcon(Icons.Rounded.Close, R.string.close) }
     }
    },
    singleLine = true,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth()
   )

   val listStateMode = when {
    apps == null -> AppListState.LOADING
    filtered.isEmpty() -> AppListState.EMPTY
    else -> AppListState.READY
   }
   AnimatedContent(
    targetState = listStateMode,
    modifier = Modifier.weight(1f).fillMaxWidth(),
    transitionSpec = { swapTransform(reduced) },
    label = "app-picker-state"
   ) { mode ->
    Box(Modifier.fillMaxSize().hideOutgoingContent(mode != listStateMode)) {
     when (mode) {
      AppListState.LOADING -> CircularProgressIndicator(Modifier.align(Alignment.Center))
      AppListState.EMPTY -> Text(stringResource(R.string.no_apps), Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
      AppListState.READY -> LazyColumn(Modifier.fillMaxSize()) {
       items(filtered, key = { it.first }, contentType = { "app" }) { (pkg, label) ->
        val checked = pkg in p.distractionPackages
        Row(
         Modifier.fillMaxWidth().heightIn(min = 48.dp)
          .then(if (reduced) Modifier else Modifier.animateItem())
          .clip(RoundedCornerShape(12.dp))
          .toggleable(value = checked, role = Role.Checkbox) { selected ->
           onChange(if (selected) p.distractionPackages + pkg else p.distractionPackages - pkg)
          }.padding(horizontal = 4.dp),
         verticalAlignment = Alignment.CenterVertically
        ) {
         Checkbox(checked, onCheckedChange = null)
         Spacer(Modifier.width(12.dp))
         Text(label, style = MaterialTheme.typography.bodyLarge)
        }
       }
      }
     }
    }
   }

   if (hasDigitalWellbeing) {
    TextButton(onClick = onOpenDigitalWellbeing) {
     Text(stringResource(R.string.digital_wellbeing))
    }
   }
  }
 }
}

@Composable
internal fun TimezonePickerSheet(
 p: Preferences,
 now: Instant,
 onSelect: (String) -> Unit,
 onDismiss: () -> Unit
) {
 val locale = LocalConfiguration.current.locales[0]
 val reduced = LocalReducedMotion.current
 val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
 val scope = rememberCoroutineScope()
 var closing by remember { mutableStateOf(false) }
 var query by remember { mutableStateOf("") }
 val zones = remember(now) {
  ZoneId.getAvailableZoneIds()
   .sorted()
   .map { id ->
    val offset = ZoneId.of(id).rules.getOffset(now)
    val offsetLabel = if (offset.totalSeconds == 0) "UTC+00:00" else "UTC${offset.id}"
    id to offsetLabel
   }
 }
 val filtered = remember(zones, query) {
  val q = query.trim().lowercase(locale)
  if (q.isEmpty()) zones else zones.filter { it.first.lowercase(locale).contains(q) || it.second.lowercase(locale).contains(q) }
 }
 fun pickZone(id: String) {
  if (closing) return
  if (reduced) onSelect(id) else {
   closing = true
   scope.launch {
    sheetState.hide()
    onSelect(id)
   }
  }
 }

 AppModalBottomSheet(
  onDismissRequest = onDismiss,
  sheetState = sheetState,
  sheetGesturesEnabled = !closing,
  properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !closing, shouldDismissOnClickOutside = !closing)
 ) {
  Column(
   Modifier.fillMaxWidth().fillMaxHeight(0.85f).imePadding()
    .padding(horizontal = 22.dp).padding(bottom = 20.dp),
   verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
   Text(stringResource(R.string.timezone), style = glassSheetTitleStyle())
   SwitchRow(
    title = R.string.follow_device_timezone,
    checked = p.zoneId == "system",
    onChecked = { follow -> if (follow) pickZone("system") }
   )
   OutlinedTextField(
    value = query,
    onValueChange = { query = it },
    label = { Text(stringResource(R.string.search_timezone)) },
    leadingIcon = { AppIcon(Icons.Rounded.Search, null) },
    trailingIcon = {
     AnimatedVisibility(query.isNotEmpty(), enter = badgeEnter(reduced), exit = badgeExit(reduced)) {
      IconButton(onClick = { query = "" }) { AppIcon(Icons.Rounded.Close, R.string.close) }
     }
    },
    singleLine = true,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth()
   )
   LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
    items(filtered, key = { it.first }, contentType = { "zone" }) { (id, offset) ->
     val chosen = p.zoneId == id
     Row(
      Modifier.fillMaxWidth().heightIn(min = 48.dp)
       .then(if (reduced) Modifier else Modifier.animateItem())
       .clip(RoundedCornerShape(12.dp))
       .clickable(enabled = !closing) { pickZone(id) }.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically
     ) {
      Column(Modifier.weight(1f)) {
       Text(id, style = MaterialTheme.typography.bodyLarge)
       Text(number(offset, p, locale), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      AnimatedVisibility(chosen, enter = chipIconEnter(reduced), exit = chipIconExit(reduced)) {
       AppIcon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
      }
     }
    }
   }
  }
 }
}

@Composable
internal fun LicensesSheet(onDismiss: () -> Unit) {
 val context = LocalContext.current
 val reduced = LocalReducedMotion.current
 val licenseTexts by produceState<List<Pair<String, String>>?>(null, context) {
  value = withContext(Dispatchers.IO) {
   listOf("Estedad-OFL.txt", "events-license.txt", "qamari-license.txt", "jalaali-license.txt").mapNotNull { file ->
    runCatching {
     file to context.assets.open("licenses/$file").bufferedReader().use { it.readText() }
    }.getOrNull()
   }
  }
 }
 AppModalBottomSheet(
  onDismissRequest = onDismiss,
  sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
 ) {
  Column(
   Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
    .padding(horizontal = 22.dp).padding(bottom = 30.dp),
   verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
   Text(stringResource(R.string.open_source_licenses), style = glassSheetTitleStyle())
   Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodySmall)
   AnimatedVisibility(licenseTexts != null, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
     licenseTexts?.forEach { (name, body) ->
      AppDivider()
      Text(name, style = MaterialTheme.typography.titleSmall)
      Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
     }
    }
   }
  }
 }
}

@Composable
internal fun InlineWarningBanner(text: String, actionLabel: String, onAction: () -> Unit) {
 val glass = LocalLiquidGlass.current
 Surface(
  shape = RoundedCornerShape(if (glass) 20.dp else 16.dp),
  color = WarningAmber.copy(alpha = 0.16f),
  border = if (glass) BorderStroke(1.dp, WarningAmber.copy(alpha = 0.42f)) else null,
  modifier = Modifier.fillMaxWidth()
 ) {
  Row(
   Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
   verticalAlignment = Alignment.CenterVertically,
   horizontalArrangement = Arrangement.spacedBy(10.dp)
  ) {
   AppIcon(Icons.Rounded.WarningAmber, null, tint = WarningAmber)
   Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
   TextButton(onClick = onAction) { Text(actionLabel) }
  }
 }
}

@Composable
fun ConfirmDialog(title: Int, body: Int, confirm: () -> Unit, dismiss: () -> Unit) {
 AppAlertDialog(
  onDismissRequest = dismiss,
  title = { Text(stringResource(title)) },
  text = { Text(stringResource(body)) },
  confirmButton = { TextButton(onClick = confirm) { Text(stringResource(R.string.done)) } },
  dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } }
 )
}

@Composable
internal fun CaffeineCutoffSheet(
 p: Preferences,
 locale: Locale,
 onUpdate: ((Preferences) -> Preferences) -> Unit,
 onDismiss: () -> Unit
) {
 val reduced = LocalReducedMotion.current
 AppModalBottomSheet(onDismissRequest = onDismiss) {
  Column(
   Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 28.dp),
   verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
   Text(stringResource(R.string.caffeine_cutoff), style = glassSheetTitleStyle())
   Text(
    stringResource(R.string.caffeine_cutoff_desc),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant
   )
   SwitchRow(
    title = R.string.caffeine_cutoff,
    checked = p.caffeineCutoffEnabled,
    onChecked = { enabled -> onUpdate { it.copy(caffeineCutoffEnabled = enabled) } }
   )
   AnimatedVisibility(
    visible = p.caffeineCutoffEnabled,
    enter = sectionEnter(reduced),
    exit = sectionExit(reduced)
   ) {
    Row(
     Modifier.fillMaxWidth(),
     verticalAlignment = Alignment.CenterVertically,
     horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
     Text(stringResource(R.string.caffeine_hours_label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
     IconButton(
      onClick = { onUpdate { it.copy(caffeineCutoffHours = (it.caffeineCutoffHours - 1).coerceAtLeast(4)) } },
      enabled = p.caffeineCutoffHours > 4,
      modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
     ) { Icon(Icons.Rounded.Remove, null) }
     AnimatedValueText(
      number(p.caffeineCutoffHours, p, locale),
      style = MaterialTheme.typography.titleLarge,
      label = "caffeine-hours"
     )
     IconButton(
      onClick = { onUpdate { it.copy(caffeineCutoffHours = (it.caffeineCutoffHours + 1).coerceAtMost(12)) } },
      enabled = p.caffeineCutoffHours < 12,
      modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
     ) { Icon(Icons.Rounded.Add, null) }
    }
   }
  }
 }
}

private fun phaseLabelRes(phase: SkyPhase): Int = when (phase) {
 SkyPhase.DAWN -> R.string.phase_dawn
 SkyPhase.MORNING -> R.string.phase_morning
 SkyPhase.DAY -> R.string.phase_day
 SkyPhase.GOLDEN_HOUR -> R.string.phase_golden_hour
 SkyPhase.TWILIGHT -> R.string.phase_twilight
 SkyPhase.NIGHT -> R.string.phase_night
 SkyPhase.WIND_DOWN -> R.string.phase_wind_down
 SkyPhase.OVERDUE -> R.string.phase_overdue
 SkyPhase.RESTING -> R.string.phase_resting
}

@Composable
internal fun SkyPreviewDialog(
 now: Instant,
 onDismiss: () -> Unit
) {
 var phase by remember { mutableStateOf(SkyPhase.NIGHT) }
 val palette = skyPalette(phase)
 val reduced = LocalReducedMotion.current
 val top by animateColorAsState(palette.top, enterSpec(reduced, MotionTokens.SkyMs), label = "preview-top")
 val mid by animateColorAsState(palette.mid, enterSpec(reduced, MotionTokens.SkyMs), label = "preview-mid")
 val bottom by animateColorAsState(palette.bottom, enterSpec(reduced, MotionTokens.SkyMs), label = "preview-bottom")
 val ink by animateColorAsState(palette.ink, enterSpec(reduced, MotionTokens.SkyMs), label = "preview-ink")
 val lunar = remember(now) { lunarPhaseFraction(now) }

 Dialog(
  onDismissRequest = onDismiss,
  properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
 ) {
  Box(
   Modifier
    .fillMaxSize()
    .overlayEntryMotion()
    .background(Brush.verticalGradient(listOf(top, mid, bottom)))
  ) {
   SkyIllustration(
    phase = phase,
    reduced = reduced,
    modifier = Modifier.fillMaxSize(),
    lunarPhase = lunar,
    interactive = true
   )
   Column(
    Modifier
     .fillMaxSize()
     .windowInsetsPadding(WindowInsets.safeDrawing)
     .padding(vertical = 14.dp),
    verticalArrangement = Arrangement.SpaceBetween,
    horizontalAlignment = Alignment.CenterHorizontally
   ) {
    Row(
     Modifier.fillMaxWidth().padding(horizontal = 16.dp),
     verticalAlignment = Alignment.CenterVertically,
     horizontalArrangement = Arrangement.SpaceBetween
    ) {
     IconButton(
      onClick = onDismiss,
      modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
     ) {
      Icon(Icons.Rounded.Close, stringResource(R.string.close), tint = ink)
     }
     AnimatedValueText(
      stringResource(phaseLabelRes(phase)),
      style = MaterialTheme.typography.titleMedium,
      color = ink,
      label = "sky-preview-label"
     )
     Spacer(Modifier.size(48.dp))
    }

    Column(
     Modifier.fillMaxWidth(),
     horizontalAlignment = Alignment.CenterHorizontally,
     verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
     Text(
      stringResource(R.string.sky_preview_hint),
      style = MaterialTheme.typography.labelMedium,
      color = ink.copy(alpha = 0.78f)
     )
     Row(
      Modifier
       .fillMaxWidth()
       .horizontalScroll(rememberScrollState())
       .padding(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp)
     ) {
      SkyPhase.entries.forEach { entry ->
       AppFilterChip(
        selected = phase == entry,
        onClick = { phase = entry },
        label = { Text(stringResource(phaseLabelRes(entry))) }
       )
      }
     }
    }
   }
  }
 }
}
