@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package pasac.sleepino.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import pasac.sleepino.R
import pasac.sleepino.core.*
import java.time.*
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun EditorSheet(route: String, s: DashboardState, vm: AppViewModel, dismiss: () -> Unit) = key(route) {
 val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
 val scope = rememberCoroutineScope()
 val reduced = LocalReducedMotion.current
 var submitting by remember { mutableStateOf(false) }
 fun submit(action: () -> Unit) {
  if (submitting) return
  submitting = true
  action()
  if (reduced) dismiss() else scope.launch {
   sheetState.hide()
   dismiss()
  }
 }
 AppModalBottomSheet(
  onDismissRequest = dismiss,
  sheetState = sheetState,
  sheetGesturesEnabled = !submitting,
  properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !submitting, shouldDismissOnClickOutside = !submitting)
 ) {
  Column(
   Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
    .padding(horizontal = 22.dp).padding(bottom = 30.dp),
   verticalArrangement = Arrangement.spacedBy(18.dp)
  ) {
   when (route) {
    "sleep" -> SleepEditor(
     config = s.config,
     onApply = { rules, baseSleep, baseBedtime, baseWake ->
      vm.update {
       it.copy(
        sleep = rules,
        prefs = it.prefs.copy(baseSleep = baseSleep, baseBedtime = baseBedtime, baseWake = baseWake)
       )
      }
     },
     onSave = { rules, baseSleep, baseBedtime, baseWake ->
      submit {
       vm.update {
        it.copy(
         sleep = rules,
         prefs = it.prefs.copy(baseSleep = baseSleep, baseBedtime = baseBedtime, baseWake = baseWake)
        )
       }
      }
     }
    )
    "work" -> ActivityEditor(s.config, Kind.WORK, vm, ::submit)
    "exercise" -> ActivityEditor(s.config, Kind.EXERCISE, vm, ::submit)
    "thinking" -> ActivityEditor(s.config, Kind.THINKING, vm, ::submit)
    "overrides" -> OverrideEditor(s.config, vm, ::submit)
    "snooze" -> SnoozeEditor(s.config.prefs) { minutes -> submit { vm.snooze(minutes) } }
    "routine" -> RoutineEditorSheet(s.config) { items, leadMinutes ->
     submit { vm.update { it.copy(routine = items, prefs = it.prefs.copy(routineLeadMinutes = leadMinutes)) } }
    }
    "quick_setup" -> QuickSetupEditor(s.config) { updated ->
     submit {
      vm.update { updated }
      vm.message.tryEmit(R.string.quick_setup_saved)
     }
    }
   }
  }
 }
}

@Composable
fun TimeButton(label: Int, minutes: Int, p: Preferences, onChange: (Int) -> Unit) {
 val configuration = LocalConfiguration.current
 val title = stringResource(label)
 var show by rememberSaveable { mutableStateOf(false) }
 val buttonContent: @Composable RowScope.() -> Unit = {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
   Text(title, style = MaterialTheme.typography.labelSmall)
   AnimatedValueText(minutesText(minutes, p, configuration.locales[0]), style = MaterialTheme.typography.titleMedium, label = "time-btn-val")
  }
 }
 if (LocalLiquidGlass.current) {
  LiquidGlassOutlinedButton(
   onClick = { show = true },
   shape = RoundedCornerShape(18.dp),
   modifier = Modifier.heightIn(min = 52.dp),
   content = buttonContent
  )
 } else {
  val interactions = remember { MutableInteractionSource() }
  OutlinedButton(
   onClick = { show = true },
   shape = RoundedCornerShape(16.dp),
   interactionSource = interactions,
   modifier = Modifier.heightIn(min = 52.dp).pressScale(interactions),
   content = buttonContent
  )
 }
 if (show) {
  val state = rememberTimePickerState(initialHour = minutes / 60, initialMinute = minutes % 60, is24Hour = p.clock24)
  var keyboard by rememberSaveable { mutableStateOf(false) }
  val reduced = LocalReducedMotion.current
  val window = LocalWindowInfo.current.containerDpSize
  val horizontal = (window.width >= 560.dp) && (window.width > window.height)
  val layout = if (horizontal) TimePickerLayoutType.Horizontal else TimePickerLayoutType.Vertical
  Dialog(onDismissRequest = { show = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
   AppDialogSurface(
    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
     .widthIn(max = if (horizontal) 572.dp else 360.dp).fillMaxWidth()
     .semantics { paneTitle = title },
    shape = RoundedCornerShape(28.dp)
   ) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
     Column(
      Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).fillMaxWidth()
       .then(if (reduced || LocalInspectionMode.current) Modifier else Modifier.animateContentSize(enterSpec(false))),
      horizontalAlignment = Alignment.CenterHorizontally
     ) {
      Text(
       title,
       Modifier.align(Alignment.Start).padding(start = 8.dp, top = 8.dp, bottom = 20.dp).semantics { heading() },
       style = MaterialTheme.typography.titleLarge
      )
      val colors = TimePickerDefaults.colors(clockDialColor = MaterialTheme.colorScheme.surfaceVariant)
      AnimatedContent(
       targetState = keyboard,
       transitionSpec = { swapTransform(reduced) },
       label = "time-picker-mode"
      ) { isKb ->
       Box(Modifier.hideOutgoingContent(isKb != keyboard)) {
        if (isKb) TimeInput(state, colors = colors)
        else TimePicker(state, colors = colors, layoutType = layout)
       }
      }
     }
     Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = { keyboard = !keyboard }) {
       AnimatedContent(
        targetState = keyboard,
        transitionSpec = { swapTransform(reduced, MotionTokens.FastMs, scale = 0.72f) },
        label = "time-toggle-icon"
       ) { isKb ->
        Box(Modifier.hideOutgoingContent(isKb != keyboard)) {
         AppIcon(
          if (isKb) Icons.Rounded.Schedule else Icons.Rounded.Keyboard,
          if (isKb) R.string.time_dial else R.string.time_keyboard
         )
        }
       }
      }
      Spacer(Modifier.weight(1f))
      TextButton(onClick = { show = false }) { Text(stringResource(R.string.cancel)) }
      TextButton(onClick = { onChange(state.hour * 60 + state.minute); show = false }) {
       Text(stringResource(R.string.done))
      }
     }
    }
   }
  }
 }
}

