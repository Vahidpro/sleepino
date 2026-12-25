@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package pasac.sleepino.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import pasac.sleepino.R
import pasac.sleepino.core.*
import java.time.DayOfWeek

private enum class QuickTemplate(
 val titleRes: Int,
 val descRes: Int,
 val icon: ImageVector,
 val tint: Color,
 val bedtime: Int,
 val wake: Int,
 val hasWork: Boolean,
 val workStart: Int,
 val workEnd: Int,
 val hasExercise: Boolean,
 val exStart: Int,
 val exEnd: Int,
 val exDaysCount: Int
) {
 OFFICE(
  R.string.template_office, R.string.template_office_desc,
  Icons.Rounded.WorkOutline, WorkColor,
  bedtime = 23 * 60, wake = 7 * 60,
  hasWork = true, workStart = 9 * 60, workEnd = 17 * 60,
  hasExercise = true, exStart = 18 * 60, exEnd = 19 * 60, exDaysCount = 3
 ),
 STUDENT(
  R.string.template_student, R.string.template_student_desc,
  Icons.Rounded.School, FreeColor,
  bedtime = 0, wake = 8 * 60,
  hasWork = false, workStart = 10 * 60, workEnd = 15 * 60,
  hasExercise = true, exStart = 17 * 60, exEnd = 18 * 60, exDaysCount = 4
 ),
 NIGHT_OWL(
  R.string.template_night_owl, R.string.template_night_owl_desc,
  Icons.Rounded.NightsStay, SleepColor,
  bedtime = 1 * 60, wake = 9 * 60,
  hasWork = true, workStart = 10 * 60 + 30, workEnd = 18 * 60 + 30,
  hasExercise = true, exStart = 19 * 60 + 30, exEnd = 20 * 60 + 15, exDaysCount = 3
 ),
 SLEEP_ONLY(
  R.string.template_sleep_only, R.string.template_sleep_only_desc,
  Icons.Rounded.Bedtime, ExerciseColor,
  bedtime = 23 * 60, wake = 7 * 60,
  hasWork = false, workStart = 9 * 60, workEnd = 17 * 60,
  hasExercise = false, exStart = 18 * 60, exEnd = 19 * 60, exDaysCount = 0
 )
}

