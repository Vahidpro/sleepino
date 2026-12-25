@file:OptIn(ExperimentalLayoutApi::class)
package pasac.sleepino.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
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
 onConfirmed: (String) -> Unit,
 pagerOffsetFraction: Float = 0f
) {
 var showRoutine by remember { mutableStateOf(false) }
 var showBreathing by remember { mutableStateOf(false) }
 var showMorning by remember { mutableStateOf(false) }
 var showNightstand by remember { mutableStateOf(false) }
 var showTimeline by remember { mutableStateOf(false) }
 var showThinking by remember { mutableStateOf(false) }
 val activeThinking = remember(s.config, s.now, s.holidays) {
  TimeEngine.activeThinking(s.config, s.now, s.holidays)
 }
 val pendingMorning = remember(s.config, s.now, s.history, s.dismissedMorningKey) {
  pendingMorningCheckIn(s.config, s.now, s.history.map { it.record() }, s.dismissedMorningKey)
 }
 val routineOwner = remember(s.config, s.now) { TimeEngine.routineOwner(s.config, s.now) }
 val routineDone = remember(s.routines, s.config.routine, routineOwner) {
  val key = routineOwner.toString()
  val ids = s.routines.filter { it.ownerDate == key }.map { it.itemId }.toSet()
  s.config.routine.count { it.id in ids }
 }

 BedtimeHero(
  s,
  onConfirm = { vm.confirm(onConfirmed) },
  onSetup = { onEditor("sleep") },
  onSnooze = { onEditor("snooze") },
  onUndo = { s.occurrence?.let { vm.undo(it.key) } },
  onCancelSnooze = { s.occurrence?.let { vm.cancelSnooze(it.key) } },
  onSettings = onSettings,
  onReports = onReports,
  pagerOffsetFraction = pagerOffsetFraction,
  pendingMorning = pendingMorning != null,
  routineDone = routineDone,
  routineTotal = s.config.routine.size,
  onOpenRoutine = { showRoutine = true },
  onOpenBreathing = { showBreathing = true },
  onOpenMorning = { showMorning = true },
  onDismissMorning = { pendingMorning?.let { vm.dismissMorningCheckIn(it.key) } },
  onOpenNightstand = { showNightstand = true },
  onOpenTimeline = { showTimeline = true },
  inThinkingWindow = activeThinking != null,
  onOpenThinking = { showThinking = true },
  onToggleMinimal = { vm.update { it.copy(prefs = it.prefs.copy(minimalHome = !it.prefs.minimalHome)) } }
 )

 if (showRoutine) {
  BedtimeRoutineSheet(
   s = s,
   vm = vm,
   onEditRoutine = { onEditor("routine") },
   onDismiss = { showRoutine = false }
  )
 }
 if (showBreathing) {
  BreathingOverlay(
   p = s.config.prefs,
   now = s.now,
   showGoToSleep = s.occurrence != null && !s.confirmed,
   onGoToSleep = { vm.confirm(onConfirmed) },
   onDismiss = { showBreathing = false }
  )
 }
 if (showMorning && pendingMorning != null) {
  MorningCheckInSheet(
   record = pendingMorning,
   s = s,
   onSave = { wakeMs, quality ->
    vm.recordWakeCheckIn(pendingMorning.key, wakeMs, quality) { showMorning = false }
   },
   onDismiss = { showMorning = false }
  )
 }
 if (showNightstand) {
  NightstandOverlay(
   p = s.config.prefs,
   now = s.now,
   occurrence = s.occurrence,
   onDismiss = { showNightstand = false }
  )
 }
 if (showTimeline) {
  DailyTimelineSheet(s = s, onDismiss = { showTimeline = false })
 }
 if (showThinking) {
  val suggestedMin = activeThinking?.let { span ->
   Duration.between(maxOf(s.now, span.start), span.end).toMinutes().toInt().coerceIn(5, 30)
  } ?: 10
  QuietMindOverlay(
   s = s,
   initialMinutes = suggestedMin,
   showGoToSleep = s.occurrence != null && !s.confirmed,
   onSaveThought = { text, mins -> vm.addThought(text, mins) },
   onDeleteThought = { id -> vm.deleteThought(id) },
   onGoToSleep = { vm.confirm(onConfirmed) },
   onDismiss = { showThinking = false }
  )
 }
}

private enum class HeroMode { UNCONFIGURED, CONFIRMED, COUNTDOWN }

private data class HeroDateText(val main: String, val year: String?)