private fun String.asciiDigits(): String = map { it.digitToIntOrNull()?.digitToChar() ?: it }.joinToString("")

@Composable
fun NumberInput(label: Int, value: Int, range: IntRange, onChange: (Int) -> Unit) {
 val locale = LocalConfiguration.current.locales[0]
 val reduced = LocalReducedMotion.current
 var text by remember(value, locale) { mutableStateOf(number(value, locale)) }
 val invalid = text.asciiDigits().toIntOrNull()?.let { it !in range } ?: true
 OutlinedTextField(
  value = text,
  onValueChange = { input ->
   if (input.length <= 5) {
    val digits = input.asciiDigits()
    text = number(digits, locale)
    digits.toIntOrNull()?.takeIf { it in range }?.let(onChange)
   }
  },
  label = { Text(stringResource(label)) },
  singleLine = true,
  isError = invalid,
  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
  shape = RoundedCornerShape(16.dp),
  modifier = Modifier.fillMaxWidth().then(if (reduced || LocalInspectionMode.current) Modifier else Modifier.animateContentSize(enterSpec(false, MotionTokens.FastMs))),
  supportingText = if (invalid) {{ Text(stringResource(R.string.invalid_input)) }} else null
 )
}

@Composable
fun SwitchRow(title: Int, checked: Boolean, onChecked: (Boolean) -> Unit, description: Int? = null) {
 Row(
  Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
   .toggleable(value = checked, role = Role.Switch, onValueChange = onChecked)
   .padding(vertical = 8.dp),
  verticalAlignment = Alignment.CenterVertically
 ) {
  Column(Modifier.weight(1f).padding(end = 14.dp)) {
   Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
   description?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
  }
  AppSwitch(checked = checked, onCheckedChange = null)
 }
}

@Composable
fun SaveButton(onClick: () -> Unit) {
 if (LocalLiquidGlass.current) {
  LiquidGlassButton(
   onClick = onClick,
   modifier = Modifier.fillMaxWidth().heightIn(min = GlassMetrics.ButtonHeight),
   shape = CircleShape
  ) { Text(stringResource(R.string.save)) }
  return
 }
 val interactions = remember { MutableInteractionSource() }
 Button(
  onClick = onClick,
  modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).pressScale(interactions),
  shape = RoundedCornerShape(18.dp),
  interactionSource = interactions
 ) { Text(stringResource(R.string.save)) }
}

@Composable
private fun DurationStepper(
 minutes: Int,
 p: Preferences,
 onChange: (Int) -> Unit
) {
 val context = LocalContext.current
 val reduced = LocalReducedMotion.current
 val rowContent: @Composable RowScope.() -> Unit = {
  val decInt = remember { MutableInteractionSource() }
  val incInt = remember { MutableInteractionSource() }
  Text(stringResource(R.string.sleep_duration_label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
  IconButton(
   onClick = { onChange((minutes - 15).coerceAtLeast(30)) },
   enabled = minutes > 30,
   interactionSource = decInt,
   modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).pressScale(decInt)
  ) {
   AppIcon(Icons.Rounded.Remove, null)
  }
  AnimatedContent(
   targetState = minutes,
   transitionSpec = { verticalTickerTransform(reduced, increasing = targetState > initialState) },
   label = "duration-stepper-val"
  ) { shownMin ->
   Text(
    duration(context, shownMin * 60L, p),
    style = MaterialTheme.typography.titleMedium,
    modifier = Modifier.padding(horizontal = 6.dp).hideOutgoingContent(shownMin != minutes)
   )
  }
  IconButton(
   onClick = { onChange((minutes + 15).coerceAtMost(1200)) },
   enabled = minutes < 1200,
   interactionSource = incInt,
   modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).pressScale(incInt)
  ) {
   AppIcon(Icons.Rounded.Add, null)
  }
 }
 if (LocalLiquidGlass.current) {
  LiquidGlassSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), tone = GlassTone.INSET, cornerRadiusHint = 20.dp) {
   Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, content = rowContent)
  }
 } else {
  Row(
   Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
    .padding(horizontal = 12.dp, vertical = 6.dp),
   verticalAlignment = Alignment.CenterVertically,
   content = rowContent
  )
 }
}

internal fun weekdayMaskForRegion(region: HolidayRegion): Int =
 if (region == HolidayRegion.IRAN) (1 shl 5) or (1 shl 6) or (1 shl 0) or (1 shl 1) or (1 shl 2)
 else 0b0011111