@Composable
internal fun QuickSetupEditor(
 config: Configuration,
 onComplete: (Configuration) -> Unit
) {
 val p = config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val reduced = LocalReducedMotion.current
 val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
 val weekdays = remember(p.weekStart) { List(7) { DayOfWeek.of((p.weekStart - 1 + it) % 7 + 1) } }
 val defaultWorkMask = remember(p.region) { weekdayMaskForRegion(p.region) }

 var step by rememberSaveable { mutableIntStateOf(0) }
 var selectedTemplate by rememberSaveable { mutableStateOf(QuickTemplate.OFFICE) }
 var bedtime by rememberSaveable { mutableIntStateOf(QuickTemplate.OFFICE.bedtime) }
 var wake by rememberSaveable { mutableIntStateOf(QuickTemplate.OFFICE.wake) }
 var includeWork by rememberSaveable { mutableStateOf(QuickTemplate.OFFICE.hasWork) }
 var workStart by rememberSaveable { mutableIntStateOf(QuickTemplate.OFFICE.workStart) }
 var workEnd by rememberSaveable { mutableIntStateOf(QuickTemplate.OFFICE.workEnd) }
 var workMask by rememberSaveable { mutableIntStateOf(defaultWorkMask) }
 var includeExercise by rememberSaveable { mutableStateOf(QuickTemplate.OFFICE.hasExercise) }
 var exStart by rememberSaveable { mutableIntStateOf(QuickTemplate.OFFICE.exStart) }
 var exEnd by rememberSaveable { mutableIntStateOf(QuickTemplate.OFFICE.exEnd) }
 var exMask by rememberSaveable { mutableIntStateOf(defaultExerciseMask(weekdays, 3)) }

 fun applyTemplate(t: QuickTemplate) {
  selectedTemplate = t
  bedtime = t.bedtime
  wake = t.wake
  includeWork = t.hasWork
  workStart = t.workStart
  workEnd = t.workEnd
  workMask = defaultWorkMask
  includeExercise = t.hasExercise
  exStart = t.exStart
  exEnd = t.exEnd
  exMask = defaultExerciseMask(weekdays, t.exDaysCount)
 }

 Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
  Text(stringResource(R.string.quick_setup), style = glassSheetTitleStyle())

  // 3-step animated progress bar
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
   for (i in 0..2) {
    val active = i <= step
    val barColor by animateColorAsState(
     if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
     enterSpec(reduced, MotionTokens.FastMs),
     label = "quick-step-$i"
    )
    Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(barColor))
   }
  }

  val stepTitle = when (step) {
   0 -> R.string.quick_setup_step_template
   1 -> R.string.quick_setup_step_sleep
   else -> R.string.quick_setup_step_activity
  }
  AnimatedValueText(
   stringResource(stepTitle),
   style = MaterialTheme.typography.titleMedium,
   color = MaterialTheme.colorScheme.onSurfaceVariant,
   label = "quick-step-title"
  )

  AnimatedContent(
   targetState = step,
   transitionSpec = { directionalSlideTransform(reduced, forward = targetState > initialState, isRtl = isRtl, slideFraction = 0.12f) },
   label = "quick-setup-step"
  ) { activeStep ->
   Column(
    Modifier.fillMaxWidth().hideOutgoingContent(activeStep != step),
    verticalArrangement = Arrangement.spacedBy(12.dp)
   ) {
    when (activeStep) {
     0 -> {
      QuickTemplate.entries.forEach { t ->
       val chosen = selectedTemplate == t
       val borderColor by animateColorAsState(
        if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent,
        enterSpec(reduced, MotionTokens.FastMs),
        label = "tpl-border-${t.name}"
       )
       val bgColor by animateColorAsState(
        if (chosen) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalLiquidGlass.current) 0.26f else 0.45f),
        enterSpec(reduced, MotionTokens.FastMs),
        label = "tpl-bg-${t.name}"
       )
       val interactions = remember { MutableInteractionSource() }
       Surface(
        modifier = Modifier
         .fillMaxWidth()
         .tactilePress(interactions, 0.98f)
         .clip(RoundedCornerShape(18.dp))
         .clickable(interactionSource = interactions, indication = LocalIndication.current, role = Role.RadioButton) {
          applyTemplate(t)
         },
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        border = BorderStroke(1.5.dp, borderColor)
       ) {
        Row(
         Modifier.padding(14.dp),
         verticalAlignment = Alignment.CenterVertically,
         horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
         SettingsIconBadge(t.icon, t.tint)
         Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(stringResource(t.titleRes), style = MaterialTheme.typography.titleSmall)
          Text(stringResource(t.descRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
         }
         androidx.compose.animation.AnimatedVisibility(
          visible = chosen,
          enter = chipIconEnter(reduced),
          exit = chipIconExit(reduced)
         ) {
          Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
         }
        }
       }
      }
     }
     1 -> {
      SleepArcDial(
       bedtimeMinutes = bedtime,
       wakeMinutes = wake,
       p = p,
       onChange = { b, w -> bedtime = b; wake = w }
      )
      QuickTimeCard(R.string.bedtime, bedtime, p, onChange = { bedtime = it })
      QuickTimeCard(R.string.wake_time, wake, p, onChange = { wake = it })
     }
     else -> {
      Panel(Modifier.fillMaxWidth()) {
       SwitchRow(R.string.include_work, includeWork, { includeWork = it })
       AnimatedVisibility(includeWork, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
         CompactDayRow(weekdays, workMask, p.region, locale, showPresets = false) { workMask = it }
         QuickTimeCard(R.string.start_time, workStart, p, onChange = { if (it != workEnd) workStart = it })
         QuickTimeCard(R.string.end_time, workEnd, p, onChange = { if (it != workStart) workEnd = it })
        }
       }
      }
      Panel(Modifier.fillMaxWidth()) {
       SwitchRow(R.string.include_exercise, includeExercise, { includeExercise = it })
       AnimatedVisibility(includeExercise, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
         CompactDayRow(weekdays, exMask, p.region, locale, showPresets = false) { exMask = it }
         QuickTimeCard(R.string.start_time, exStart, p, onChange = { if (it != exEnd) exStart = it })
         QuickTimeCard(R.string.end_time, exEnd, p, onChange = { if (it != exStart) exEnd = it })
        }
       }
      }
     }
    }
   }
  }

  Row(
   Modifier.fillMaxWidth(),
   horizontalArrangement = Arrangement.spacedBy(10.dp),
   verticalAlignment = Alignment.CenterVertically
  ) {
   androidx.compose.animation.AnimatedVisibility(
    visible = step > 0,
    enter = pillEnter(reduced),
    exit = pillExit(reduced)
   ) {
    OutlinedButton(
     onClick = { step-- },
     shape = RoundedCornerShape(16.dp),
     modifier = Modifier.heightIn(min = 48.dp)
    ) {
     Text(stringResource(R.string.back))
    }
   }
   val primaryAction: () -> Unit = {
    if (step < 2) {
     step++
    } else {
     val sleepRules = (1..7).map { day ->
      SleepRule(day = day, enabled = true, bedtime = bedtime, wake = wake, durationMinutes = sleepSpanMinutes(bedtime, wake).coerceIn(30, 1200), useWakeTime = true)
     }
     val workRules = (1..7).map { day ->
      val on = includeWork && (workMask and (1 shl (day - 1)) != 0) && workStart != workEnd
      DayRule(day, slots = if (on) listOf(TimeSlot(workStart, workEnd)) else emptyList())
     }
     val exRules = (1..7).map { day ->
      val on = includeExercise && (exMask and (1 shl (day - 1)) != 0) && exStart != exEnd
      DayRule(day, slots = if (on) listOf(TimeSlot(exStart, exEnd)) else emptyList())
     }
     onComplete(
      config.copy(
       prefs = config.prefs.copy(baseSleep = true, baseBedtime = bedtime, baseWake = wake),
       sleep = sleepRules,
       work = workRules,
       exercise = exRules
      )
     )
    }
   }
   val primaryLabel = stringResource(if (step < 2) R.string.quick_setup_next else R.string.quick_setup_apply)
   if (LocalLiquidGlass.current) {
    LiquidGlassButton(
     onClick = primaryAction,
     shape = CircleShape,
     modifier = Modifier.weight(1f).heightIn(min = GlassMetrics.ButtonHeight)
    ) { AnimatedValueText(primaryLabel, label = "quick-setup-cta-glass") }
   } else {
    Button(
     onClick = primaryAction,
     shape = RoundedCornerShape(16.dp),
     modifier = Modifier.weight(1f).heightIn(min = 48.dp)
    ) { AnimatedValueText(primaryLabel, label = "quick-setup-cta-classic") }
   }
  }
 }
}

private fun defaultExerciseMask(weekdays: List<DayOfWeek>, count: Int): Int {
 if (count <= 0) return 0
 val indices = when (count) {
  3 -> listOf(0, 2, 4)
  4 -> listOf(0, 2, 4, 6)
  else -> (0 until count.coerceAtMost(7)).toList()
 }
 var mask = 0
 indices.forEach { idx ->
  weekdays.getOrNull(idx)?.let { day -> mask = mask or (1 shl (day.value - 1)) }
 }
 return mask
}
