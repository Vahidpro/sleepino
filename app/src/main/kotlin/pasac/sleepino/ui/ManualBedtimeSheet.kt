@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package pasac.sleepino.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import pasac.sleepino.R
import pasac.sleepino.core.*
import pasac.sleepino.data.BedtimeEntity
import pasac.sleepino.platform.ManualResult
import java.time.*

@Composable
internal fun ManualBedtimeSheet(
 date: LocalDate, record: BedtimeEntity?, s: DashboardState, vm: AppViewModel,
 onSaved: (LocalDate) -> Unit, onDismiss: () -> Unit
) {
 val p = s.config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val today = s.now.atZone(p.zone()).toLocalDate()
 var chosenDay by rememberSaveable(date, record?.key) { mutableLongStateOf(date.toEpochDay()) }
 val chosenDate = LocalDate.ofEpochDay(chosenDay)
 val (reference, unscheduled) = remember(s.config, chosenDate) { ManualEntry.referenceBedtime(s.config, chosenDate) }
 val defaultTime = (record?.let { Instant.ofEpochMilli(it.confirmed) } ?: reference).atZone(p.zone())
 var pickedMinutes by rememberSaveable(date, record?.key) { mutableStateOf<Int?>(null) }
 val minutes = pickedMinutes ?: (defaultTime.hour * 60 + defaultTime.minute)
 var datePicker by rememberSaveable { mutableStateOf(false) }
 var confirmDelete by rememberSaveable { mutableStateOf(false) }
 var submitting by remember { mutableStateOf(false) }
 val picked = remember(s.config, chosenDate, minutes) { ManualEntry.resolve(s.config, chosenDate, minutes) }
 val future = chosenDate > today || picked > s.now
 val tooEarly = reference.toEpochMilli() <= 0 || picked.toEpochMilli() <= 0
 val existing = if (record == null) s.history.firstOrNull { it.key == chosenDate.toString() } else null
 val delayMs = picked.toEpochMilli() - reference.toEpochMilli()
 val latestOnSaved by rememberUpdatedState(onSaved)
 val latestOnDismiss by rememberUpdatedState(onDismiss)
 AppModalBottomSheet(
  onDismissRequest = onDismiss,
  sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  sheetGesturesEnabled = !submitting,
  properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !submitting, shouldDismissOnClickOutside = !submitting)
 ) {
  Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
   .padding(horizontal = 22.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
   Text(stringResource(if (record == null) R.string.log_add_title else R.string.log_edit_title),
    style = MaterialTheme.typography.titleLarge)
   if (LocalLiquidGlass.current) {
    LiquidGlassOutlinedButton(onClick = { datePicker = true }, enabled = record == null && !submitting, shape = CircleShape, modifier = Modifier.fillMaxWidth().heightIn(min = GlassMetrics.ButtonHeight)) {
     Text(bedtimeNightDate(chosenDate, p, locale))
    }
   } else {
    OutlinedButton(onClick = { datePicker = true }, enabled = record == null && !submitting, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
     Text(bedtimeNightDate(chosenDate, p, locale))
    }
   }
   TimeButton(R.string.log_time, minutes, p) { pickedMinutes = it }
   BedtimeStatusChip(delayMs, unscheduled, p, preview = true)
   Text(stringResource(R.string.log_hint), style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant)
   if (unscheduled) Text(stringResource(R.string.log_unscheduled_notice), style = MaterialTheme.typography.bodySmall)
   if (future) Text(stringResource(R.string.log_future), color = MaterialTheme.colorScheme.error)
   if (tooEarly) Text(stringResource(R.string.log_too_early), color = MaterialTheme.colorScheme.error)
   if (existing != null) Text(stringResource(R.string.log_conflict, clockText(Instant.ofEpochMilli(existing.confirmed), p, locale)),
    color = MaterialTheme.colorScheme.error)
   Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    if (record != null) TextButton(onClick = { confirmDelete = true }, enabled = !submitting) { Text(stringResource(R.string.delete)) }
    Spacer(Modifier.weight(1f))
    TextButton(onClick = onDismiss, enabled = !submitting) { Text(stringResource(R.string.cancel)) }
    val submitManual = {
     submitting = true
     vm.recordManual(chosenDate, minutes, replace = record != null || existing != null) { result ->
      submitting = false
      if (result == ManualResult.Saved || result == ManualResult.Replaced) {
       latestOnSaved(chosenDate)
       latestOnDismiss()
      }
     }
    }
    val submitLabel = stringResource(if (record != null) R.string.save else if (existing != null) R.string.log_replace else R.string.log_record)
    val submitEnabled = !future && !tooEarly && !submitting
    if (LocalLiquidGlass.current) {
     LiquidGlassButton(onClick = submitManual, enabled = submitEnabled) { Text(submitLabel) }
    } else {
     Button(onClick = submitManual, enabled = submitEnabled) { Text(submitLabel) }
    }
   }
  }
 }
 if (datePicker) {
  if (isJalali(p, locale)) {
   JalaliDatePickerDialog(chosenDate, p, locale, false, R.string.today,
    onSelect = { chosenDay = it.toEpochDay() }, onDismiss = { datePicker = false }, maxDate = today)
  } else {
   val allowedDates = remember(today) { object : SelectableDates {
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
   val selected = picker.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
   DatePickerDialog(onDismissRequest = { datePicker = false }, confirmButton = {
    TextButton(onClick = {
     selected?.let { chosenDay = it.toEpochDay() }
     datePicker = false
    }, enabled = selected != null && selected <= today) { Text(stringResource(R.string.done)) }
   }, dismissButton = {
    TextButton(onClick = { datePicker = false }) { Text(stringResource(R.string.cancel)) }
   }) { DatePicker(state = picker) }
  }
 }
 if (confirmDelete) AppAlertDialog(onDismissRequest = { confirmDelete = false },
  title = { Text(stringResource(R.string.log_delete_confirm)) },
  confirmButton = { TextButton(onClick = { record?.let { vm.deleteRecord(it.key) }; confirmDelete = false; onDismiss() }) {
   Text(stringResource(R.string.delete))
  } },
  dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } }
 )
}