@Composable
internal fun CompactDayRow(
 weekdays: List<DayOfWeek>,
 selectedMask: Int,
 region: HolidayRegion,
 locale: Locale,
 showPresets: Boolean = true,
 onMaskChange: (Int) -> Unit
) {
 val reduced = LocalReducedMotion.current
 val everyDayMask = 0b1111111
 val weekdaysMask = weekdayMaskForRegion(region)
 val weekendsMask = everyDayMask xor weekdaysMask
 Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
  if (showPresets) {
   FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    AppFilterChip(
     selected = selectedMask == everyDayMask,
     onClick = { onMaskChange(if (selectedMask == everyDayMask) 0 else everyDayMask) },
     label = { Text(stringResource(R.string.every_day)) }
    )
    AppFilterChip(
     selected = selectedMask == weekdaysMask,
     onClick = { onMaskChange(if (selectedMask == weekdaysMask) 0 else weekdaysMask) },
     label = { Text(stringResource(R.string.weekdays)) }
    )
    AppFilterChip(
     selected = selectedMask == weekendsMask,
     onClick = { onMaskChange(if (selectedMask == weekendsMask) 0 else weekendsMask) },
     label = { Text(stringResource(R.string.weekends)) }
    )
   }
  }
  Row(
   Modifier.fillMaxWidth(),
   horizontalArrangement = Arrangement.SpaceBetween,
   verticalAlignment = Alignment.CenterVertically
  ) {
   for (day in weekdays) {
    val mask = 1 shl (day.value - 1)
    val chosen = selectedMask and mask != 0
    val fullName = day.getDisplayName(TextStyle.FULL, locale)
    val narrow = day.getDisplayName(TextStyle.NARROW, locale)
    val bg by animateColorAsState(
     if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalLiquidGlass.current) 0.35f else 0.55f),
     enterSpec(reduced, MotionTokens.FastMs),
     label = "day-circle-bg-${day.value}"
    )
    val fg by animateColorAsState(
     if (chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
     enterSpec(reduced, MotionTokens.FastMs),
     label = "day-circle-fg-${day.value}"
    )
    val chosenScale by animateFloatAsState(
     if (chosen) 1.05f else 1f,
     softSpring(reduced),
     label = "day-circle-scale-${day.value}"
    )
    val interactions = remember { MutableInteractionSource() }
    Box(
     Modifier
      .size(40.dp)
      .graphicsLayer { scaleX = chosenScale; scaleY = chosenScale }
      .tactilePress(interactions, 0.90f)
      .clip(CircleShape)
      .background(bg)
      .clickable(
       interactionSource = interactions,
       indication = LocalIndication.current,
       role = Role.Checkbox
      ) { onMaskChange(selectedMask xor mask) }
      .semantics {
       contentDescription = fullName
       selected = chosen
      },
     contentAlignment = Alignment.Center
    ) {
     Text(narrow, style = MaterialTheme.typography.labelLarge, color = fg)
    }
   }
  }
 }
}

