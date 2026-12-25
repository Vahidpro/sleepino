@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package pasac.sleepino.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pasac.sleepino.R
import pasac.sleepino.core.SleepRecord
import pasac.sleepino.core.TimeEngine
import java.time.Duration
import java.time.Instant

private data class QualityLevel(val score: Int, val labelRes: Int, val icon: ImageVector, val color: Color)

private val qualityLevels = listOf(
 QualityLevel(1, R.string.quality_1, Icons.Rounded.SentimentVeryDissatisfied, Color(0xFFE97F7F)),
 QualityLevel(2, R.string.quality_2, Icons.Rounded.SentimentDissatisfied, Color(0xFFF3A790)),
 QualityLevel(3, R.string.quality_3, Icons.Rounded.SentimentNeutral, Color(0xFFE5C45B)),
 QualityLevel(4, R.string.quality_4, Icons.Rounded.SentimentSatisfied, Color(0xFF87C9B4)),
 QualityLevel(5, R.string.quality_5, Icons.Rounded.SentimentVerySatisfied, Color(0xFF6CD6A4))
)

internal fun qualityColor(score: Int): Color =
 qualityLevels.firstOrNull { it.score == score }?.color ?: FreeColor

internal fun qualityIcon(score: Int): ImageVector =
 qualityLevels.firstOrNull { it.score == score }?.icon ?: Icons.Rounded.SentimentSatisfied

@Composable
fun MorningCheckInSheet(
 record: SleepRecord,
 s: DashboardState,
 onSave: (Long, Int) -> Unit,
 onDismiss: () -> Unit
) {
 val p = s.config.prefs
 val zone = p.zone()
 val context = LocalContext.current
 val reduced = LocalReducedMotion.current
 val haptic = LocalHapticFeedback.current
 val nowZoned = remember(s.now, zone) { s.now.atZone(zone) }
 var wakeMinutes by remember(record.key) { mutableIntStateOf(nowZoned.hour * 60 + nowZoned.minute) }
 var selectedQuality by remember(record.key) { mutableIntStateOf(record.quality ?: 4) }

 val bedInstant = remember(record.confirmed) { Instant.ofEpochMilli(record.confirmed) }
 val wakeInstant = remember(wakeMinutes, bedInstant, zone, nowZoned) {
  val todayCandidate = TimeEngine.localInstant(nowZoned.toLocalDate(), wakeMinutes, zone)
  if (todayCandidate.isAfter(bedInstant)) todayCandidate
  else TimeEngine.localInstant(nowZoned.toLocalDate().plusDays(1), wakeMinutes, zone)
 }
 val sleepSeconds = remember(bedInstant, wakeInstant) {
  Duration.between(bedInstant, wakeInstant).seconds.coerceAtLeast(0L)
 }
 val validDuration = wakeInstant.isAfter(bedInstant) && sleepSeconds <= 24 * 3600L

 AppModalBottomSheet(onDismissRequest = onDismiss) {
  Column(
   Modifier
    .fillMaxWidth()
    .verticalScroll(rememberScrollState())
    .padding(horizontal = 22.dp)
    .padding(bottom = 28.dp),
   verticalArrangement = Arrangement.spacedBy(18.dp)
  ) {
   Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(stringResource(R.string.morning_checkin_title), style = glassSheetTitleStyle())
    Text(
     stringResource(R.string.morning_checkin_subtitle),
     style = MaterialTheme.typography.bodyMedium,
     color = MaterialTheme.colorScheme.onSurfaceVariant
    )
   }

   TimeButton(
    label = R.string.morning_checkin_wake_time,
    minutes = wakeMinutes,
    p = p,
    onChange = { wakeMinutes = it }
   )

   AnimatedVisibility(
    visible = validDuration,
    enter = sectionEnter(reduced),
    exit = sectionExit(reduced)
   ) {
    Surface(
     shape = RoundedCornerShape(14.dp),
     color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalLiquidGlass.current) 0.25f else 0.45f)
    ) {
     Row(
      Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
     ) {
      Icon(Icons.Rounded.WbSunny, null, tint = ExerciseColor, modifier = Modifier.size(18.dp))
      AnimatedValueText(
       stringResource(R.string.morning_checkin_duration, duration(context, sleepSeconds, p)),
       style = MaterialTheme.typography.bodyMedium,
       label = "morning-sleep-duration"
      )
     }
    }
   }

   Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(stringResource(R.string.morning_checkin_quality), style = MaterialTheme.typography.titleSmall)
    Row(
     Modifier.fillMaxWidth(),
     horizontalArrangement = Arrangement.SpaceBetween,
     verticalAlignment = Alignment.CenterVertically
    ) {
     qualityLevels.forEach { level ->
      val isSelected = selectedQuality == level.score
      val scale by animateFloatAsState(
       if (isSelected) 1.12f else 1f,
       animationSpec = if (reduced) snap() else spring(dampingRatio = 0.65f, stiffness = 420f),
       label = "quality-scale-${level.score}"
      )
      val bg by animateColorAsState(
       if (isSelected) level.color.copy(alpha = 0.24f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (LocalLiquidGlass.current) 0.22f else 0.4f),
       enterSpec(reduced, MotionTokens.FastMs),
       label = "quality-bg-${level.score}"
      )
      val borderColor by animateColorAsState(
       if (isSelected) level.color else Color.Transparent,
       enterSpec(reduced, MotionTokens.FastMs),
       label = "quality-border-${level.score}"
      )
      val iconTint by animateColorAsState(
       if (isSelected) level.color else MaterialTheme.colorScheme.onSurfaceVariant,
       enterSpec(reduced, MotionTokens.FastMs),
       label = "quality-icon-${level.score}"
      )
      val levelLabel = stringResource(level.labelRes)
      val interactions = remember { MutableInteractionSource() }
      Box(
       Modifier
        .size(52.dp)
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(CircleShape)
        .background(bg)
        .border(1.8.dp, borderColor, CircleShape)
        .clickable(
         interactionSource = interactions,
         indication = LocalIndication.current,
         role = Role.RadioButton
        ) {
         haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
         selectedQuality = level.score
        }
        .semantics {
         selected = isSelected
         contentDescription = levelLabel
        },
       contentAlignment = Alignment.Center
      ) {
       Icon(
        level.icon,
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(26.dp)
       )
      }
     }
    }
    val chosenLevel = qualityLevels.first { it.score == selectedQuality }
    AnimatedValueText(
     stringResource(chosenLevel.labelRes),
     style = MaterialTheme.typography.labelLarge,
     color = chosenLevel.color,
     modifier = Modifier.align(Alignment.CenterHorizontally),
     label = "quality-label"
    )
   }

   val btnMod = Modifier.fillMaxWidth().heightIn(min = 48.dp)
   if (LocalLiquidGlass.current) {
    LiquidGlassButton(
     onClick = { onSave(wakeInstant.toEpochMilli(), selectedQuality) },
     enabled = validDuration,
     modifier = btnMod
    ) {
     Text(stringResource(R.string.save))
    }
   } else {
    Button(
     onClick = { onSave(wakeInstant.toEpochMilli(), selectedQuality) },
     enabled = validDuration,
     modifier = btnMod
    ) {
     Text(stringResource(R.string.save))
    }
   }
  }
 }
}
