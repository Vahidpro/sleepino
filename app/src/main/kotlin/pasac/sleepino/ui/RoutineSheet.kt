@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package pasac.sleepino.ui

import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pasac.sleepino.R
import pasac.sleepino.core.*

internal fun routineItemLabel(item: RoutineItem, resources: Resources): String {
 if (item.text.isNotBlank()) return item.text
 return when (item.defaultKey) {
  1 -> resources.getString(R.string.routine_phone)
  2 -> resources.getString(R.string.routine_teeth)
  3 -> resources.getString(R.string.routine_clothes)
  4 -> resources.getString(R.string.routine_rest)
  else -> item.id
 }
}

private val defaultRoutineItems: List<RoutineItem> = listOf(
 RoutineItem("phone", "", 1),
 RoutineItem("teeth", "", 2),
 RoutineItem("clothes", "", 3),
 RoutineItem("rest", "", 4)
)

@Composable
fun BedtimeRoutineSheet(
 s: DashboardState,
 vm: AppViewModel,
 onEditRoutine: () -> Unit,
 onDismiss: () -> Unit
) {
 val p = s.config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val resources = LocalResources.current
 val reduced = LocalReducedMotion.current
 val haptic = LocalHapticFeedback.current
 val ownerDate = remember(s.config, s.now) { TimeEngine.routineOwner(s.config, s.now) }
 val ownerKey = ownerDate.toString()
 val items = s.config.routine
 val completedIds = remember(s.routines, ownerKey) {
  s.routines.filter { it.ownerDate == ownerKey }.map { it.itemId }.toSet()
 }
 val doneCount = items.count { it.id in completedIds }
 val progress = if (items.isEmpty()) 0f else doneCount.toFloat() / items.size
 val allDone = items.isNotEmpty() && doneCount == items.size
 val sizeMod = if (reduced || LocalInspectionMode.current) Modifier else Modifier.animateContentSize(enterSpec(false))

 AppModalBottomSheet(onDismissRequest = onDismiss) {
  Column(
   Modifier
    .fillMaxWidth()
    .verticalScroll(rememberScrollState())
    .padding(horizontal = 22.dp)
    .padding(bottom = 28.dp)
    .then(sizeMod),
   verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
   Row(
    Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp)
   ) {
    Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
     AnimatedProgressRing(
      progress = progress,
      color = FreeColor,
      trackColor = MaterialTheme.colorScheme.surfaceVariant,
      strokeWidth = 4.5.dp,
      modifier = Modifier.fillMaxSize()
     )
     AnimatedValueText(
      number(doneCount, p, locale),
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurface,
      label = "routine-done-count"
     )
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
     Text(stringResource(R.string.routine), style = glassSheetTitleStyle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
     AnimatedValueText(
      stringResource(R.string.routine_progress, number(doneCount, p, locale), number(items.size, p, locale)),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      label = "routine-progress-text"
     )
    }
    IconButton(
     onClick = { onDismiss(); onEditRoutine() },
     modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
    ) {
     AppIcon(Icons.Rounded.Edit, R.string.manage_routine)
    }
   }

   AnimatedVisibility(visible = allDone, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
    val bannerShape = RoundedCornerShape(18.dp)
    Surface(
     modifier = Modifier.fillMaxWidth(),
     shape = bannerShape,
     color = FreeColor.copy(alpha = 0.16f)
    ) {
     Row(
      Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp)
     ) {
      Icon(Icons.Rounded.CheckCircle, null, tint = FreeColor, modifier = Modifier.size(20.dp))
      Text(
       stringResource(R.string.routine_completed_all),
       style = MaterialTheme.typography.bodyMedium,
       color = MaterialTheme.colorScheme.onSurface
      )
     }
    }
   }

   if (items.isEmpty()) {
    Column(
     Modifier.fillMaxWidth().padding(vertical = 12.dp),
     horizontalAlignment = Alignment.CenterHorizontally,
     verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
     Text(
      stringResource(R.string.routine_empty),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant
     )
     TextButton(onClick = { onDismiss(); onEditRoutine() }) {
      Text(stringResource(R.string.manage_routine))
     }
    }
   } else {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
     items.forEach { item ->
      key(item.id) {
       val checked = item.id in completedIds
       val label = remember(item, resources) { routineItemLabel(item, resources) }
       val interactions = remember { MutableInteractionSource() }
       val checkScale by animateFloatAsState(
        targetValue = if (checked) 1f else 0.85f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.6f, stiffness = 460f),
        label = "routine-check-scale"
       )
       val bgColor by animateColorAsState(
        if (checked) FreeColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalLiquidGlass.current) 0.28f else 0.45f),
        enterSpec(reduced, MotionTokens.FastMs),
        label = "routine-row-bg"
       )
       val textAlpha by animateFloatAsState(
        if (checked) 0.62f else 1f,
        enterSpec(reduced, MotionTokens.FastMs),
        label = "routine-row-alpha"
       )
       val circleBg by animateColorAsState(
        if (checked) FreeColor else Color.Transparent,
        enterSpec(reduced, MotionTokens.FastMs),
        label = "routine-circle-bg"
       )
       val circleBorder by animateColorAsState(
        if (checked) FreeColor else MaterialTheme.colorScheme.outline,
        enterSpec(reduced, MotionTokens.FastMs),
        label = "routine-circle-border"
       )
       val rowShape = RoundedCornerShape(16.dp)
       Row(
        Modifier
         .fillMaxWidth()
         .heightIn(min = 52.dp)
         .tactilePress(interactions, 0.98f)
         .clip(rowShape)
         .background(bgColor)
         .toggleable(
          value = checked,
          interactionSource = interactions,
          indication = LocalIndication.current,
          role = Role.Checkbox
         ) { next ->
          haptic.performHapticFeedback(if (next) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
          vm.toggleRoutine(ownerDate, item.id, next)
         }
         .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
       ) {
        Box(
         Modifier
          .size(24.dp)
          .graphicsLayer { scaleX = checkScale; scaleY = checkScale }
          .clip(CircleShape)
          .background(circleBg)
          .border(
           width = 1.8.dp,
           color = circleBorder,
           shape = CircleShape
          ),
         contentAlignment = Alignment.Center
        ) {
         androidx.compose.animation.AnimatedVisibility(
          visible = checked,
          enter = if (reduced) androidx.compose.animation.EnterTransition.None else fadeIn(enterSpec(false, MotionTokens.FastMs)) + scaleIn(enterSpec(false, MotionTokens.FastMs), initialScale = 0.4f),
          exit = if (reduced) androidx.compose.animation.ExitTransition.None else fadeOut(exitSpec(false, 120)) + scaleOut(exitSpec(false, 120), targetScale = 0.4f)
         ) {
          Icon(Icons.Rounded.Check, null, tint = Color(0xFF0A241E), modifier = Modifier.size(16.dp))
         }
        }
        Text(
         text = label,
         modifier = Modifier.weight(1f).alpha(textAlpha),
         style = MaterialTheme.typography.bodyLarge.copy(
          textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None
         ),
         color = MaterialTheme.colorScheme.onSurface
        )
       }
      }
     }
    }
   }
  }
 }
}