@Composable
internal fun SleepEditor(
 config: Configuration,
 onApply: (List<SleepRule>, Boolean, Int, Int) -> Unit = { _, _, _, _ -> },
 onSave: (List<SleepRule>, Boolean, Int, Int) -> Unit
) {
 val context = LocalContext.current
 val p = config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val reduced = LocalReducedMotion.current
 val weekdays = remember(p.weekStart) { List(7) { DayOfWeek.of((p.weekStart - 1 + it) % 7 + 1) } }
 val weekdayMask = remember(p.region) { weekdayMaskForRegion(p.region) }

 var rules by remember {
  mutableStateOf((1..7).map { day ->
   config.sleep.firstOrNull { it.day == day }
    ?: SleepRule(day, enabled = p.baseSleep, bedtime = p.baseBedtime, wake = p.baseWake)
  })
 }

 val initialMode = remember(rules, weekdayMask) {
  val enabled = rules.filter { it.enabled }
  val allSame = enabled.size == 7 && enabled.map { it.bedtime to it.wake }.distinct().size == 1 && enabled.all { it.useWakeTime }
  val wd = rules.filter { weekdayMask and (1 shl (it.day - 1)) != 0 }
  val we = rules.filter { weekdayMask and (1 shl (it.day - 1)) == 0 }
  val isSplit = enabled.size == 7 &&
   wd.map { it.bedtime to it.wake }.distinct().size == 1 &&
   we.map { it.bedtime to it.wake }.distinct().size == 1 &&
   enabled.all { it.useWakeTime }
  when {
   allSame || config.sleep.isEmpty() -> 0
   isSplit -> 1
   else -> 2
  }
 }

 var mode by rememberSaveable { mutableIntStateOf(initialMode) }
 val defaultRef = rules.firstOrNull { it.enabled } ?: SleepRule(1, true, p.baseBedtime, p.baseWake)
 var allBed by rememberSaveable { mutableIntStateOf(defaultRef.bedtime) }
 var allWake by rememberSaveable { mutableIntStateOf(defaultRef.wake) }

 val wdInit = rules.firstOrNull { weekdayMask and (1 shl (it.day - 1)) != 0 } ?: defaultRef
 val weInit = rules.firstOrNull { weekdayMask and (1 shl (it.day - 1)) == 0 } ?: defaultRef
 var wdBed by rememberSaveable { mutableIntStateOf(wdInit.bedtime) }
 var wdWake by rememberSaveable { mutableIntStateOf(wdInit.wake) }
 var weBed by rememberSaveable { mutableIntStateOf(weInit.bedtime) }
 var weWake by rememberSaveable { mutableIntStateOf(weInit.wake) }
 var splitTab by rememberSaveable { mutableIntStateOf(0) }
 var expandedDay by rememberSaveable { mutableIntStateOf(0) }

 fun buildCurrentRules(): Triple<List<SleepRule>, Int, Int> = when (mode) {
  0 -> {
   val dur = sleepSpanMinutes(allBed, allWake).coerceIn(30, 1200)
   Triple((1..7).map { d -> SleepRule(d, enabled = true, bedtime = allBed, wake = allWake, durationMinutes = dur, useWakeTime = true) }, allBed, allWake)
  }
  1 -> {
   val built = (1..7).map { d ->
    val isWd = weekdayMask and (1 shl (d - 1)) != 0
    val b = if (isWd) wdBed else weBed
    val w = if (isWd) wdWake else weWake
    SleepRule(d, enabled = true, bedtime = b, wake = w, durationMinutes = sleepSpanMinutes(b, w).coerceIn(30, 1200), useWakeTime = true)
   }
   Triple(built, wdBed, wdWake)
  }
  else -> {
   val firstOn = rules.firstOrNull { it.enabled }
   Triple(rules, firstOn?.bedtime ?: p.baseBedtime, firstOn?.wake ?: p.baseWake)
  }
 }

 Text(stringResource(R.string.sleep_schedule), style = glassSheetTitleStyle())

 AppSegmentedRow(
  labels = listOf(R.string.sleep_mode_every_night, R.string.sleep_mode_split, R.string.sleep_mode_custom),
  selectedIndex = mode,
  onSelect = { next ->
   if (next == 2 && mode != 2) {
    val (built, _, _) = buildCurrentRules()
    rules = built
   }
   mode = next
  }
 )

 AnimatedContent(
  targetState = mode,
  transitionSpec = { swapTransform(reduced) },
  label = "sleep-editor-mode"
 ) { activeMode ->
  Column(
   Modifier.fillMaxWidth().hideOutgoingContent(activeMode != mode),
   verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
   when (activeMode) {
    0 -> {
     Panel(Modifier.fillMaxWidth()) {
      SleepArcDial(
       bedtimeMinutes = allBed,
       wakeMinutes = allWake,
       p = p,
       onChange = { b, w -> allBed = b; allWake = w }
      )
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
       listOf(
        (22 * 60 + 30) to (6 * 60 + 30),
        (23 * 60) to (7 * 60),
        0 to (8 * 60)
       ).forEach { (b, w) ->
        AppFilterChip(
         selected = allBed == b && allWake == w,
         onClick = { allBed = b; allWake = w },
         label = { Text("${minutesText(b, p, locale)} – ${minutesText(w, p, locale)}") }
        )
       }
      }
      QuickTimeCard(R.string.bedtime, allBed, p, onChange = { allBed = it })
      QuickTimeCard(R.string.wake_time, allWake, p, onChange = { allWake = it })
     }
    }
    1 -> {
     Panel(Modifier.fillMaxWidth()) {
      AppSegmentedRow(
       labels = listOf(R.string.sleep_weekday_nights, R.string.sleep_weekend_nights),
       selectedIndex = splitTab,
       onSelect = { splitTab = it }
      )
      val curBed = if (splitTab == 0) wdBed else weBed
      val curWake = if (splitTab == 0) wdWake else weWake
      SleepArcDial(
       bedtimeMinutes = curBed,
       wakeMinutes = curWake,
       p = p,
       onChange = { b, w ->
        if (splitTab == 0) { wdBed = b; wdWake = w } else { weBed = b; weWake = w }
       }
      )
      QuickTimeCard(R.string.bedtime, curBed, p, onChange = { if (splitTab == 0) wdBed = it else weBed = it })
      QuickTimeCard(R.string.wake_time, curWake, p, onChange = { if (splitTab == 0) wdWake = it else weWake = it })
     }
    }
    else -> {
     Panel(Modifier.fillMaxWidth()) {
      for ((idx, weekday) in weekdays.withIndex()) {
       if (idx > 0) AppDivider()
       val day = weekday.value
       val rule = rules[day - 1]
       fun update(newRule: SleepRule) { rules = rules.map { if (it.day == day) newRule else it } }
       Column(Modifier.animateContentSize(motionSpec(reduced))) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
         Column(
          Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
           .clickable { expandedDay = if (expandedDay == day) 0 else day },
          verticalArrangement = Arrangement.Center
         ) {
          Text(weekday.getDisplayName(TextStyle.FULL, locale), style = MaterialTheme.typography.titleMedium)
          val subtitle = when {
           rule.enabled && rule.useWakeTime -> "${minutesText(rule.bedtime, p, locale)} – ${minutesText(rule.wake, p, locale)}"
           rule.enabled -> "${minutesText(rule.bedtime, p, locale)} · ${duration(context, rule.durationMinutes * 60L, p)}"
           else -> stringResource(R.string.disabled)
          }
          AnimatedValueText(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, label = "sleep-day-sub")
         }
         AppSwitch(
          checked = rule.enabled,
          onCheckedChange = { update(rule.copy(enabled = it)); if (it) expandedDay = day },
          modifier = Modifier.semantics { contentDescription = weekday.getDisplayName(TextStyle.FULL, locale) }
         )
        }
        AnimatedVisibility(expandedDay == day && rule.enabled, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
         Column(Modifier.padding(top = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          QuickTimeCard(R.string.bedtime, rule.bedtime, p) { update(rule.copy(bedtime = it)) }
          AnimatedVisibility(rule.useWakeTime, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
           QuickTimeCard(R.string.wake_time, rule.wake, p) { update(rule.copy(wake = it)) }
          }
          SwitchRow(R.string.target_duration, !rule.useWakeTime, { update(rule.copy(useWakeTime = !it)) })
          AnimatedVisibility(!rule.useWakeTime, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
           DurationStepper(rule.durationMinutes, p) { update(rule.copy(durationMinutes = it)) }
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

 SaveButton {
  val (finalRules, bBed, bWake) = buildCurrentRules()
  val hasAny = finalRules.any { it.enabled }
  onApply(finalRules, hasAny, bBed, bWake)
  onSave(finalRules, hasAny, bBed, bWake)
 }
}

@Composable
private fun ActivityEditor(config: Configuration, kind: Kind, vm: AppViewModel, submit: (() -> Unit) -> Unit) {
 val p = config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val source = when (kind) {
  Kind.WORK -> config.work
  Kind.EXERCISE -> config.exercise
  Kind.THINKING -> config.thinking
  Kind.SLEEP -> emptyList()
 }
 val initialRules = remember(config, kind) {
  (1..7).map { d -> source.firstOrNull { it.day == d } ?: DayRule(d) }
 }
 val defaultSlot = when (kind) {
  Kind.WORK -> TimeSlot(540, 1020)
  Kind.EXERCISE -> TimeSlot(1080, 1140)
  Kind.THINKING -> TimeSlot((p.baseBedtime - 45).mod(1440), (p.baseBedtime - 25).mod(1440))
  Kind.SLEEP -> TimeSlot(1380, 420)
 }
 fun applyKind(cfg: Configuration, savedRules: List<DayRule>): Configuration = when (kind) {
  Kind.WORK -> cfg.copy(work = savedRules)
  Kind.EXERCISE -> cfg.copy(exercise = savedRules)
  Kind.THINKING -> cfg.copy(thinking = savedRules)
  Kind.SLEEP -> cfg
 }
 ActivityEditorContent(
  initialRules = initialRules,
  kind = kind,
  p = p,
  locale = locale,
  defaultSlot = defaultSlot,
  onApply = { savedRules -> vm.update { applyKind(it, savedRules) } },
  onSave = { savedRules -> submit { vm.update { applyKind(it, savedRules) } } }
 )
}

@Composable
internal fun ActivityEditorContent(
 initialRules: List<DayRule>,
 kind: Kind,
 p: Preferences,
 locale: Locale,
 defaultSlot: TimeSlot = if (kind == Kind.WORK) TimeSlot(540, 1020) else TimeSlot(1080, 1140),
 onApply: (List<DayRule>) -> Unit = {},
 onSave: (List<DayRule>) -> Unit
) {
 val context = LocalContext.current
 val reduced = LocalReducedMotion.current
 var rules by remember { mutableStateOf(initialRules) }
 var selected by rememberSaveable { mutableIntStateOf(0) }
 val firstSlot = rules.firstOrNull { it.slots.isNotEmpty() }?.slots?.firstOrNull() ?: defaultSlot
 var quickStart by rememberSaveable { mutableIntStateOf(firstSlot.start) }
 var quickEnd by rememberSaveable { mutableIntStateOf(firstSlot.end) }
 var activeDaysMask by rememberSaveable {
  mutableIntStateOf(
   initialRules.fold(0) { acc, r -> if (r.slots.isNotEmpty()) acc or (1 shl (r.day - 1)) else acc }
  )
 }
 var showPerDay by rememberSaveable { mutableStateOf(false) }
 var quickError by remember { mutableStateOf(false) }
 val weekdays = remember(p.weekStart) { List(7) { DayOfWeek.of((p.weekStart - 1 + it) % 7 + 1) } }

 fun syncSharedToRules(nextStart: Int, nextEnd: Int, nextMask: Int) {
  if (nextStart == nextEnd) {
   quickError = true
   return
  }
  quickError = false
  val slot = TimeSlot(nextStart, nextEnd)
  rules = rules.map { r ->
   val on = nextMask and (1 shl (r.day - 1)) != 0
   if (on) {
    // Preserve custom multi-interval/breaks if user already customized per-day; otherwise use shared slot
    if (showPerDay && r.slots.isNotEmpty()) r else r.copy(slots = listOf(slot))
   } else {
    r.copy(slots = emptyList(), breaks = emptyList())
   }
  }
 }

 val titleRes = when (kind) {
  Kind.WORK -> R.string.work_schedule
  Kind.EXERCISE -> R.string.exercise_schedule
  Kind.THINKING -> R.string.thinking_schedule
  Kind.SLEEP -> R.string.sleep_schedule
 }
 Text(stringResource(titleRes), style = glassSheetTitleStyle())

 Panel(Modifier.fillMaxWidth()) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
   Text(stringResource(R.string.active_days), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
   val spanMin = sleepSpanMinutes(quickStart, quickEnd)
   androidx.compose.animation.AnimatedVisibility(
    visible = quickStart != quickEnd,
    enter = pillEnter(reduced),
    exit = pillExit(reduced)
   ) {
    BedtimeLabel(duration(context, spanMin * 60L, p), kindColor(kind))
   }
  }
  CompactDayRow(weekdays, activeDaysMask, p.region, locale) { nextMask ->
   activeDaysMask = nextMask
   syncSharedToRules(quickStart, quickEnd, nextMask)
  }

  AppDivider()

  // 1-tap presets tailored to Work vs Exercise vs Thinking
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
   when (kind) {
    Kind.WORK -> {
     listOf(
      (8 * 60) to (16 * 60),
      (9 * 60) to (17 * 60),
      (10 * 60) to (18 * 60)
     ).forEach { (s, e) ->
      AppFilterChip(
       selected = quickStart == s && quickEnd == e,
       onClick = { quickStart = s; quickEnd = e; syncSharedToRules(s, e, activeDaysMask) },
       label = { Text("${minutesText(s, p, locale)} – ${minutesText(e, p, locale)}") }
      )
     }
    }
    Kind.THINKING -> {
     listOf(10, 15, 20, 30).forEach { mins ->
      val targetEnd = (quickStart + mins).mod(1440)
      AppFilterChip(
       selected = sleepSpanMinutes(quickStart, quickEnd) == mins,
       onClick = { quickEnd = targetEnd; syncSharedToRules(quickStart, targetEnd, activeDaysMask) },
       label = { Text(stringResource(R.string.n_min, number(mins, p, locale))) }
      )
     }
     AppFilterChip(
      selected = false,
      onClick = {
       val len = sleepSpanMinutes(quickStart, quickEnd).coerceIn(10, 60)
       quickStart = (p.baseBedtime - len - 20).mod(1440)
       quickEnd = (quickStart + len).mod(1440)
       syncSharedToRules(quickStart, quickEnd, activeDaysMask)
      },
      label = { Text(stringResource(R.string.thinking_preset_before_bed)) }
     )
    }
    else -> {
     listOf(30, 45, 60).forEach { mins ->
      val targetEnd = (quickStart + mins).mod(1440)
      AppFilterChip(
       selected = sleepSpanMinutes(quickStart, quickEnd) == mins,
       onClick = { quickEnd = targetEnd; syncSharedToRules(quickStart, targetEnd, activeDaysMask) },
       label = { Text(stringResource(R.string.n_min, number(mins, p, locale))) }
      )
     }
     AppFilterChip(
      selected = quickStart == 7 * 60,
      onClick = {
       val len = sleepSpanMinutes(quickStart, quickEnd).coerceIn(15, 180)
       quickStart = 7 * 60; quickEnd = (quickStart + len).mod(1440)
       syncSharedToRules(quickStart, quickEnd, activeDaysMask)
      },
      label = { Text(stringResource(R.string.preset_morning)) }
     )
     AppFilterChip(
      selected = quickStart == 18 * 60,
      onClick = {
       val len = sleepSpanMinutes(quickStart, quickEnd).coerceIn(15, 180)
       quickStart = 18 * 60; quickEnd = (quickStart + len).mod(1440)
       syncSharedToRules(quickStart, quickEnd, activeDaysMask)
      },
      label = { Text(stringResource(R.string.preset_evening)) }
     )
    }
   }
  }

  QuickTimeCard(R.string.start_time, quickStart, p) { s ->
   quickStart = s
   syncSharedToRules(s, quickEnd, activeDaysMask)
  }
  QuickTimeCard(R.string.end_time, quickEnd, p) { e ->
   quickEnd = e
   syncSharedToRules(quickStart, e, activeDaysMask)
  }
  AnimatedVisibility(quickError, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
   Text(stringResource(R.string.same_time_invalid), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
  }
 }

 Panel(Modifier.fillMaxWidth()) {
  SettingsLink(
   title = if (kind == Kind.WORK) R.string.customize_per_day else R.string.customize_per_day_exercise,
   expanded = showPerDay
  ) { showPerDay = !showPerDay }

  AnimatedVisibility(showPerDay, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
   Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    for ((idx, weekday) in weekdays.withIndex()) {
     if (idx > 0) AppDivider()
     val day = weekday.value
     val r = rules.first { it.day == day }
     fun update(new: DayRule) {
      rules = rules.map { if (it.day == day) new else it }
      activeDaysMask = rules.fold(0) { acc, item -> if (item.slots.isNotEmpty()) acc or (1 shl (item.day - 1)) else acc }
     }
     Column(Modifier.animateContentSize(motionSpec(reduced), alignment = Alignment.TopStart)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
       Column(
        Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
         .clickable { selected = if (selected == day) 0 else day },
        verticalArrangement = Arrangement.Center
       ) {
        Text(weekday.getDisplayName(TextStyle.FULL, locale), style = MaterialTheme.typography.titleMedium)
        val sub = if (r.slots.isEmpty()) stringResource(R.string.disabled)
        else r.slots.joinToString(" · ") { "${minutesText(it.start, p, locale)} – ${minutesText(it.end, p, locale)}" }
        AnimatedValueText(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, label = "act-day-sub")
       }
       AppSwitch(
        checked = r.slots.isNotEmpty(),
        onCheckedChange = { v ->
         val fallback = if (quickStart != quickEnd) TimeSlot(quickStart, quickEnd) else defaultSlot
         update(r.copy(slots = if (v) listOf(fallback) else emptyList(), breaks = emptyList()))
         if (v) selected = day
        },
        modifier = Modifier.semantics { contentDescription = weekday.getDisplayName(TextStyle.FULL, locale) }
       )
      }
      AnimatedVisibility(selected == day && r.slots.isNotEmpty(), enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
       Column(Modifier.padding(top = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((index, slot) in r.slots.withIndex()) {
         SlotEditor(
          slot,
          p,
          { v -> update(r.copy(slots = r.slots.toMutableList().also { it[index] = v })) },
          { update(r.copy(slots = r.slots.filterIndexed { i, _ -> i != index })) }
         )
        }
        TextButton(enabled = r.slots.size < 12, onClick = { update(r.copy(slots = r.slots + TimeSlot(1080, 1200))) }) {
         Text(stringResource(R.string.add_interval))
        }
        if (kind == Kind.WORK) {
         AnimatedVisibility(r.breaks.isNotEmpty(), enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
          Text(stringResource(R.string.breaks), style = MaterialTheme.typography.labelLarge)
         }
         for ((index, slot) in r.breaks.withIndex()) {
          SlotEditor(
           slot,
           p,
           { v -> update(r.copy(breaks = r.breaks.toMutableList().also { it[index] = v })) },
           { update(r.copy(breaks = r.breaks.filterIndexed { i, _ -> i != index })) }
          )
         }
         TextButton(enabled = r.breaks.size < 12, onClick = { update(r.copy(breaks = r.breaks + TimeSlot(720, 780))) }) {
          Text(stringResource(R.string.add_break))
         }
        }
       }
      }
     }
    }
   }
  }
 }

 SaveButton {
  if (quickStart != quickEnd) {
   if (!showPerDay) syncSharedToRules(quickStart, quickEnd, activeDaysMask)
   onApply(rules)
   onSave(rules)
  } else {
   quickError = true
  }
 }
}

@Composable
private fun SlotEditor(slot: TimeSlot, p: Preferences, onChange: (TimeSlot) -> Unit, onDelete: () -> Unit) {
 var error by remember { mutableStateOf(false) }
 val reduced = LocalReducedMotion.current
 FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
  TimeButton(R.string.start_time, slot.start, p) { v -> if (v != slot.end) { error = false; onChange(slot.copy(start = v)) } else error = true }
  TimeButton(R.string.end_time, slot.end, p) { v -> if (v != slot.start) { error = false; onChange(slot.copy(end = v)) } else error = true }
  IconButton(onClick = onDelete, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
   AppIcon(Icons.Rounded.DeleteOutline, R.string.delete)
  }
 }
 AnimatedVisibility(error, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
  Text(stringResource(R.string.same_time_invalid), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
 }
}

@Composable
private fun OverrideEditor(config: Configuration, vm: AppViewModel, submit: (() -> Unit) -> Unit) {
 OverrideEditorContent(
  config = config,
  onSaveOverride = { override ->
   submit {
    vm.update { c ->
     val filtered = c.overrides.filter { it.date != override.date }
     val isNoOp = override.work == null && override.sleepEnabled == null && override.exercise == null
     c.copy(overrides = if (isNoOp) filtered else filtered + override)
    }
   }
  },
  onDeleteOverride = { dateStr ->
   vm.update { it.copy(overrides = it.overrides.filter { v -> v.date != dateStr }) }
  }
 )
}

@Composable
internal fun OverrideEditorContent(
 config: Configuration,
 onSaveOverride: (DateOverride) -> Unit,
 onDeleteOverride: (String) -> Unit
) {
 val p = config.prefs
 val reduced = LocalReducedMotion.current
 val locale = LocalConfiguration.current.locales[0]
 val today = remember(p.zoneId) { LocalDate.now(p.zone()) }
 val tomorrow = remember(today) { today.plusDays(1) }
 var selectedEpochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
 val selectedDate = LocalDate.ofEpochDay(selectedEpochDay)
 val dateStr = selectedDate.toString()
 val existing = config.overrides.firstOrNull { it.date == dateStr }

 var workMode by remember(dateStr, existing) {
  mutableIntStateOf(if (existing?.work == null) 0 else if (existing.work.orEmpty().isEmpty()) 1 else 2)
 }
 var shift by remember(dateStr, existing) { mutableStateOf(existing?.work?.firstOrNull() ?: TimeSlot(540, 1020)) }
 var sleepMode by remember(dateStr, existing) {
  mutableIntStateOf(when (existing?.sleepEnabled) { null -> 0; false -> 1; true -> 2 })
 }
 var bed by remember(dateStr, existing) { mutableIntStateOf(existing?.bedtime ?: p.baseBedtime) }
 var wake by remember(dateStr, existing) { mutableIntStateOf(existing?.wake ?: p.baseWake) }
 var exerciseMode by remember(dateStr, existing) {
  mutableIntStateOf(if (existing?.exercise == null) 0 else if (existing.exercise.orEmpty().isEmpty()) 1 else 2)
 }
 var exerciseSlot by remember(dateStr, existing) { mutableStateOf(existing?.exercise?.firstOrNull() ?: TimeSlot(1080, 1140)) }
 var showDatePicker by rememberSaveable { mutableStateOf(false) }
 var showMoreOptions by remember(dateStr, existing) {
  mutableStateOf(workMode == 2 || sleepMode == 1 || exerciseMode == 2)
 }

 Text(stringResource(R.string.overrides), style = glassSheetTitleStyle())
 Text(stringResource(R.string.override_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

 FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
  AppFilterChip(
   selected = selectedDate == today,
   onClick = { selectedEpochDay = today.toEpochDay() },
   label = { Text(stringResource(R.string.today)) }
  )
  AppFilterChip(
   selected = selectedDate == tomorrow,
   onClick = { selectedEpochDay = tomorrow.toEpochDay() },
   label = { Text(stringResource(R.string.tomorrow)) }
  )
  val dateBtnContent: @Composable RowScope.() -> Unit = {
   AppIcon(Icons.Rounded.DateRange, R.string.choose_date, modifier = Modifier.size(18.dp))
   Spacer(Modifier.width(8.dp))
   AnimatedValueText(dateText(selectedDate, p, locale), maxLines = 1, overflow = TextOverflow.Ellipsis, label = "override-date")
  }
  if (LocalLiquidGlass.current) {
   LiquidGlassOutlinedButton(
    onClick = { showDatePicker = true },
    shape = CircleShape,
    modifier = Modifier.heightIn(min = 48.dp),
    content = dateBtnContent
   )
  } else {
   val dateInt = remember { MutableInteractionSource() }
   OutlinedButton(
    onClick = { showDatePicker = true },
    shape = RoundedCornerShape(16.dp),
    interactionSource = dateInt,
    modifier = Modifier.heightIn(min = 48.dp).pressScale(dateInt),
    content = dateBtnContent
   )
  }
 }

 Panel(Modifier.fillMaxWidth().animateContentSize(motionSpec(reduced))) {
  Text(stringResource(R.string.override_quick_actions), style = MaterialTheme.typography.titleMedium)
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
   AppFilterChip(
    selected = workMode == 1,
    onClick = { workMode = if (workMode == 1) 0 else 1 },
    label = { Text(stringResource(R.string.override_quick_day_off)) }
   )
   AppFilterChip(
    selected = sleepMode == 2,
    onClick = {
     if (sleepMode == 2) {
      sleepMode = 0
     } else {
      bed = (p.baseBedtime + 60).mod(1440)
      wake = (p.baseWake + 60).mod(1440)
      sleepMode = 2
     }
    },
    label = { Text(stringResource(R.string.override_quick_late_bed)) }
   )
   AppFilterChip(
    selected = exerciseMode == 1,
    onClick = { exerciseMode = if (exerciseMode == 1) 0 else 1 },
    label = { Text(stringResource(R.string.override_quick_skip_exercise)) }
   )
  }
  AnimatedVisibility(sleepMode == 2 && !showMoreOptions, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
   Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    QuickTimeCard(R.string.bedtime, bed, p) { bed = it }
    QuickTimeCard(R.string.wake_time, wake, p) { wake = it }
   }
  }
  AppDivider()
  SettingsLink(title = R.string.override_more_options, expanded = showMoreOptions) {
   showMoreOptions = !showMoreOptions
  }
  AnimatedVisibility(showMoreOptions, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
   Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    OverrideModeRow(R.string.work, workMode) { workMode = it }
    AnimatedVisibility(workMode == 2, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
     SlotEditor(shift, p, { shift = it }, { workMode = 0 })
    }
    AppDivider()
    OverrideModeRow(R.string.bedtime, sleepMode) { sleepMode = it }
    AnimatedVisibility(sleepMode == 2, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
     Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      QuickTimeCard(R.string.bedtime, bed, p) { bed = it }
      QuickTimeCard(R.string.wake_time, wake, p) { wake = it }
     }
    }
    AppDivider()
    OverrideModeRow(R.string.exercise, exerciseMode) { exerciseMode = it }
    AnimatedVisibility(exerciseMode == 2, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
     SlotEditor(exerciseSlot, p, { exerciseSlot = it }, { exerciseMode = 0 })
    }
   }
  }
 }

 SaveButton {
  onSaveOverride(
   DateOverride(
    date = dateStr,
    work = when (workMode) { 1 -> emptyList(); 2 -> listOf(shift); else -> null },
    sleepEnabled = when (sleepMode) { 1 -> false; 2 -> true; else -> null },
    bedtime = if (sleepMode == 2) bed else null,
    wake = if (sleepMode == 2) wake else null,
    exercise = when (exerciseMode) { 1 -> emptyList(); 2 -> listOf(exerciseSlot); else -> null }
   )
  )
 }

 AnimatedVisibility(config.overrides.isNotEmpty(), enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
  Panel(Modifier.fillMaxWidth()) {
   val sorted = config.overrides.sortedBy { it.date }
   for ((idx, o) in sorted.withIndex()) key(o.date) {
    if (idx > 0) AppDivider()
    val oDate = LocalDate.parse(o.date)
    val summary = overrideSummary(o, p, locale)
    Row(
     Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { selectedEpochDay = oDate.toEpochDay() }.padding(vertical = 4.dp),
     verticalAlignment = Alignment.CenterVertically
    ) {
     Column(Modifier.weight(1f)) {
      Text(dateText(oDate, p, locale), style = MaterialTheme.typography.titleSmall)
      if (summary.isNotEmpty()) Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
     }
     IconButton(onClick = { onDeleteOverride(o.date) }, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
      AppIcon(Icons.Rounded.DeleteOutline, R.string.delete)
     }
    }
   }
  }
 }

 if (showDatePicker) {
  if (isJalali(p, locale)) {
   JalaliDatePickerDialog(
    initialDate = selectedDate,
    p = p,
    locale = locale,
    highlightWeek = false,
    todayActionLabel = R.string.today,
    onSelect = { selectedEpochDay = it.toEpochDay() },
    onDismiss = { showDatePicker = false }
   )
  } else {
   val size = LocalWindowInfo.current.containerSize
   val compact = with(LocalDensity.current) { size.height.toDp() < 560.dp || size.width.toDp() < 360.dp }
   val years = DatePickerDefaults.YearRange
   val pickerState = rememberDatePickerState(
    initialSelectedDateMillis = selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    yearRange = minOf(years.first, selectedDate.year)..maxOf(years.last, selectedDate.year),
    initialDisplayMode = if (compact) DisplayMode.Input else DisplayMode.Picker
   )
   DatePickerDialog(
    onDismissRequest = { showDatePicker = false },
    confirmButton = {
     TextButton(
      onClick = {
       pickerState.selectedDateMillis?.let { millis ->
        selectedEpochDay = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
       }
       showDatePicker = false
      },
      enabled = pickerState.selectedDateMillis != null
     ) { Text(stringResource(R.string.done)) }
    },
    dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.cancel)) } }
   ) {
    DatePicker(state = pickerState, modifier = Modifier.verticalScroll(rememberScrollState()))
   }
  }
 }
}