@Composable fun BedtimeHero(
 s: DashboardState,
 onConfirm: () -> Unit,
 onSetup: () -> Unit,
 onSnooze: () -> Unit,
 onUndo: () -> Unit,
 onCancelSnooze: () -> Unit,
 onSettings: () -> Unit = {},
 onReports: () -> Unit = {},
 pagerOffsetFraction: Float = 0f,
 pendingMorning: Boolean = false,
 routineDone: Int = 0,
 routineTotal: Int = 0,
 onOpenRoutine: () -> Unit = {},
 onOpenBreathing: () -> Unit = {},
 onOpenMorning: () -> Unit = {},
 onDismissMorning: () -> Unit = {},
 onOpenNightstand: () -> Unit = {},
 onOpenTimeline: () -> Unit = {},
 inThinkingWindow: Boolean = false,
 onOpenThinking: () -> Unit = {},
 onToggleMinimal: () -> Unit = {}
) {
 val p = s.config.prefs
 val locale = LocalConfiguration.current.locales[0]
 val localTime = s.now.atZone(p.zone())
 val localDate = localTime.toLocalDate()
 val sleep = s.occurrence
 var lastSleepStart by remember { mutableStateOf(sleep?.start) }
 if (sleep != null) lastSleepStart = sleep.start
 val bedtime = bedtimeDisplay(s.config, s.now, sleep, s.confirmed, s.activeSession, s.holidays)
 val snoozed = bedtime.target?.takeIf { bedtime.stage == BedtimeStage.SNOOZED }
 val skyPhase = bedtime.phase
 val palette = skyPalette(skyPhase)
 val reduced = LocalReducedMotion.current
 val isInspection = LocalInspectionMode.current
 val density = LocalDensity.current
 val tiltOffset by rememberSkyTiltOffset(p.skyParallax && !reduced)
 val swipeShiftPx = with(density) { -pagerOffsetFraction * 42.dp.toPx() }
 val skyParallax = if (reduced || !p.skyParallax) Offset.Zero else Offset(swipeShiftPx + tiltOffset.x, tiltOffset.y)
 val lunarPhase = remember(localDate) { lunarPhaseFraction(s.now) }
 var celebrationTrigger by remember { mutableIntStateOf(0) }
 val inRoutineWindow = sleep != null && !s.confirmed &&
  s.now >= sleep.start.minus(Duration.ofMinutes(p.routineLeadMinutes.toLong()))
 val caffeineCutoff = remember(sleep, p.caffeineCutoffEnabled, p.caffeineCutoffHours) {
  if (p.caffeineCutoffEnabled && sleep != null) {
   sleep.start.minus(Duration.ofHours(p.caffeineCutoffHours.toLong()))
  } else null
 }
 val showCaffeineBadge = caffeineCutoff != null && s.now.isBefore(caffeineCutoff) && !inRoutineWindow && !s.confirmed
 val minimal = p.minimalHome
 val hapticGlobal = LocalHapticFeedback.current
 var showMinimalExit by remember { mutableStateOf(false) }
 LaunchedEffect(minimal) {
  if (!minimal) showMinimalExit = false
 }
 LaunchedEffect(showMinimalExit, minimal) {
  if (minimal && showMinimalExit) {
   delay(3500L)
   showMinimalExit = false
  }
 }
 val colorSpec = motionSpec<Color>(reduced, MotionTokens.SkyMs)
 val skyTop by animateColorAsState(palette.top, colorSpec, label = "sky-top")
 val skyMid by animateColorAsState(palette.mid, colorSpec, label = "sky-mid")
 val skyBottom by animateColorAsState(palette.bottom, colorSpec, label = "sky-bottom")
 val ink by animateColorAsState(palette.ink, colorSpec, label = "sky-ink")
 val muted by animateColorAsState(palette.muted, colorSpec, label = "sky-muted")
 val actionColor by animateColorAsState(palette.actionColor, colorSpec, label = "sky-action")
 val actionInk by animateColorAsState(palette.actionInk, colorSpec, label = "sky-action-ink")
 val sky = remember(skyTop, skyMid, skyBottom) {
  Brush.verticalGradient(listOf(skyTop, skyMid, skyBottom))
 }
 val buttonColors = ButtonDefaults.buttonColors(containerColor = actionColor, contentColor = actionInk)
 val workDay = s.today.workdays > 0
 val glass = LocalLiquidGlass.current
 val dateKey = if (isJalali(p, locale)) {
  val d = remember(localDate) { PersianDates.fromGregorian(localDate) }
  val mainDate = remember(localDate, d, p, locale) {
   "${localDate.dayOfWeek.getDisplayName(DayNameStyle.FULL, locale)}، ${number(d.day, p, locale)} ${jalaliMonthName(d.month, locale)}"
  }
  val yearPart = remember(d, p, locale) { " ${number(d.year, p, locale)}" }
  HeroDateText(mainDate, yearPart.takeIf { p.showYear })
 } else {
  val mainDate = remember(localDate, p, locale) {
   number(localDate.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", locale)), p, locale)
  }
  val yearPart = remember(localDate, p, locale) { " ${number(localDate.year, p, locale)}" }
  HeroDateText(mainDate, yearPart.takeIf { p.showYear })
 }
 val mainStyle = SpanStyle(fontSize = if (glass) GlassMetrics.DateTitleSize else 18.sp, fontWeight = if (glass) FontWeight.SemiBold else FontWeight.Bold, color = ink)
 val yearStyle = SpanStyle(fontSize = if (glass) GlassMetrics.DateYearSize else MaterialTheme.typography.labelLarge.fontSize, fontWeight = FontWeight.Medium, color = muted)
 val heroMode = when {
  sleep == null -> HeroMode.UNCONFIGURED
  s.confirmed -> HeroMode.CONFIRMED
  else -> HeroMode.COUNTDOWN
 }
 val overdue = bedtime.stage == BedtimeStage.OVERDUE
 val showActions = sleep != null && (snoozed != null || s.now >= sleep.start.minus(windDownLead))
 val caption = if (snoozed != null) {
  val until = remember(snoozed, p, locale) { clockText(snoozed, p, locale) }
  stringResource(R.string.snoozed_until, until)
 } else stringResource(if (overdue) R.string.bedtime_overdue else R.string.bedtime_countdown)
 val sizeMod = if (reduced || isInspection) Modifier else Modifier.animateContentSize(enterSpec(false))
 val heroChromeAlpha by animateFloatAsState(
  if (minimal) 0f else 1f,
  enterSpec(reduced, MotionTokens.ThemeMs),
  label = "hero-chrome-alpha"
 )
 val countdownScale by animateFloatAsState(
  if (minimal) 1.09f else 1f,
  enterSpec(reduced, MotionTokens.ThemeMs),
  label = "countdown-minimal-scale"
 )
 val skyHeightFrac by animateFloatAsState(
  if (minimal) 1f else 0.70f,
  enterSpec(reduced, MotionTokens.ThemeMs),
  label = "sky-height-frac"
 )
 val backdropGlowAlpha by animateFloatAsState(
  if (minimal) 0.30f else 1f,
  enterSpec(reduced, MotionTokens.ThemeMs),
  label = "backdrop-glow-alpha"
 )

 if (glass) {
  val overLight = palette.ink.luminance() < 0.25f
  BoxWithConstraints(
   Modifier
    .fillMaxSize()
    .then(
     if (minimal) Modifier.pointerInput(Unit) {
      detectTapGestures { showMinimalExit = !showMinimalExit }
     } else Modifier
    )
  ) {
   val compact = maxHeight < 450.dp
   val countdownSize = remember(compact) {
    TextAutoSize.StepBased(
     minFontSize = if (compact) 22.sp else 34.sp,
     maxFontSize = if (compact) 44.sp else 74.sp,
     stepSize = 2.sp
    )
   }
   val heroCardVPad by animateDpAsState(
    if (minimal) (if (compact) 8.dp else 18.dp) else if (compact) 14.dp else 22.dp,
    enterSpec(reduced, MotionTokens.ThemeMs),
    label = "hero-card-vpad-glass"
   )
   val minimalBottomExtra by animateDpAsState(
    if (minimal) (if (compact) 6.dp else 22.dp) else 0.dp,
    enterSpec(reduced, MotionTokens.ThemeMs),
    label = "minimal-bottom-glass"
   )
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
        listOf(actionColor.copy(alpha = (if (overLight) 0.08f else 0.10f) * backdropGlowAlpha), Color.Transparent),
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
        listOf(skyMid.copy(alpha = 0.14f * backdropGlowAlpha), Color.Transparent),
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
       modifier = Modifier.fillMaxWidth().fillMaxHeight(skyHeightFrac).align(Alignment.TopCenter),
       parallaxOffset = skyParallax,
       lunarPhase = lunarPhase,
       interactive = p.interactiveSky && !minimal
      )
     }
     SleepCelebrationRipple(celebrationTrigger, actionColor, Modifier.fillMaxSize())
    }
   ) {
    Column(
     Modifier
      .fillMaxSize()
      .windowInsetsPadding(WindowInsets.safeDrawing)
      .padding(top = if (compact) 6.dp else 10.dp, bottom = (if (compact) 10.dp else 20.dp) + minimalBottomExtra),
     horizontalAlignment = Alignment.CenterHorizontally
    ) {
     AnimatedVisibility(
      visible = !minimal,
      enter = topBarEnter(reduced),
      exit = topBarExit(reduced)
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
         modifier = Modifier.heightIn(min = GlassMetrics.HeaderPillHeight).then(sizeMod),
         overLightBackdrop = overLight,
         contentColor = ink,
         contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
        ) {
         AnimatedContent(
          targetState = dateKey,
          transitionSpec = { subtleFadeTransform(reduced) },
          label = "hero-date-glass"
         ) { dt ->
          val annotated = buildAnnotatedString {
           withStyle(mainStyle) { append(dt.main) }
           dt.year?.let { withStyle(yearStyle) { append(it) } }
          }
          Text(
           annotated,
           modifier = Modifier.hideOutgoingContent(dt != dateKey),
           style = MaterialTheme.typography.titleMedium,
           maxLines = 1,
           overflow = TextOverflow.Ellipsis
          )
         }
        }
       }
       LiquidGlassIconButton(onClick = onSettings, overLightBackdrop = overLight, contentColor = ink) {
        AppIcon(Icons.Rounded.Settings, R.string.settings, tint = ink, modifier = Modifier.size(GlassMetrics.IconGlyphSize))
       }
      }
     }

     if (compact) {
      SkyIllustration(
       phase = skyPhase,
       reduced = reduced,
       modifier = Modifier.fillMaxWidth().weight(1f),
       parallaxOffset = skyParallax,
       lunarPhase = lunarPhase,
       interactive = p.interactiveSky && !minimal
      )
     } else {
      Spacer(Modifier.weight(1f))
     }
     ContextualPhaseStrip(
      inRoutineWindow = inRoutineWindow && !minimal,
      inThinkingWindow = inThinkingWindow && !s.confirmed && !minimal,
      pendingMorning = pendingMorning && !inRoutineWindow && !minimal,
      routineDone = routineDone,
      routineTotal = routineTotal,
      p = p,
      locale = locale,
      ink = ink,
      muted = muted,
      overLight = overLight,
      glass = true,
      reduced = reduced,
      onOpenRoutine = onOpenRoutine,
      onOpenBreathing = onOpenBreathing,
      onOpenThinking = onOpenThinking,
      onOpenMorning = onOpenMorning,
      onDismissMorning = onDismissMorning
     )
     AnimatedVisibility(
      visible = !minimal,
      enter = sectionEnter(reduced),
      exit = sectionExit(reduced)
     ) {
      Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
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
      contentColor = ink,
      chromeAlpha = heroChromeAlpha
     ) {
      Column(
       Modifier
        .fillMaxWidth()
        .padding(horizontal = if (compact) 16.dp else 22.dp, vertical = heroCardVPad)
        .then(sizeMod),
       horizontalAlignment = Alignment.CenterHorizontally,
       verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp)
      ) {
       AnimatedContent(
        targetState = heroMode,
        transitionSpec = { swapTransform(reduced, durationMillis = MotionTokens.HeroSwapMs, scale = 0.95f) },
        label = "hero-mode-glass"
       ) { mode ->
        val isActive = mode == heroMode
        Column(
         Modifier.fillMaxWidth().hideOutgoingContent(!isActive),
         horizontalAlignment = Alignment.CenterHorizontally,
         verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp)
        ) {
         when (mode) {
          HeroMode.UNCONFIGURED -> {
           Text(
            stringResource(R.string.unconfigured_sleep),
            modifier = Modifier
             .graphicsLayer { scaleX = countdownScale; scaleY = countdownScale }
             .then(
              if (minimal) Modifier.clickable(remember { MutableInteractionSource() }, null) {
               hapticGlobal.performHapticFeedback(HapticFeedbackType.TextHandleMove)
               onToggleMinimal()
              } else Modifier
             ),
            style = MaterialTheme.typography.headlineLarge,
            textAlign = TextAlign.Center,
            color = ink
           )
           AnimatedVisibility(!minimal, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
            LiquidGlassButton(
             onClick = onSetup,
             enabled = isActive && !minimal,
             containerTint = actionColor,
             contentColor = actionInk,
             modifier = Modifier.heightIn(min = GlassMetrics.ButtonHeight)
            ) {
             Text(stringResource(R.string.setup_sleep))
            }
           }
          }
          HeroMode.CONFIRMED -> {
           Text(
            stringResource(R.string.rest_well),
            modifier = Modifier
             .graphicsLayer { scaleX = countdownScale; scaleY = countdownScale }
             .then(
              if (minimal) Modifier.clickable(remember { MutableInteractionSource() }, null) {
               hapticGlobal.performHapticFeedback(HapticFeedbackType.TextHandleMove)
               onToggleMinimal()
              } else Modifier
             ),
            style = MaterialTheme.typography.headlineLarge,
            textAlign = TextAlign.Center,
            color = ink
           )
           AnimatedVisibility(!minimal, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
             LiquidGlassIconButton(
              onClick = onOpenNightstand,
              enabled = isActive && !minimal,
              overLightBackdrop = overLight,
              contentColor = ink
             ) {
              Icon(Icons.Rounded.NightsStay, stringResource(R.string.nightstand_mode), Modifier.size(GlassMetrics.IconGlyphSize))
             }
             LiquidGlassIconButton(
              onClick = onUndo,
              enabled = isActive && !minimal,
              overLightBackdrop = overLight,
              contentColor = ink
             ) {
              Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.undo), Modifier.size(GlassMetrics.IconGlyphSize))
             }
            }
           }
          }
          HeroMode.COUNTDOWN -> {
           AnimatedContent(
            targetState = bedtime.minutes,
            modifier = Modifier
             .fillMaxWidth()
             .graphicsLayer { scaleX = countdownScale; scaleY = countdownScale }
             .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null
             ) {
              hapticGlobal.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onToggleMinimal()
             },
            transitionSpec = { verticalTickerTransform(reduced, increasing = targetState > initialState, slideFraction = 0.14f, durationMillis = 190) },
            label = "hero-countdown-glass"
           ) { mins ->
            Text(
             bedtimeDuration(mins, p),
             modifier = Modifier.fillMaxWidth().hideOutgoingContent(mins != bedtime.minutes),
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
           }
           AnimatedVisibility(
            visible = !minimal,
            enter = sectionEnter(reduced),
            exit = sectionExit(reduced)
           ) {
            AnimatedValueText(
             caption,
             style = MaterialTheme.typography.titleMedium,
             textAlign = TextAlign.Center,
             color = muted,
             label = "hero-caption-glass"
            )
           }
           AnimatedVisibility(
            visible = showActions && !minimal,
            enter = sectionEnter(reduced) + if (reduced) EnterTransition.None else scaleIn(enterSpec(false), initialScale = 0.96f),
            exit = sectionExit(reduced) + if (reduced) ExitTransition.None else scaleOut(exitSpec(false), targetScale = 0.96f)
           ) {
            val haptic = LocalHapticFeedback.current
            val contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            Row(
             Modifier.widthIn(max = 440.dp).fillMaxWidth().height(IntrinsicSize.Min),
             horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
             LiquidGlassButton(
              onClick = { celebrationTrigger++; haptic.performHapticFeedback(HapticFeedbackType.LongPress); onConfirm() },
              enabled = isActive && !minimal,
              containerTint = actionColor,
              contentColor = actionInk,
              shape = CircleShape,
              contentPadding = contentPadding,
              modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = GlassMetrics.ButtonHeight)
             ) {
              Text(stringResource(R.string.go_to_sleep), textAlign = TextAlign.Center)
             }
             LiquidGlassOutlinedButton(
              onClick = if (snoozed != null) onCancelSnooze else onSnooze,
              enabled = isActive && !minimal,
              overLightBackdrop = overLight,
              contentColor = ink,
              shape = CircleShape,
              contentPadding = contentPadding,
              modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = GlassMetrics.ButtonHeight)
             ) {
              AnimatedValueText(
               stringResource(if (snoozed != null) R.string.cancel_snooze else R.string.snooze),
               textAlign = TextAlign.Center,
               label = "snooze-label-glass"
              )
             }
            }
           }
          }
         }
        }
       }
      }
     }

     val showDayBadge = p.showDayType
     val showSleepBadge = p.showBedtime && sleep != null
     val showQuietBadge = !inRoutineWindow && !inThinkingWindow && !s.confirmed
     val badgeTextStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp)
     AnimatedVisibility(
      visible = !minimal && (showDayBadge || showSleepBadge || showCaffeineBadge || showQuietBadge),
      enter = sectionEnter(reduced),
      exit = sectionExit(reduced)
     ) {
      Column {
       Spacer(Modifier.height(if (compact) 10.dp else 16.dp))
       FlowRow(
        modifier = Modifier.padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp)
       ) {
        androidx.compose.animation.AnimatedVisibility(
         visible = showDayBadge,
         enter = badgeEnter(reduced),
         exit = badgeExit(reduced)
        ) {
         val dayBadgeInt = remember { MutableInteractionSource() }
         LiquidGlassPill(
          modifier = Modifier.heightIn(min = GlassMetrics.BadgeHeight).then(sizeMod).tactilePress(dayBadgeInt, 0.95f)
           .clip(CircleShape).clickable(interactionSource = dayBadgeInt, indication = LocalIndication.current, onClick = onOpenTimeline),
          overLightBackdrop = overLight,
          contentColor = ink,
          contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp)
         ) {
          AnimatedContent(
           targetState = workDay,
           transitionSpec = { swapTransform(reduced, MotionTokens.FastMs, scale = 0.90f) },
           label = "day-badge-glass"
          ) { isWork ->
           Row(
            Modifier.hideOutgoingContent(isWork != workDay),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
           ) {
            Icon(if (isWork) Icons.Rounded.WorkOutline else Icons.Rounded.Spa, null, Modifier.size(14.dp), tint = muted)
            Text(stringResource(if (isWork) R.string.work_day else R.string.rest_day), style = badgeTextStyle, color = muted)
           }
          }
         }
        }
        androidx.compose.animation.AnimatedVisibility(
         visible = showSleepBadge,
         enter = badgeEnter(reduced),
         exit = badgeExit(reduced)
        ) {
         lastSleepStart?.let { startInstant ->
          val bedtimeClock = remember(startInstant, p, locale) { clockText(startInstant, p, locale) }
          val bedtimeDesc = "${stringResource(R.string.bedtime)} $bedtimeClock"
          val sleepBadgeInt = remember { MutableInteractionSource() }
          LiquidGlassPill(
           modifier = Modifier.heightIn(min = GlassMetrics.BadgeHeight).then(sizeMod).tactilePress(sleepBadgeInt, 0.95f)
            .clip(CircleShape).clickable(interactionSource = sleepBadgeInt, indication = LocalIndication.current, onClick = onOpenTimeline)
            .semantics(mergeDescendants = true) { contentDescription = bedtimeDesc },
           overLightBackdrop = overLight,
           contentColor = ink,
           contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp)
          ) {
           Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Bedtime, null, Modifier.size(14.dp), tint = muted)
            AnimatedValueText(bedtimeClock, style = badgeTextStyle, color = muted, label = "bedtime-badge-glass")
           }
          }
         }
        }
        androidx.compose.animation.AnimatedVisibility(
         visible = showCaffeineBadge,
         enter = badgeEnter(reduced),
         exit = badgeExit(reduced)
        ) {
         caffeineCutoff?.let { cutoff ->
          val cafInt = remember { MutableInteractionSource() }
          LiquidGlassPill(
           modifier = Modifier.heightIn(min = GlassMetrics.BadgeHeight).then(sizeMod).tactilePress(cafInt, 0.95f)
            .clip(CircleShape).clickable(interactionSource = cafInt, indication = LocalIndication.current, onClick = onOpenTimeline),
           overLightBackdrop = overLight,
           contentColor = ink,
           contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp)
          ) {
           Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.LocalCafe, null, Modifier.size(14.dp), tint = muted)
            Text(stringResource(R.string.caffeine_chip, clockText(cutoff, p, locale)), style = badgeTextStyle, color = muted)
           }
          }
         }
        }
        androidx.compose.animation.AnimatedVisibility(
         visible = showQuietBadge,
         enter = badgeEnter(reduced),
         exit = badgeExit(reduced)
        ) {
         val quietInt = remember { MutableInteractionSource() }
         LiquidGlassPill(
          modifier = Modifier.heightIn(min = GlassMetrics.BadgeHeight).then(sizeMod).tactilePress(quietInt, 0.95f)
           .clip(CircleShape).clickable(interactionSource = quietInt, indication = LocalIndication.current, onClick = onOpenThinking),
          overLightBackdrop = overLight,
          contentColor = ink,
          contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp)
         ) {
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
           Icon(Icons.Rounded.SelfImprovement, null, Modifier.size(14.dp), tint = muted)
           Text(stringResource(R.string.thinking_short), style = badgeTextStyle, color = muted)
          }
         }
        }
       }
      }
     }
    }

    androidx.compose.animation.AnimatedVisibility(
     visible = minimal && showMinimalExit,
     enter = minimalRevealEnter(reduced),
     exit = minimalRevealExit(reduced),
     modifier = Modifier
      .align(Alignment.TopCenter)
      .windowInsetsPadding(WindowInsets.safeDrawing)
      .padding(top = 14.dp)
    ) {
     val exitInt = remember { MutableInteractionSource() }
     LiquidGlassPill(
      modifier = Modifier.heightIn(min = 38.dp).tactilePress(exitInt, 0.95f)
       .clip(CircleShape).clickable(interactionSource = exitInt, indication = LocalIndication.current) {
        hapticGlobal.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onToggleMinimal()
       },
      overLightBackdrop = overLight,
      contentColor = ink,
      contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
     ) {
      Icon(Icons.Rounded.FullscreenExit, null, Modifier.size(16.dp), tint = ink)
      Text(stringResource(R.string.exit_minimal_home), style = MaterialTheme.typography.labelMedium, color = ink)
     }
    }
   }
  }
  return
 }

 BoxWithConstraints(
  Modifier
   .fillMaxSize()
   .background(sky)
   .then(
    if (minimal) Modifier.pointerInput(Unit) {
     detectTapGestures { showMinimalExit = !showMinimalExit }
    } else Modifier
   ),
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
  val minimalBottomClassic by animateDpAsState(
   if (minimal) (if (compact) 8.dp else 22.dp) else 0.dp,
   enterSpec(reduced, MotionTokens.ThemeMs),
   label = "minimal-bottom-classic"
  )
  Column(
   Modifier.fillMaxSize()
    .padding(top = if (compact) 8.dp else 14.dp, bottom = (if (compact) 12.dp else 24.dp) + minimalBottomClassic),
   horizontalAlignment = Alignment.CenterHorizontally
  ) {
   AnimatedVisibility(
    visible = !minimal,
    enter = topBarEnter(reduced),
    exit = topBarExit(reduced)
   ) {
    Box(
     Modifier
      .widthIn(max = 760.dp)
      .fillMaxWidth()
      .padding(horizontal = 18.dp)
      .heightIn(min = if (compact) 40.dp else 48.dp),
     contentAlignment = Alignment.Center
    ) {
     val reportsInteraction = remember { MutableInteractionSource() }
     IconButton(
      onClick = onReports,
      interactionSource = reportsInteraction,
      modifier = Modifier.align(Alignment.CenterStart).sizeIn(minWidth = 48.dp, minHeight = 48.dp).pressScale(reportsInteraction)
     ) {
      AppIcon(Icons.Rounded.BarChart, R.string.statistics, tint = muted)
     }
     AnimatedContent(
      targetState = dateKey,
      modifier = Modifier.padding(horizontal = 52.dp),
      transitionSpec = { subtleFadeTransform(reduced) },
      label = "hero-date-classic"
     ) { dt ->
      val annotated = buildAnnotatedString {
       withStyle(mainStyle) { append(dt.main) }
       dt.year?.let { withStyle(yearStyle) { append(it) } }
      }
      Text(
       annotated,
       modifier = Modifier.hideOutgoingContent(dt != dateKey),
       style = MaterialTheme.typography.titleMedium,
       maxLines = 1,
       overflow = TextOverflow.Ellipsis
      )
     }
     val settingsInteraction = remember { MutableInteractionSource() }
     IconButton(
      onClick = onSettings,
      interactionSource = settingsInteraction,
      modifier = Modifier.align(Alignment.CenterEnd).sizeIn(minWidth = 48.dp, minHeight = 48.dp).pressScale(settingsInteraction)
     ) {
      AppIcon(Icons.Rounded.Settings, R.string.settings, tint = muted)
     }
    }
   }
   Box(Modifier.fillMaxWidth().weight(1f)) {
    SkyIllustration(
     phase = skyPhase,
     reduced = reduced,
     modifier = Modifier.fillMaxSize(),
     parallaxOffset = skyParallax,
     lunarPhase = lunarPhase,
     interactive = p.interactiveSky && !minimal
    )
    SleepCelebrationRipple(celebrationTrigger, actionColor, Modifier.fillMaxSize())
   }
   ContextualPhaseStrip(
    inRoutineWindow = inRoutineWindow && !minimal,
    inThinkingWindow = inThinkingWindow && !s.confirmed && !minimal,
    pendingMorning = pendingMorning && !inRoutineWindow && !minimal,
    routineDone = routineDone,
    routineTotal = routineTotal,
    p = p,
    locale = locale,
    ink = ink,
    muted = muted,
    overLight = palette.ink.luminance() < 0.25f,
    glass = false,
    reduced = reduced,
    onOpenRoutine = onOpenRoutine,
    onOpenBreathing = onOpenBreathing,
    onOpenThinking = onOpenThinking,
    onOpenMorning = onOpenMorning,
    onDismissMorning = onDismissMorning
   )
   AnimatedVisibility(
    visible = !minimal,
    enter = sectionEnter(reduced),
    exit = sectionExit(reduced)
   ) {
    Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
   }
   Column(
    Modifier.padding(horizontal = 18.dp).widthIn(max = 560.dp).fillMaxWidth().then(sizeMod),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 12.dp)
   ) {
    AnimatedContent(
     targetState = heroMode,
     transitionSpec = { swapTransform(reduced, durationMillis = MotionTokens.HeroSwapMs, scale = 0.95f) },
     label = "hero-mode-classic"
    ) { mode ->
     val isActive = mode == heroMode
     Column(
      Modifier.fillMaxWidth().hideOutgoingContent(!isActive),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 12.dp)
     ) {
      when (mode) {
       HeroMode.UNCONFIGURED -> {
        val setupInteraction = remember { MutableInteractionSource() }
        Text(
         stringResource(R.string.unconfigured_sleep),
         modifier = Modifier
          .graphicsLayer { scaleX = countdownScale; scaleY = countdownScale }
          .then(
           if (minimal) Modifier.clickable(remember { MutableInteractionSource() }, null) {
            hapticGlobal.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggleMinimal()
           } else Modifier
          ),
         style = MaterialTheme.typography.headlineLarge,
         textAlign = TextAlign.Center,
         color = ink
        )
        AnimatedVisibility(!minimal, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
         Button(
          onClick = onSetup,
          enabled = isActive && !minimal,
          colors = buttonColors,
          interactionSource = setupInteraction,
          modifier = Modifier.heightIn(min = 48.dp).pressScale(setupInteraction)
         ) {
          Text(stringResource(R.string.setup_sleep))
         }
        }
       }
       HeroMode.CONFIRMED -> {
        val undoInteraction = remember { MutableInteractionSource() }
        val nightstandInteraction = remember { MutableInteractionSource() }
        Text(
         stringResource(R.string.rest_well),
         modifier = Modifier
          .graphicsLayer { scaleX = countdownScale; scaleY = countdownScale }
          .then(
           if (minimal) Modifier.clickable(remember { MutableInteractionSource() }, null) {
            hapticGlobal.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggleMinimal()
           } else Modifier
          ),
         style = MaterialTheme.typography.headlineLarge,
         textAlign = TextAlign.Center,
         color = ink
        )
        AnimatedVisibility(!minimal, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
         Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
          FilledIconButton(
           onClick = onOpenNightstand,
           enabled = isActive && !minimal,
           interactionSource = nightstandInteraction,
           modifier = Modifier.size(48.dp).pressScale(nightstandInteraction),
           colors = IconButtonDefaults.filledIconButtonColors(containerColor = ink.copy(alpha = .12f), contentColor = ink)
          ) {
           Icon(Icons.Rounded.NightsStay, stringResource(R.string.nightstand_mode))
          }
          FilledIconButton(
           onClick = onUndo,
           enabled = isActive && !minimal,
           interactionSource = undoInteraction,
           modifier = Modifier.size(48.dp).pressScale(undoInteraction),
           colors = IconButtonDefaults.filledIconButtonColors(containerColor = ink.copy(alpha = .12f), contentColor = ink)
          ) {
           Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.undo))
          }
         }
        }
       }
       HeroMode.COUNTDOWN -> {
        AnimatedContent(
         targetState = bedtime.minutes,
         modifier = Modifier
          .fillMaxWidth()
          .graphicsLayer { scaleX = countdownScale; scaleY = countdownScale }
          .clickable(
           interactionSource = remember { MutableInteractionSource() },
           indication = null
          ) {
           hapticGlobal.performHapticFeedback(HapticFeedbackType.TextHandleMove)
           onToggleMinimal()
          },
         transitionSpec = { verticalTickerTransform(reduced, increasing = targetState > initialState, slideFraction = 0.14f, durationMillis = 190) },
         label = "hero-countdown-classic"
        ) { mins ->
         Text(
          bedtimeDuration(mins, p),
          modifier = Modifier.fillMaxWidth().hideOutgoingContent(mins != bedtime.minutes),
          style = MaterialTheme.typography.displayLarge.copy(
           lineHeight = TextUnit.Unspecified, letterSpacing = 0.sp, fontWeight = FontWeight.Black,
           lineBreak = LineBreak.Heading
          ),
          autoSize = countdownSize,
          maxLines = 2,
          textAlign = TextAlign.Center,
          color = ink
         )
        }
        AnimatedVisibility(
         visible = !minimal,
         enter = sectionEnter(reduced),
         exit = sectionExit(reduced)
        ) {
         AnimatedValueText(
          caption,
          style = MaterialTheme.typography.titleMedium,
          textAlign = TextAlign.Center,
          color = muted,
          label = "hero-caption-classic"
         )
        }
        AnimatedVisibility(
         visible = showActions && !minimal,
         enter = sectionEnter(reduced) + if (reduced) EnterTransition.None else scaleIn(enterSpec(false), initialScale = 0.96f),
         exit = sectionExit(reduced) + if (reduced) ExitTransition.None else scaleOut(exitSpec(false), targetScale = 0.96f)
        ) {
         val haptic = LocalHapticFeedback.current
         val interaction = remember { MutableInteractionSource() }
         val secondaryInteraction = remember { MutableInteractionSource() }
         val contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
         Row(Modifier.widthIn(max = 440.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Button(
           onClick = { celebrationTrigger++; haptic.performHapticFeedback(HapticFeedbackType.LongPress); onConfirm() },
           enabled = isActive && !minimal,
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
           enabled = isActive && !minimal,
           colors = ButtonDefaults.outlinedButtonColors(contentColor = ink),
           border = BorderStroke(1.dp, ink.copy(alpha = .40f)),
           shape = RoundedCornerShape(18.dp),
           interactionSource = secondaryInteraction,
           contentPadding = contentPadding,
           modifier = Modifier.weight(1f).heightIn(min = 48.dp).pressScale(secondaryInteraction)
          ) {
           AnimatedValueText(
            stringResource(if (snoozed != null) R.string.cancel_snooze else R.string.snooze),
            textAlign = TextAlign.Center,
            label = "snooze-label-classic"
           )
          }
         }
        }
       }
      }
     }
    }
   }
   val showDayBadge = p.showDayType
   val showSleepBadge = p.showBedtime && sleep != null
   val showQuietBadge = !inRoutineWindow && !inThinkingWindow && !s.confirmed
   AnimatedVisibility(
    visible = !minimal && (showDayBadge || showSleepBadge || showCaffeineBadge || showQuietBadge),
    enter = sectionEnter(reduced),
    exit = sectionExit(reduced)
   ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
     Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
     FlowRow(
      modifier = Modifier.padding(horizontal = 18.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
      verticalArrangement = Arrangement.spacedBy(8.dp)
     ) {
      androidx.compose.animation.AnimatedVisibility(
       visible = showDayBadge,
       enter = badgeEnter(reduced),
       exit = badgeExit(reduced)
      ) {
       val dayBadgeInt = remember { MutableInteractionSource() }
       Row(
        Modifier.tactilePress(dayBadgeInt, 0.95f).clip(CircleShape)
         .clickable(interactionSource = dayBadgeInt, indication = LocalIndication.current, onClick = onOpenTimeline)
         .background(ink.copy(alpha = .10f)).padding(horizontal = 12.dp, vertical = 6.dp).then(sizeMod),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
       ) {
        AnimatedContent(
         targetState = workDay,
         transitionSpec = { swapTransform(reduced, MotionTokens.FastMs, scale = 0.90f) },
         label = "day-badge-classic"
        ) { isWork ->
         Row(
          Modifier.hideOutgoingContent(isWork != workDay),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically
         ) {
          Icon(if (isWork) Icons.Rounded.WorkOutline else Icons.Rounded.Spa, null, Modifier.size(14.dp), tint = muted)
          Text(stringResource(if (isWork) R.string.work_day else R.string.rest_day), style = MaterialTheme.typography.labelMedium, color = muted)
         }
        }
       }
      }
      androidx.compose.animation.AnimatedVisibility(
       visible = showSleepBadge,
       enter = badgeEnter(reduced),
       exit = badgeExit(reduced)
      ) {
       lastSleepStart?.let { startInstant ->
        val bedtimeClock = remember(startInstant, p, locale) { clockText(startInstant, p, locale) }
        val bedtimeDesc = "${stringResource(R.string.bedtime)} $bedtimeClock"
        val sleepBadgeInt = remember { MutableInteractionSource() }
        Row(
         Modifier.tactilePress(sleepBadgeInt, 0.95f).clip(CircleShape)
          .clickable(interactionSource = sleepBadgeInt, indication = LocalIndication.current, onClick = onOpenTimeline)
          .background(ink.copy(alpha = .10f)).padding(horizontal = 12.dp, vertical = 6.dp).then(sizeMod)
          .semantics(mergeDescendants = true) { contentDescription = bedtimeDesc },
         horizontalArrangement = Arrangement.spacedBy(6.dp),
         verticalAlignment = Alignment.CenterVertically
        ) {
         Icon(Icons.Rounded.Bedtime, null, Modifier.size(14.dp), tint = muted)
         AnimatedValueText(bedtimeClock, style = MaterialTheme.typography.labelMedium, color = muted, label = "bedtime-badge-classic")
        }
       }
      }
      androidx.compose.animation.AnimatedVisibility(
       visible = showCaffeineBadge,
       enter = badgeEnter(reduced),
       exit = badgeExit(reduced)
      ) {
       caffeineCutoff?.let { cutoff ->
        val cafInt = remember { MutableInteractionSource() }
        Row(
         Modifier.tactilePress(cafInt, 0.95f).clip(CircleShape)
          .clickable(interactionSource = cafInt, indication = LocalIndication.current, onClick = onOpenTimeline)
          .background(ink.copy(alpha = .10f)).padding(horizontal = 12.dp, vertical = 6.dp).then(sizeMod),
         horizontalArrangement = Arrangement.spacedBy(6.dp),
         verticalAlignment = Alignment.CenterVertically
        ) {
         Icon(Icons.Rounded.LocalCafe, null, Modifier.size(14.dp), tint = muted)
         Text(stringResource(R.string.caffeine_chip, clockText(cutoff, p, locale)), style = MaterialTheme.typography.labelMedium, color = muted)
        }
       }
      }
      androidx.compose.animation.AnimatedVisibility(
       visible = showQuietBadge,
       enter = badgeEnter(reduced),
       exit = badgeExit(reduced)
      ) {
       val quietInt = remember { MutableInteractionSource() }
       Row(
        Modifier.tactilePress(quietInt, 0.95f).clip(CircleShape)
         .clickable(interactionSource = quietInt, indication = LocalIndication.current, onClick = onOpenThinking)
         .background(ink.copy(alpha = .10f)).padding(horizontal = 12.dp, vertical = 6.dp).then(sizeMod),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
       ) {
        Icon(Icons.Rounded.SelfImprovement, null, Modifier.size(14.dp), tint = muted)
        Text(stringResource(R.string.thinking_short), style = MaterialTheme.typography.labelMedium, color = muted)
       }
      }
     }
    }
   }
  }

  androidx.compose.animation.AnimatedVisibility(
   visible = minimal && showMinimalExit,
   enter = minimalRevealEnter(reduced),
   exit = minimalRevealExit(reduced),
   modifier = Modifier
    .align(Alignment.TopCenter)
    .windowInsetsPadding(WindowInsets.safeDrawing)
    .padding(top = 14.dp)
  ) {
   val exitInt = remember { MutableInteractionSource() }
   Row(
    Modifier.heightIn(min = 38.dp).tactilePress(exitInt, 0.95f).clip(CircleShape)
     .background(ink.copy(alpha = 0.14f))
     .clickable(interactionSource = exitInt, indication = LocalIndication.current) {
      hapticGlobal.performHapticFeedback(HapticFeedbackType.TextHandleMove)
      onToggleMinimal()
     }
     .padding(horizontal = 14.dp, vertical = 7.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically
   ) {
    Icon(Icons.Rounded.FullscreenExit, null, Modifier.size(16.dp), tint = ink)
    Text(stringResource(R.string.exit_minimal_home), style = MaterialTheme.typography.labelMedium, color = ink)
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

@Composable
private fun ContextualPhaseStrip(
 inRoutineWindow: Boolean,
 inThinkingWindow: Boolean,
 pendingMorning: Boolean,
 routineDone: Int,
 routineTotal: Int,
 p: Preferences,
 locale: java.util.Locale,
 ink: Color,
 muted: Color,
 overLight: Boolean,
 glass: Boolean,
 reduced: Boolean,
 onOpenRoutine: () -> Unit,
 onOpenBreathing: () -> Unit,
 onOpenThinking: () -> Unit,
 onOpenMorning: () -> Unit,
 onDismissMorning: () -> Unit
) {
 AnimatedVisibility(
  visible = inRoutineWindow || inThinkingWindow || pendingMorning,
  enter = badgeEnter(reduced),
  exit = badgeExit(reduced)
 ) {
  FlowRow(
   Modifier.padding(horizontal = 18.dp),
   horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
   verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
   if (inRoutineWindow || inThinkingWindow) {
    if (inRoutineWindow && routineTotal > 0) {
     val routineInt = remember { MutableInteractionSource() }
     val progress = routineDone.toFloat() / routineTotal.coerceAtLeast(1)
     val pillContent: @Composable RowScope.() -> Unit = {
      AnimatedProgressRing(
       progress = progress,
       color = FreeColor,
       trackColor = ink.copy(alpha = 0.22f),
       strokeWidth = 2.5.dp,
       modifier = Modifier.size(16.dp)
      )
      Text(
       "${number(routineDone, p, locale)}/${number(routineTotal, p, locale)} · ${stringResource(R.string.bedtime_routine)}",
       style = MaterialTheme.typography.labelMedium,
       color = ink,
       maxLines = 1,
       overflow = TextOverflow.Ellipsis
      )
     }
     if (glass) {
      LiquidGlassPill(
       modifier = Modifier.heightIn(min = 38.dp).tactilePress(routineInt, 0.95f)
        .clip(CircleShape).clickable(interactionSource = routineInt, indication = LocalIndication.current, onClick = onOpenRoutine),
       overLightBackdrop = overLight,
       contentColor = ink,
       contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
       content = pillContent
      )
     } else {
      Row(
       Modifier.heightIn(min = 38.dp).tactilePress(routineInt, 0.95f).clip(CircleShape)
        .background(ink.copy(alpha = 0.12f))
        .clickable(interactionSource = routineInt, indication = LocalIndication.current, onClick = onOpenRoutine)
        .padding(horizontal = 13.dp, vertical = 6.dp),
       horizontalArrangement = Arrangement.spacedBy(6.dp),
       verticalAlignment = Alignment.CenterVertically,
       content = pillContent
      )
     }
    }
    if (inRoutineWindow) {
     val breatheInt = remember { MutableInteractionSource() }
     val breatheContent: @Composable RowScope.() -> Unit = {
      Icon(Icons.Rounded.Air, null, Modifier.size(15.dp), tint = ink)
      Text(stringResource(R.string.breathing_short), style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
     }
     if (glass) {
      LiquidGlassPill(
       modifier = Modifier.heightIn(min = 38.dp).tactilePress(breatheInt, 0.95f)
        .clip(CircleShape).clickable(interactionSource = breatheInt, indication = LocalIndication.current, onClick = onOpenBreathing),
       overLightBackdrop = overLight,
       contentColor = ink,
       contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
       content = breatheContent
      )
     } else {
      Row(
       Modifier.heightIn(min = 38.dp).tactilePress(breatheInt, 0.95f).clip(CircleShape)
        .background(ink.copy(alpha = 0.12f))
        .clickable(interactionSource = breatheInt, indication = LocalIndication.current, onClick = onOpenBreathing)
        .padding(horizontal = 13.dp, vertical = 6.dp),
       horizontalArrangement = Arrangement.spacedBy(6.dp),
       verticalAlignment = Alignment.CenterVertically,
       content = breatheContent
      )
     }
    }
    val thinkInt = remember { MutableInteractionSource() }
    val thinkContent: @Composable RowScope.() -> Unit = {
     Icon(Icons.Rounded.SelfImprovement, null, Modifier.size(15.dp), tint = ink)
     Text(stringResource(R.string.thinking_short), style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
    }
    if (glass) {
     LiquidGlassPill(
      modifier = Modifier.heightIn(min = 38.dp).tactilePress(thinkInt, 0.95f)
       .clip(CircleShape).clickable(interactionSource = thinkInt, indication = LocalIndication.current, onClick = onOpenThinking),
      overLightBackdrop = overLight,
      contentColor = ink,
      contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
      content = thinkContent
     )
    } else {
     Row(
      Modifier.heightIn(min = 38.dp).tactilePress(thinkInt, 0.95f).clip(CircleShape)
       .background(ink.copy(alpha = 0.12f))
       .clickable(interactionSource = thinkInt, indication = LocalIndication.current, onClick = onOpenThinking)
       .padding(horizontal = 13.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
      content = thinkContent
     )
    }
   } else if (pendingMorning) {
    val morningInt = remember { MutableInteractionSource() }
    val morningContent: @Composable RowScope.() -> Unit = {
     Icon(Icons.Rounded.WbSunny, null, Modifier.size(15.dp), tint = ink)
     Text(stringResource(R.string.morning_checkin_cta), style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
     Icon(
      Icons.Rounded.Close,
      contentDescription = stringResource(R.string.dismiss),
      tint = muted,
      modifier = Modifier.size(16.dp).clickable(onClick = onDismissMorning)
     )
    }
    if (glass) {
     LiquidGlassPill(
      modifier = Modifier.heightIn(min = 38.dp).tactilePress(morningInt, 0.95f)
       .clip(CircleShape).clickable(interactionSource = morningInt, indication = LocalIndication.current, onClick = onOpenMorning),
      overLightBackdrop = overLight,
      contentColor = ink,
      contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
      content = morningContent
     )
    } else {
     Row(
      Modifier.heightIn(min = 38.dp).tactilePress(morningInt, 0.95f).clip(CircleShape)
       .background(ink.copy(alpha = 0.14f))
       .clickable(interactionSource = morningInt, indication = LocalIndication.current, onClick = onOpenMorning)
       .padding(horizontal = 13.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
      content = morningContent
     )
    }
   }
  }
 }
}
