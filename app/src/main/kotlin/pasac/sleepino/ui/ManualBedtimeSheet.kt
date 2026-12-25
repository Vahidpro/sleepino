@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package pasac.sleepino.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pasac.sleepino.R
import pasac.sleepino.core.*
import pasac.sleepino.data.BedtimeEntity
import pasac.sleepino.platform.ManualResult
import java.time.*

@Composable
internal fun ManualBedtimeSheet(
 date: LocalDate,
 record: BedtimeEntity?,
 s: DashboardState,
 vm: AppViewModel,
 onSaved: (LocalDate) -> Unit,
 onDismiss: () -> Unit
) {
 val p = s.config.prefs
 val zone = p.zone()
 val context = LocalContext.current
 val locale = LocalConfiguration.current.locales[0]
 val reduced = LocalReducedMotion.current
 val haptic = LocalHapticFeedback.current
 val today = s.now.atZone(zone).toLocalDate()
 val yesterday = today.minusDays(1)
 var chosenDay by rememberSaveable(date, record?.key) { mutableLongStateOf(date.toEpochDay()) }
 val chosenDate = LocalDate.ofEpochDay(chosenDay)
 val (reference, unscheduled) = remember(s.config, chosenDate) { ManualEntry.referenceBedtime(s.config, chosenDate) }
 val refZoned = remember(reference, zone) { reference.atZone(zone) }
 val refMinutes = refZoned.hour * 60 + refZoned.minute
 val defaultTime = (record?.let { Instant.ofEpochMilli(it.confirmed) } ?: reference).atZone(zone)
 var pickedMinutes by rememberSaveable(date, record?.key) { mutableStateOf<Int?>(null) }
 val minutes = pickedMinutes ?: (defaultTime.hour * 60 + defaultTime.minute)

 // Optional wake-up & energy logging
 val scheduledWake = remember(s.config, chosenDate) {
  TimeEngine.sleep(s.config, chosenDate)?.end?.atZone(zone)?.let { it.hour * 60 + it.minute } ?: p.baseWake
 }
 val initialWakeMin = remember(record, scheduledWake, zone) {
  record?.wakeConfirmed?.let { Instant.ofEpochMilli(it).atZone(zone).let { z -> z.hour * 60 + z.minute } } ?: scheduledWake
 }
 var includeWake by rememberSaveable(date, record?.key) { mutableStateOf(record?.wakeConfirmed != null) }
 var wakeMinutes by rememberSaveable(date, record?.key) { mutableIntStateOf(initialWakeMin) }
 var quality by rememberSaveable(date, record?.key) { mutableIntStateOf(record?.quality ?: 4) }

 var datePicker by rememberSaveable { mutableStateOf(false) }
 var confirmDelete by rememberSaveable { mutableStateOf(false) }
 var submitting by remember { mutableStateOf(false) }

 val picked = remember(s.config, chosenDate, minutes) { ManualEntry.resolve(s.config, chosenDate, minutes) }
 val wakeInstant = remember(picked, wakeMinutes, zone) {
  val bedDate = picked.atZone(zone).toLocalDate()
  val sameDay = TimeEngine.localInstant(bedDate, wakeMinutes, zone)
  if (sameDay.isAfter(picked)) sameDay
  else TimeEngine.localInstant(bedDate.plusDays(1), wakeMinutes, zone)
 }
 val sleepSeconds = remember(picked, wakeInstant) {
  Duration.between(picked, wakeInstant).seconds.coerceAtLeast(0L)
 }
 val wakeValid = !includeWake || (wakeInstant.isAfter(picked) && !wakeInstant.isAfter(s.now) && sleepSeconds in 1800L..86400L)

 val future = chosenDate > today || picked > s.now
 val tooEarly = reference.toEpochMilli() <= 0 || picked.toEpochMilli() <= 0
 val existing = if (record == null) s.history.firstOrNull { it.key == chosenDate.toString() } else null
 var lastConflictTime by remember { mutableStateOf<Long?>(null) }
 if (existing != null) lastConflictTime = existing.confirmed
 val delayMs = picked.toEpochMilli() - reference.toEpochMilli()
 val latestOnSaved by rememberUpdatedState(onSaved)
 val latestOnDismiss by rememberUpdatedState(onDismiss)
 val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
 val scope = rememberCoroutineScope()
 fun closeAnimated() {
  if (reduced) latestOnDismiss()
  else scope.launch {
   sheetState.hide()
   latestOnDismiss()
  }
 }
 val sizeMod = if (reduced || LocalInspectionMode.current) Modifier else Modifier.animateContentSize(enterSpec(false))

 AppModalBottomSheet(
  onDismissRequest = onDismiss,
  sheetState = sheetState,
  sheetGesturesEnabled = !submitting,
  properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !submitting, shouldDismissOnClickOutside = !submitting)
 ) {
  Column(
   Modifier
    .fillMaxWidth()
    .verticalScroll(rememberScrollState())
    .imePadding()
    .padding(horizontal = 22.dp)
    .padding(bottom = 30.dp)
    .then(sizeMod),
   verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
   // Header row with title and subtle delete icon when editing
   Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(
     stringResource(if (record == null) R.string.log_add_title else R.string.log_edit_title),
     Modifier.weight(1f),
     style = glassSheetTitleStyle()
    )
    if (record != null) {
     IconButton(
      onClick = { confirmDelete = true },
      enabled = !submitting,
      modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
     ) {
      Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.error)
     }
    }
   }

   // Quick night selector (when adding) or clean night pill (when editing)
   if (record == null) {
    FlowRow(
     Modifier.fillMaxWidth(),
     horizontalArrangement = Arrangement.spacedBy(8.dp),
     verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
     AppFilterChip(
      selected = chosenDate == yesterday,
      onClick = { chosenDay = yesterday.toEpochDay(); pickedMinutes = null },
      label = { Text(stringResource(R.string.log_last_night)) }
     )
     AppFilterChip(
      selected = chosenDate == today,
      onClick = { chosenDay = today.toEpochDay(); pickedMinutes = null },
      label = { Text(stringResource(R.string.log_tonight)) }
     )
     AppFilterChip(
      selected = chosenDate != yesterday && chosenDate != today,
      onClick = { datePicker = true },
      label = {
       Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(Icons.Rounded.DateRange, null, Modifier.size(16.dp))
        Text(dateText(chosenDate, p, locale, short = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
       }
      }
     )
    }
   } else {
    Surface(
     shape = RoundedCornerShape(14.dp),
     color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalLiquidGlass.current) 0.25f else 0.45f)
    ) {
     Row(
      Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
     ) {
      Icon(Icons.Rounded.DateRange, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
      Text(bedtimeNightDate(chosenDate, p, locale), style = MaterialTheme.typography.titleSmall)
     }
    }
   }

   // Primary bedtime card: Planned vs Status chip + QuickTimeCard + 1-tap offset chips
   Panel(Modifier.fillMaxWidth()) {
    Row(
     Modifier.fillMaxWidth(),
     verticalAlignment = Alignment.CenterVertically,
     horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
     AnimatedValueText(
      stringResource(R.string.log_planned, clockText(reference, p, locale)),
      Modifier.weight(1f),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      label = "manual-planned-bedtime"
     )
     BedtimeStatusChip(delayMs, unscheduled, p, preview = true)
    }

    QuickTimeCard(R.string.log_time, minutes, p) { pickedMinutes = it }

    // 1-tap relative offset chips from planned bedtime
    FlowRow(
     Modifier.fillMaxWidth(),
     horizontalArrangement = Arrangement.spacedBy(8.dp),
     verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
     val offsets = listOf(-30, -15, 0, 15, 30, 60)
     offsets.forEach { delta ->
      val targetMin = (refMinutes + delta).mod(1440)
      val label = when {
       delta == 0 -> stringResource(R.string.log_offset_on_time)
       delta < 0 -> "-${number(-delta, p, locale)}m"
       else -> "+${number(delta, p, locale)}m"
      }
      AppFilterChip(
       selected = minutes == targetMin,
       onClick = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        pickedMinutes = targetMin
       },
       label = { Text(label) }
      )
     }
    }

    Text(
     stringResource(R.string.log_hint),
     style = MaterialTheme.typography.bodySmall,
     color = MaterialTheme.colorScheme.onSurfaceVariant
    )
   }

   // Optional wake-up time & morning energy check-in
   Panel(Modifier.fillMaxWidth()) {
    SwitchRow(R.string.log_optional_wake, includeWake, { includeWake = it })
    AnimatedVisibility(includeWake, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
     Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      QuickTimeCard(R.string.morning_checkin_wake_time, wakeMinutes, p) { wakeMinutes = it }
      AnimatedVisibility(
       visible = wakeValid,
       enter = sectionEnter(reduced),
       exit = sectionExit(reduced)
      ) {
       Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
       ) {
        Icon(Icons.Rounded.WbSunny, null, tint = ExerciseColor, modifier = Modifier.size(16.dp))
        AnimatedValueText(
         stringResource(R.string.morning_checkin_duration, duration(context, sleepSeconds, p)),
         style = MaterialTheme.typography.bodySmall,
         color = MaterialTheme.colorScheme.onSurfaceVariant,
         label = "manual-wake-dur"
        )
       }
      }
      Row(
       Modifier.fillMaxWidth(),
       horizontalArrangement = Arrangement.SpaceBetween,
       verticalAlignment = Alignment.CenterVertically
      ) {
       val qLabels = listOf(R.string.quality_1, R.string.quality_2, R.string.quality_3, R.string.quality_4, R.string.quality_5)
       (1..5).forEach { score ->
        val isSel = quality == score
        val qColor = qualityColor(score)
        val scale by animateFloatAsState(
         if (isSel) 1.10f else 1f,
         animationSpec = if (reduced) snap() else spring(dampingRatio = 0.65f, stiffness = 420f),
         label = "manual-q-$score"
        )
        val bg by animateColorAsState(
         if (isSel) qColor.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
         enterSpec(reduced, MotionTokens.FastMs),
         label = "manual-qbg-$score"
        )
        val borderTint by animateColorAsState(
         if (isSel) qColor else Color.Transparent,
         enterSpec(reduced, MotionTokens.FastMs),
         label = "manual-qborder-$score"
        )
        val iconTint by animateColorAsState(
         if (isSel) qColor else MaterialTheme.colorScheme.onSurfaceVariant,
         enterSpec(reduced, MotionTokens.FastMs),
         label = "manual-qicon-$score"
        )
        val qLabel = stringResource(qLabels[score - 1])
        val qInt = remember { MutableInteractionSource() }
        Box(
         Modifier
          .size(46.dp)
          .graphicsLayer { scaleX = scale; scaleY = scale }
          .clip(CircleShape)
          .background(bg)
          .border(1.6.dp, borderTint, CircleShape)
          .clickable(interactionSource = qInt, indication = LocalIndication.current, role = Role.RadioButton) {
           haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
           quality = score
          }
          .semantics { selected = isSel; contentDescription = qLabel },
         contentAlignment = Alignment.Center
        ) {
         Icon(qualityIcon(score), null, tint = iconTint, modifier = Modifier.size(22.dp))
        }
       }
      }
     }
    }
   }

   // Calm status / validation notices
   AnimatedVisibility(unscheduled, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
    ManualNoticeBanner(stringResource(R.string.log_unscheduled_notice), MaterialTheme.colorScheme.onSurfaceVariant)
   }
   AnimatedVisibility(future || !wakeValid, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
    ManualNoticeBanner(stringResource(R.string.log_future), MaterialTheme.colorScheme.error)
   }
   AnimatedVisibility(tooEarly, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
    ManualNoticeBanner(stringResource(R.string.log_too_early), MaterialTheme.colorScheme.error)
   }
   AnimatedVisibility(existing != null, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
    lastConflictTime?.let { conflictMillis ->
     ManualNoticeBanner(
      stringResource(R.string.log_conflict, clockText(Instant.ofEpochMilli(conflictMillis), p, locale)),
      WarningAmber
     )
    }
   }

   // Action bar
   val submitManual = {
    submitting = true
    vm.recordManual(
     date = chosenDate,
     minutes = minutes,
     replace = record != null || existing != null,
     wakeConfirmed = if (includeWake) wakeInstant.toEpochMilli() else null,
     quality = if (includeWake) quality else null,
     clearWake = !includeWake && record?.wakeConfirmed != null
    ) { result ->
     submitting = false
     if (result == ManualResult.Saved || result == ManualResult.Replaced) {
      latestOnSaved(chosenDate)
      closeAnimated()
     }
    }
   }
   val submitLabel = stringResource(if (record != null) R.string.save else if (existing != null) R.string.log_replace else R.string.log_record)
   val submitEnabled = !future && !tooEarly && wakeValid && !submitting

   Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    OutlinedButton(
     onClick = onDismiss,
     enabled = !submitting,
     shape = RoundedCornerShape(16.dp),
     modifier = Modifier.heightIn(min = 48.dp)
    ) { Text(stringResource(R.string.cancel)) }

    if (LocalLiquidGlass.current) {
     LiquidGlassButton(
      onClick = submitManual,
      enabled = submitEnabled,
      shape = CircleShape,
      modifier = Modifier.weight(1f).heightIn(min = GlassMetrics.ButtonHeight)
     ) {
      AnimatedValueText(submitLabel, label = "manual-submit-glass")
     }
    } else {
     val submitInt = remember { MutableInteractionSource() }
     Button(
      onClick = submitManual,
      enabled = submitEnabled,
      shape = RoundedCornerShape(16.dp),
      interactionSource = submitInt,
      modifier = Modifier.weight(1f).heightIn(min = 48.dp).pressScale(submitInt)
     ) {
      AnimatedValueText(submitLabel, label = "manual-submit-classic")
     }
    }
   }
  }
 }

 if (datePicker) {
  if (isJalali(p, locale)) {
   JalaliDatePickerDialog(
    chosenDate, p, locale, false, R.string.today,
    onSelect = { chosenDay = it.toEpochDay(); pickedMinutes = null },
    onDismiss = { datePicker = false },
    maxDate = today
   )
  } else {
   val allowedDates = remember(today) {
    object : SelectableDates {
     override fun isSelectableDate(utcTimeMillis: Long) =
      Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate() <= today
     override fun isSelectableYear(year: Int) = year <= today.year
    }
   }
   val picker = rememberDatePickerState(
    initialSelectedDateMillis = chosenDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    yearRange = minOf(DatePickerDefaults.YearRange.first, chosenDate.year)..maxOf(today.year, chosenDate.year),
    selectableDates = allowedDates
   )
   val selectedDate = picker.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
   DatePickerDialog(
    onDismissRequest = { datePicker = false },
    confirmButton = {
     TextButton(
      onClick = {
       selectedDate?.let { chosenDay = it.toEpochDay(); pickedMinutes = null }
       datePicker = false
      },
      enabled = selectedDate != null && selectedDate <= today
     ) { Text(stringResource(R.string.done)) }
    },
    dismissButton = { TextButton(onClick = { datePicker = false }) { Text(stringResource(R.string.cancel)) } }
   ) { DatePicker(state = picker) }
  }
 }
 if (confirmDelete) {
  AppAlertDialog(
   onDismissRequest = { confirmDelete = false },
   title = { Text(stringResource(R.string.log_delete_confirm)) },
   confirmButton = {
    TextButton(onClick = {
     record?.let { vm.deleteRecord(it.key) }
     confirmDelete = false
     closeAnimated()
    }) { Text(stringResource(R.string.delete)) }
   },
   dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } }
  )
 }
}

@Composable
private fun ManualNoticeBanner(text: String, tint: Color) {
 Surface(
  shape = RoundedCornerShape(14.dp),
  color = tint.copy(alpha = 0.13f),
  modifier = Modifier.fillMaxWidth()
 ) {
  Row(
   Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
   verticalAlignment = Alignment.CenterVertically,
   horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
   Icon(Icons.Rounded.Info, null, tint = tint, modifier = Modifier.size(18.dp))
   Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
  }
 }
}
