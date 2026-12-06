@file:OptIn(ExperimentalLayoutApi::class)
package pasac.sleepino.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.*
import pasac.sleepino.R
import pasac.sleepino.core.*
import pasac.sleepino.sky.SkyIllustration
import pasac.sleepino.sky.skyPalette
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayNameStyle

@Composable fun Dashboard(
 s: DashboardState,
 vm: AppViewModel,
 onSettings: () -> Unit = {},
 onReports: () -> Unit = {},
 onEditor: (String) -> Unit,
 onConfirmed: (String) -> Unit
) {
 BedtimeHero(
  s,
  onConfirm = { vm.confirm(onConfirmed) },
  onSetup = { onEditor("sleep") },
  onSnooze = { onEditor("snooze") },
  onUndo = { s.occurrence?.let { vm.undo(it.key) } },
  onCancelSnooze = { s.occurrence?.let { vm.cancelSnooze(it.key) } },
  onSettings = onSettings,
  onReports = onReports
 )
}

@Composable fun BedtimeHero(
 s: DashboardState,
 onConfirm: () -> Unit,
 onSetup: () -> Unit,
 onSnooze: () -> Unit,
 onUndo: () -> Unit,
 onCancelSnooze: () -> Unit,
 onSettings: () -> Unit = {},
 onReports: () -> Unit = {}
) {
 val p = s.config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val localTime = s.now.atZone(p.zone())
 val localDate = localTime.toLocalDate()
 val sleep = s.occurrence
 val bedtime = bedtimeDisplay(s.config, s.now, sleep, s.confirmed, s.activeSession, s.holidays)
 val snoozed = bedtime.target?.takeIf { bedtime.stage == BedtimeStage.SNOOZED }
 val skyPhase = bedtime.phase
 val palette = skyPalette(skyPhase)
 val reduced = LocalReducedMotion.current
 val colorSpec = motionSpec<Color>(reduced, 600)
 val skyTop by animateColorAsState(palette.top, colorSpec, label = "sky-top")
 val skyMid by animateColorAsState(palette.mid, colorSpec, label = "sky-mid")
 val skyBottom by animateColorAsState(palette.bottom, colorSpec, label = "sky-bottom")
 val ink by animateColorAsState(palette.ink, colorSpec, label = "sky-ink")
 val muted by animateColorAsState(palette.muted, colorSpec, label = "sky-muted")
 val sky = remember(skyTop, skyMid, skyBottom) {
  Brush.verticalGradient(listOf(skyTop, skyMid, skyBottom))
 }
 val buttonColors = ButtonDefaults.buttonColors(containerColor = palette.actionColor, contentColor = palette.actionInk)
 val workDay = s.today.workdays > 0
 val glass = LocalLiquidGlass.current
 val dateLabel = if (isJalali(p, locale)) {
  val d = remember(localDate) { PersianDates.fromGregorian(localDate) }
  val mainDate = remember(localDate, d, p, locale) {
   "${localDate.dayOfWeek.getDisplayName(DayNameStyle.FULL, locale)}، ${number(d.day, p, locale)} ${jalaliMonthName(d.month, locale)}"
  }
  val yearPart = remember(d, p, locale) { " ${number(d.year, p, locale)}" }
  val mainStyle = SpanStyle(fontSize = if (glass) GlassMetrics.DateTitleSize else 18.sp, fontWeight = if (glass) FontWeight.SemiBold else FontWeight.Bold, color = ink)
  val yearStyle = SpanStyle(fontSize = if (glass) GlassMetrics.DateYearSize else MaterialTheme.typography.labelLarge.fontSize, fontWeight = FontWeight.Medium, color = muted)
  buildAnnotatedString {
   withStyle(mainStyle) { append(mainDate) }
   if (p.showYear) {
    withStyle(yearStyle) { append(yearPart) }
   }
  }
 } else {
  val mainDate = remember(localDate, p, locale) {
   number(localDate.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", locale)), p, locale)
  }
  val yearPart = remember(localDate, p, locale) { " ${number(localDate.year, p, locale)}" }
  val mainStyle = SpanStyle(fontSize = if (glass) GlassMetrics.DateTitleSize else 18.sp, fontWeight = if (glass) FontWeight.SemiBold else FontWeight.Bold, color = ink)
  val yearStyle = SpanStyle(fontSize = if (glass) GlassMetrics.DateYearSize else MaterialTheme.typography.labelLarge.fontSize, fontWeight = FontWeight.Medium, color = muted)
  buildAnnotatedString {
   withStyle(mainStyle) { append(mainDate) }
   if (p.showYear) {
    withStyle(yearStyle) { append(yearPart) }
   }
  }
 }

 if (glass) {
  val overLight = palette.ink.luminance() < 0.25f
  BoxWithConstraints(Modifier.fillMaxSize()) {
   val compact = maxHeight < 450.dp
   val countdownSize = remember(compact) {
    TextAutoSize.StepBased(
     minFontSize = if (compact) 22.sp else 34.sp,
     maxFontSize = if (compact) 44.sp else 74.sp,
     stepSize = 2.sp
    )
   }
   LiquidGlassBackdropHost(
    modifier = Modifier.fillMaxSize(),
    blurRadius = 24.dp,
    backdrop = {
     Box(Modifier.fillMaxSize().background(sky))
     Canvas(Modifier.fillMaxSize()) {
      if (size.minDimension <= 0f) return@Canvas
      val lowerCenter = Offset(size.width * 0.5f, size.height * 0.80f)
      val lowerRadius = size.width * 1.25f
      drawCircle(
       Brush.radialGradient(
        listOf(palette.actionColor.copy(alpha = if (overLight) 0.08f else 0.10f), Color.Transparent),
        center = lowerCenter,
        radius = lowerRadius
       ),
       radius = lowerRadius,
       center = lowerCenter
      )
      val midBloomCenter = Offset(size.width * 0.22f, size.height * 0.68f)
      val midBloomRadius = size.width * 1.15f
      drawCircle(
       Brush.radialGradient(
        listOf(palette.mid.copy(alpha = 0.14f), Color.Transparent),
        center = midBloomCenter,
        radius = midBloomRadius
       ),
       radius = midBloomRadius,
       center = midBloomCenter
      )
     }
     if (!compact) {
      SkyIllustration(
       phase = skyPhase,
       reduced = reduced,
       modifier = Modifier.fillMaxWidth().fillMaxHeight(0.70f).align(Alignment.TopCenter)
      )
     }
    }
   ) {
    Column(
     Modifier
      .fillMaxSize()
      .windowInsetsPadding(WindowInsets.safeDrawing)
      .padding(top = if (compact) 6.dp else 10.dp, bottom = if (compact) 10.dp else 20.dp),
     horizontalAlignment = Alignment.CenterHorizontally
    ) {
     Row(
      Modifier
       .widthIn(max = 760.dp)
       .fillMaxWidth()
       .padding(horizontal = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
     ) {
      LiquidGlassIconButton(onClick = onReports, overLightBackdrop = overLight, contentColor = ink) {
       AppIcon(Icons.Rounded.BarChart, R.string.statistics, tint = ink, modifier = Modifier.size(GlassMetrics.IconGlyphSize))
      }
      Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
       LiquidGlassPill(
        modifier = Modifier.heightIn(min = GlassMetrics.HeaderPillHeight),
        overLightBackdrop = overLight,
        contentColor = ink,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
       ) {
        Text(
         dateLabel,
         style = MaterialTheme.typography.titleMedium,
         maxLines = 1,
         overflow = TextOverflow.Ellipsis
        )
       }
      }
      LiquidGlassIconButton(onClick = onSettings, overLightBackdrop = overLight, contentColor = ink) {
       AppIcon(Icons.Rounded.Settings, R.string.settings, tint = ink, modifier = Modifier.size(GlassMetrics.IconGlyphSize))
      }
     }

     if (compact) {
      SkyIllustration(
       phase = skyPhase,
       reduced = reduced,
       modifier = Modifier.fillMaxWidth().weight(1f)
      )
     } else {
      Spacer(Modifier.weight(1f))
     }

     val cardCorner = if (compact) 26.dp else GlassMetrics.HeroCardRadius
     val cardShape = RoundedCornerShape(cardCorner)
     LiquidGlassSurface(
      modifier = Modifier.padding(horizontal = 18.dp).widthIn(max = 560.dp).fillMaxWidth(),
      shape = cardShape,
      tone = GlassTone.HERO_CARD,
      overLightBackdrop = overLight,
      refract = true,
      cornerRadiusHint = cardCorner,
      contentColor = ink
     ) {
      Column(
       Modifier
        .fillMaxWidth()
        .padding(horizontal = if (compact) 16.dp else 22.dp, vertical = if (compact) 14.dp else 22.dp),
       horizontalAlignment = Alignment.CenterHorizontally,
       verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp)
      ) {
       when {
        sleep == null -> {
         Text(stringResource(R.string.unconfigured_sleep), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center, color = ink)
         LiquidGlassButton(
          onClick = onSetup,
          containerTint = palette.actionColor,
          contentColor = palette.actionInk,
          modifier = Modifier.heightIn(min = GlassMetrics.ButtonHeight)
         ) {
          Text(stringResource(R.string.setup_sleep))
         }
        }
        s.confirmed -> {
         Text(stringResource(R.string.rest_well), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center, color = ink)
         LiquidGlassIconButton(
          onClick = onUndo,
          overLightBackdrop = overLight,
          contentColor = ink
         ) {
          Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.undo), Modifier.size(GlassMetrics.IconGlyphSize))
         }
        }
        else -> {
         val overdue = bedtime.stage == BedtimeStage.OVERDUE
         Text(
          bedtimeDuration(bedtime.minutes, p),
          modifier = Modifier.fillMaxWidth(),
          style = MaterialTheme.typography.displayLarge.copy(
           lineHeight = TextUnit.Unspecified,
           letterSpacing = 0.sp,
           fontWeight = FontWeight.Black,
           lineBreak = LineBreak.Heading,
           shadow = Shadow(
            color = if (overLight) Color.White.copy(alpha = 0.40f) else Color.Black.copy(alpha = 0.30f),
            offset = Offset(0f, 3f),
            blurRadius = 10f
           )
          ),
          autoSize = countdownSize,
          maxLines = 2,
          textAlign = TextAlign.Center,
          color = ink
         )
         val caption = if (snoozed != null) {
          val until = remember(snoozed, p, locale) { clockText(snoozed, p, locale) }
          stringResource(R.string.snoozed_until, until)
         } else stringResource(if (overdue) R.string.bedtime_overdue else R.string.bedtime_countdown)
         Text(caption, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = muted)
         if (snoozed != null || s.now >= sleep.start.minus(windDownLead)) {
          val haptic = LocalHapticFeedback.current
          val contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
          Row(
           Modifier.widthIn(max = 440.dp).fillMaxWidth().height(IntrinsicSize.Min),
           horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
           LiquidGlassButton(
            onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onConfirm() },
            containerTint = palette.actionColor,
            contentColor = palette.actionInk,
            shape = CircleShape,
            contentPadding = contentPadding,
            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = GlassMetrics.ButtonHeight)
           ) {
            Text(stringResource(R.string.go_to_sleep), textAlign = TextAlign.Center)
           }
           LiquidGlassOutlinedButton(
            onClick = if (snoozed != null) onCancelSnooze else onSnooze,
            overLightBackdrop = overLight,
            contentColor = ink,
            shape = CircleShape,
            contentPadding = contentPadding,
            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = GlassMetrics.ButtonHeight)
           ) {
            Text(stringResource(if (snoozed != null) R.string.cancel_snooze else R.string.snooze), textAlign = TextAlign.Center)
           }
          }
         }
        }
       }
      }
     }

     val showDayBadge = p.showDayType
     val showSleepBadge = p.showBedtime && sleep != null
     if (showDayBadge || showSleepBadge) {
      Spacer(Modifier.height(if (compact) 10.dp else 16.dp))
      FlowRow(
       modifier = Modifier.padding(horizontal = 18.dp),
       horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
       verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
       val badgeTextStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp)
       if (showDayBadge) {
        LiquidGlassPill(
         modifier = Modifier.heightIn(min = GlassMetrics.BadgeHeight),
         overLightBackdrop = overLight,
         contentColor = ink,
         contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp)
        ) {
         Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(if (workDay) Icons.Rounded.WorkOutline else Icons.Rounded.Spa, null, Modifier.size(14.dp), tint = muted)
          Text(stringResource(if (workDay) R.string.work_day else R.string.rest_day), style = badgeTextStyle, color = muted)
         }
        }
       }
       if (showSleepBadge) {
        val bedtimeClock = remember(sleep.start, p, locale) { clockText(sleep.start, p, locale) }
        val bedtimeDesc = "${stringResource(R.string.bedtime)} $bedtimeClock"
        LiquidGlassPill(
         modifier = Modifier.heightIn(min = GlassMetrics.BadgeHeight).semantics(mergeDescendants = true) { contentDescription = bedtimeDesc },
         overLightBackdrop = overLight,
         contentColor = ink,
         contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp)
        ) {
         Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Rounded.Bedtime, null, Modifier.size(14.dp), tint = muted)
          Text(bedtimeClock, style = badgeTextStyle, color = muted)
         }
        }
       }
      }
     }
    }
   }
  }
  return
 }

 BoxWithConstraints(
  Modifier
   .fillMaxSize()
   .background(sky),
  contentAlignment = Alignment.TopCenter
 ) {
  val compact = maxHeight < 450.dp
  val countdownSize = remember(compact) {
   TextAutoSize.StepBased(
    minFontSize = if (compact) 22.sp else 34.sp,
    maxFontSize = if (compact) 44.sp else 76.sp,
    stepSize = 2.sp
   )
  }
  Column(
   Modifier.fillMaxSize()
    .padding(top = if (compact) 8.dp else 14.dp, bottom = if (compact) 12.dp else 24.dp),
   horizontalAlignment = Alignment.CenterHorizontally
  ) {
   Box(
    Modifier
     .widthIn(max = 760.dp)
     .fillMaxWidth()
     .padding(horizontal = 18.dp)
     .heightIn(min = if (compact) 40.dp else 48.dp),
    contentAlignment = Alignment.Center
   ) {
    IconButton(
     onClick = onReports,
     modifier = Modifier.align(Alignment.CenterStart).sizeIn(minWidth = 48.dp, minHeight = 48.dp)
    ) {
     AppIcon(Icons.Rounded.BarChart, R.string.statistics, tint = muted)
    }
    Text(
     dateLabel,
     modifier = Modifier.padding(horizontal = 52.dp),
     style = MaterialTheme.typography.titleMedium,
     maxLines = 1,
     overflow = TextOverflow.Ellipsis
    )
    IconButton(
     onClick = onSettings,
     modifier = Modifier.align(Alignment.CenterEnd).sizeIn(minWidth = 48.dp, minHeight = 48.dp)
    ) {
     AppIcon(Icons.Rounded.Settings, R.string.settings, tint = muted)
    }
   }
   SkyIllustration(
    phase = skyPhase,
    reduced = reduced,
    modifier = Modifier.fillMaxWidth().weight(1f)
   )
   Column(
    Modifier.padding(horizontal = 18.dp).widthIn(max = 560.dp).fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 12.dp)
   ) {
    when {
     sleep == null -> {
      Text(stringResource(R.string.unconfigured_sleep), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center, color = ink)
      Button(onClick = onSetup, colors = buttonColors, modifier = Modifier.heightIn(min = 48.dp)) {
       Text(stringResource(R.string.setup_sleep))
      }
     }
     s.confirmed -> {
      Text(stringResource(R.string.rest_well), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center, color = ink)
      FilledIconButton(
       onClick = onUndo,
       modifier = Modifier.size(48.dp),
       colors = IconButtonDefaults.filledIconButtonColors(containerColor = ink.copy(alpha = .12f), contentColor = ink)
      ) {
       Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.undo))
      }
     }
     else -> {
      val overdue = bedtime.stage == BedtimeStage.OVERDUE
      Text(
       bedtimeDuration(bedtime.minutes, p),
       modifier = Modifier.fillMaxWidth(),
       style = MaterialTheme.typography.displayLarge.copy(
        lineHeight = TextUnit.Unspecified, letterSpacing = 0.sp, fontWeight = FontWeight.Black,
        lineBreak = LineBreak.Heading
       ),
       autoSize = countdownSize,
       maxLines = 2,
       textAlign = TextAlign.Center,
       color = ink
      )
      val caption = if (snoozed != null) {
       val until = remember(snoozed, p, locale) { clockText(snoozed, p, locale) }
       stringResource(R.string.snoozed_until, until)
      } else stringResource(if (overdue) R.string.bedtime_overdue else R.string.bedtime_countdown)
      Text(caption, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = muted)
      if (snoozed != null || s.now >= sleep.start.minus(windDownLead)) {
       val haptic = LocalHapticFeedback.current
       val interaction = remember { MutableInteractionSource() }
       val contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
       Row(Modifier.widthIn(max = 440.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
         onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onConfirm() },
         colors = buttonColors,
         shape = RoundedCornerShape(18.dp),
         interactionSource = interaction,
         contentPadding = contentPadding,
         modifier = Modifier.weight(1f).heightIn(min = 48.dp).pressScale(interaction)
        ) {
         Text(stringResource(R.string.go_to_sleep), textAlign = TextAlign.Center)
        }
        OutlinedButton(
         onClick = if (snoozed != null) onCancelSnooze else onSnooze,
         colors = ButtonDefaults.outlinedButtonColors(contentColor = ink),
         border = BorderStroke(1.dp, ink.copy(alpha = .40f)),
         shape = RoundedCornerShape(18.dp),
         contentPadding = contentPadding,
         modifier = Modifier.weight(1f).heightIn(min = 48.dp)
        ) {
         Text(stringResource(if (snoozed != null) R.string.cancel_snooze else R.string.snooze), textAlign = TextAlign.Center)
        }
       }
      }
     }
    }
   }
   val showDayBadge = p.showDayType
   val showSleepBadge = p.showBedtime && sleep != null
   if (showDayBadge || showSleepBadge) {
    Spacer(Modifier.weight(if (compact) .12f else .22f))
    FlowRow(
     modifier = Modifier.padding(horizontal = 18.dp),
     horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
     verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
     if (showDayBadge) {
      Row(
       Modifier.clip(CircleShape).background(ink.copy(alpha = .10f)).padding(horizontal = 12.dp, vertical = 6.dp),
       horizontalArrangement = Arrangement.spacedBy(6.dp),
       verticalAlignment = Alignment.CenterVertically
      ) {
       Icon(if (workDay) Icons.Rounded.WorkOutline else Icons.Rounded.Spa, null, Modifier.size(14.dp), tint = muted)
       Text(stringResource(if (workDay) R.string.work_day else R.string.rest_day), style = MaterialTheme.typography.labelMedium, color = muted)
      }
     }
     if (showSleepBadge) {
      val bedtimeClock = remember(sleep.start, p, locale) { clockText(sleep.start, p, locale) }
      val bedtimeDesc = "${stringResource(R.string.bedtime)} $bedtimeClock"
      Row(
       Modifier.clip(CircleShape).background(ink.copy(alpha = .10f)).padding(horizontal = 12.dp, vertical = 6.dp)
        .semantics(mergeDescendants = true) { contentDescription = bedtimeDesc },
       horizontalArrangement = Arrangement.spacedBy(6.dp),
       verticalAlignment = Alignment.CenterVertically
      ) {
       Icon(Icons.Rounded.Bedtime, null, Modifier.size(14.dp), tint = muted)
       Text(bedtimeClock, style = MaterialTheme.typography.labelMedium, color = muted)
      }
     }
    }
   }
  }
 }
}

@Composable private fun bedtimeDuration(totalMinutes: Long, p: Preferences): String {
 val locale = LocalConfiguration.current.locales[0]
 val hours = (totalMinutes / 60).toInt()
 val minutes = (totalMinutes % 60).toInt()
 if (hours == 0) return pluralStringResource(R.plurals.bedtime_minutes, minutes, number(minutes, p, locale))
 val hoursText = pluralStringResource(R.plurals.bedtime_hours, hours, number(hours, p, locale))
 if (minutes == 0) return hoursText
 val minutesText = pluralStringResource(R.plurals.bedtime_minutes, minutes, number(minutes, p, locale))
 return stringResource(R.string.bedtime_time_parts, hoursText, minutesText)
}

internal fun Modifier.hideOutgoingContent(outgoing: Boolean): Modifier =
 if(outgoing) clearAndSetSemantics { hideFromAccessibility() } else this