@Composable
private fun OverrideModeRow(label: Int, mode: Int, onChange: (Int) -> Unit) {
 Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
  Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
  val options = listOf(R.string.override_normal, R.string.override_off, R.string.override_custom)
  AppSegmentedRow(labels = options, selectedIndex = mode, onSelect = onChange, showCheckIcon = true)
 }
}

@Composable
private fun overrideSummary(o: DateOverride, p: Preferences, locale: Locale): String = buildList {
 when {
  o.work != null && o.work.orEmpty().isEmpty() -> add(stringResource(R.string.day_off))
  !o.work.isNullOrEmpty() -> add("${stringResource(R.string.work)} ${minutesText(o.work!!.first().start, p, locale)}")
 }
 when (o.sleepEnabled) {
  false -> add(stringResource(R.string.sleep_disabled))
  true -> o.bedtime?.let { add("${stringResource(R.string.bedtime)} ${minutesText(it, p, locale)}") }
  null -> {}
 }
 when {
  o.exercise != null && o.exercise.orEmpty().isEmpty() -> add(stringResource(R.string.remove_exercise))
  !o.exercise.isNullOrEmpty() -> add("${stringResource(R.string.exercise)} ${minutesText(o.exercise!!.first().start, p, locale)}")
 }
}.joinToString(" · ")

@Composable
private fun SnoozeEditor(p: Preferences, onSnooze: (Int) -> Unit) {
 var custom by remember { mutableIntStateOf(p.snoozeMinutes) }
 Text(stringResource(R.string.snooze), style = glassSheetTitleStyle())
 for (minutes in listOf(5, 10, 15)) {
  val label = stringResource(R.string.snooze_duration, number(minutes, p, LocalConfiguration.current.locales[0]))
  if (LocalLiquidGlass.current) {
   LiquidGlassTonalButton(onClick = { onSnooze(minutes) }, modifier = Modifier.fillMaxWidth().heightIn(min = GlassMetrics.ButtonHeight)) {
    Text(label)
   }
  } else {
   val snoozeInt = remember { MutableInteractionSource() }
   FilledTonalButton(
    onClick = { onSnooze(minutes) },
    interactionSource = snoozeInt,
    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).pressScale(snoozeInt)
   ) {
    Text(label)
   }
  }
 }
 NumberInput(R.string.custom_minutes, custom, 1..180) { custom = it }
 SaveButton { onSnooze(custom) }
}