@Composable
internal fun RoutineEditorSheet(
 config: Configuration,
 onSave: (List<RoutineItem>, Int) -> Unit
) {
 val p = config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val resources = LocalResources.current
 val reduced = LocalReducedMotion.current
 val isInspection = LocalInspectionMode.current
 var items by remember(config.routine) { mutableStateOf(config.routine) }
 var leadMinutes by remember(config.prefs.routineLeadMinutes) { mutableIntStateOf(config.prefs.routineLeadMinutes.coerceIn(15, 180)) }
 var draftText by remember { mutableStateOf("") }
 val sizeMod = if (reduced || isInspection) Modifier else Modifier.animateContentSize(enterSpec(false))

 Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
  Text(stringResource(R.string.manage_routine), style = glassSheetTitleStyle())

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
   Text(stringResource(R.string.routine_lead), style = MaterialTheme.typography.labelLarge)
   FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    listOf(30, 45, 60, 90, 120).forEach { mins ->
     AppFilterChip(
      selected = leadMinutes == mins,
      onClick = { leadMinutes = mins },
      label = { Text(stringResource(R.string.n_min, number(mins, p, locale))) }
     )
    }
   }
  }

  Column(modifier = sizeMod, verticalArrangement = Arrangement.spacedBy(8.dp)) {
   items.forEachIndexed { index, item ->
    key(item.id) {
     val label = routineItemLabel(item, resources)
     Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalLiquidGlass.current) 0.22f else 0.35f)
     ) {
      Row(
       Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
       verticalAlignment = Alignment.CenterVertically
      ) {
       Text(
        label,
        Modifier.weight(1f),
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
       )
       IconButton(
        onClick = {
         if (index > 0) {
          val copy = items.toMutableList()
          val prev = copy[index - 1]
          copy[index - 1] = copy[index]
          copy[index] = prev
          items = copy
         }
        },
        enabled = index > 0,
        modifier = Modifier.size(40.dp)
       ) {
        Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.routine_move_up), Modifier.size(20.dp))
       }
       IconButton(
        onClick = {
         if (index < items.lastIndex) {
          val copy = items.toMutableList()
          val next = copy[index + 1]
          copy[index + 1] = copy[index]
          copy[index] = next
          items = copy
         }
        },
        enabled = index < items.lastIndex,
        modifier = Modifier.size(40.dp)
       ) {
        Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.routine_move_down), Modifier.size(20.dp))
       }
       IconButton(
        onClick = { items = items.filterNot { it.id == item.id } },
        modifier = Modifier.size(40.dp)
       ) {
        Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
       }
      }
     }
    }
   }
  }

  val existingLabels = remember(items, resources) { items.map { routineItemLabel(it, resources).lowercase() }.toSet() }
  val suggestions = listOf(
   R.string.routine_suggest_read,
   R.string.routine_suggest_lights,
   R.string.routine_suggest_shower,
   R.string.routine_suggest_journal
  ).map { stringResource(it) }.filter { it.lowercase() !in existingLabels }

  AnimatedVisibility(
   visible = suggestions.isNotEmpty(),
   enter = sectionEnter(reduced),
   exit = sectionExit(reduced)
  ) {
   Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(stringResource(R.string.routine_suggestions), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
     suggestions.forEach { text ->
      AppFilterChip(
       selected = false,
       onClick = {
        if (items.size < 25) {
         items = items + RoutineItem("custom_${System.currentTimeMillis()}_${items.size}", text)
        }
       },
       label = { Text("+ $text") }
      )
     }
    }
   }
  }

  Row(
   Modifier.fillMaxWidth(),
   verticalAlignment = Alignment.CenterVertically,
   horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
   OutlinedTextField(
    value = draftText,
    onValueChange = { if (it.length <= 120) draftText = it },
    modifier = Modifier.weight(1f),
    singleLine = true,
    label = { Text(stringResource(R.string.routine_item)) },
    placeholder = { Text(stringResource(R.string.routine_add_hint)) }
   )
   FilledTonalIconButton(
    onClick = {
     val trimmed = draftText.trim()
     if (trimmed.isNotEmpty() && items.size < 25) {
      val id = "custom_${System.currentTimeMillis()}_${items.size}"
      items = items + RoutineItem(id = id, text = trimmed)
      draftText = ""
     }
    },
    enabled = draftText.trim().isNotEmpty(),
    modifier = Modifier.size(48.dp)
   ) {
    Icon(Icons.Rounded.Add, stringResource(R.string.routine_add_item))
   }
  }

  AnimatedVisibility(
   visible = items.isEmpty(),
   enter = sectionEnter(reduced),
   exit = sectionExit(reduced)
  ) {
   TextButton(onClick = { items = defaultRoutineItems }) {
    Text(stringResource(R.string.routine_restore_defaults))
   }
  }

  val saveBtnMod = Modifier.fillMaxWidth().heightIn(min = 48.dp)
  if (LocalLiquidGlass.current) {
   LiquidGlassButton(
    onClick = { onSave(items, leadMinutes) },
    modifier = saveBtnMod
   ) {
    Text(stringResource(R.string.save))
   }
  } else {
   Button(
    onClick = { onSave(items, leadMinutes) },
    modifier = saveBtnMod
   ) {
    Text(stringResource(R.string.save))
   }
  }
 }
}
