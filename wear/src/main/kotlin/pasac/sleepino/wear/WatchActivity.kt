package pasac.sleepino.wear

import android.Manifest
import android.animation.ValueAnimator
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import java.io.IOException
import java.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import pasac.sleepino.core.BedtimeDisplay
import pasac.sleepino.core.BedtimeStage
import pasac.sleepino.core.SkyPhase
import pasac.sleepino.core.WatchAction
import pasac.sleepino.core.WatchCommand
import pasac.sleepino.core.WatchPlan
import pasac.sleepino.sky.SkyIllustration
import pasac.sleepino.sky.estedad
import pasac.sleepino.sky.skyPalette

class WatchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = WatchRepository.get(this)
        val clock = Clock.systemUTC()
        setContent { WatchHome(repository, clock) }
    }
}

@Composable
private fun WatchHome(repository: WatchRepository, clock: Clock) {
    val plan by repository.plan.collectAsStateWithLifecycle(initialValue = null)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val localized = remember(context, plan?.config?.prefs?.language) { watchResources(context, plan) }
    val direction = if (localized.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr
    var now by remember(clock) { mutableStateOf(clock.instant()) }
    var pairing by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<WatchSyncResult?>(null) }

    LaunchedEffect(lifecycle, repository, clock) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch {
                while (isActive) {
                    now = clock.instant()
                    val millis = now.toEpochMilli()
                    val nextMinute = 60_000L - millis.mod(60_000L)
                    val snooze = plan?.night?.snoozedUntil?.takeIf { it > millis }?.minus(millis)
                    delay(minOf(nextMinute, snooze ?: nextMinute))
                }
            }
            launch {
                while (isActive) {
                    try { repository.refresh() } catch (_: IOException) { /* Continue with the stored plan. */ }
                    delay(60_000)
                }
            }
        }
    }

    fun sync(operation: suspend () -> WatchSyncResult, onSuccess: () -> Unit = {}) {
        if (busy) return
        busy = true
        outcome = null
        scope.launch {
            try {
                outcome = operation()
                if (outcome == WatchSyncResult.SYNCED) onSuccess()
            } catch (_: IOException) {
                outcome = WatchSyncResult.OFFLINE
            } finally {
                busy = false
            }
        }
    }

    BackHandler(pairing && plan != null) { pairing = false; outcome = null }
    val globalReduced = (plan?.config?.prefs?.reduceMotion == true) ||
        !ValueAnimator.areAnimatorsEnabled() ||
        !lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    CompositionLocalProvider(LocalResources provides localized, LocalLayoutDirection provides direction) {
        MaterialTheme {
            val font = if (localized.configuration.locales[0].language == "fa") estedad else FontFamily.SansSerif
            val stored = plan
            val showPairing = stored == null || pairing
            AnimatedContent(
                targetState = showPairing,
                transitionSpec = {
                    if (globalReduced) {
                        (EnterTransition.None togetherWith ExitTransition.None)
                            .using(SizeTransform(clip = false) { _, _ -> snap() })
                    } else {
                        ((fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                            scaleIn(tween(240, easing = FastOutSlowInEasing), initialScale = 0.95f)) togetherWith
                            (fadeOut(tween(170)) + scaleOut(tween(170), targetScale = 0.95f)))
                            .using(SizeTransform(clip = false))
                    }
                },
                label = "watch-screen-mode"
            ) { isPairing ->
                val isActiveScreen = isPairing == showPairing
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(if (!isActiveScreen) Modifier.clearAndSetSemantics {} else Modifier)
                ) {
                    if (isPairing || stored == null) {
                        PairingScreen(
                            repository = repository,
                            busy = busy,
                            outcome = outcome,
                            font = font,
                            reduced = globalReduced,
                            onPair = { address, code -> sync({ repository.link(address, code) }) { pairing = false; outcome = null } },
                            onBack = if (stored == null) null else ({ pairing = false; outcome = null })
                        )
                    } else {
                        val holidays = remember(stored) { stored.holidayProvider() }
                        val display = remember(stored, now) { stored.display(now, holidays) }
                        BedtimeScreen(
                            plan = stored,
                            display = display,
                            font = font,
                            reduced = globalReduced,
                            busy = busy,
                            outcome = outcome,
                            onSync = { sync({ repository.refresh(force = true) }) },
                            onPair = { pairing = true; outcome = null },
                            onAction = { action ->
                                val occurrence = display.occurrence ?: return@BedtimeScreen
                                val command = WatchCommand(action, stored.stateFor(occurrence))
                                sync({ repository.refresh(command = command) })
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BedtimeScreen(
    plan: WatchPlan,
    display: BedtimeDisplay,
    font: FontFamily,
    reduced: Boolean,
    busy: Boolean,
    outcome: WatchSyncResult?,
    onSync: () -> Unit,
    onPair: () -> Unit,
    onAction: (WatchAction) -> Unit
) {
    val phase = display.phase
    val palette = skyPalette(phase)
    val motion = if (reduced) snap<Color>() else tween(500)
    val top by animateColorAsState(palette.top, motion, label = "watch-sky-top")
    val mid by animateColorAsState(palette.mid, motion, label = "watch-sky-middle")
    val bottom by animateColorAsState(palette.bottom, motion, label = "watch-sky-bottom")
    val ink by animateColorAsState(palette.ink, motion, label = "watch-sky-ink")
    val muted by animateColorAsState(palette.muted, motion, label = "watch-sky-muted")
    val resources = LocalResources.current
    val durationText = formatDuration(display.minutes, resources, plan)
    val captionText = display.caption(resources, plan)
    val bedtimeClock = display.bedtimeClock(resources, plan)
    var lastBedtimeClock by remember { mutableStateOf<String?>(null) }
    if (bedtimeClock != null) lastBedtimeClock = bedtimeClock
    val progress = bedtimeProgress(display, plan)
    val animProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = if (reduced) snap() else tween(360, easing = FastOutSlowInEasing),
        label = "watch-progress"
    )
    val actionsVisible = display.stage in setOf(BedtimeStage.WIND_DOWN, BedtimeStage.SNOOZED, BedtimeStage.OVERDUE)
    val targetAccent = when (phase) {
        SkyPhase.OVERDUE -> Color(0xFFF0C27B)
        SkyPhase.WIND_DOWN -> Color(0xFFC5B8FF)
        SkyPhase.RESTING -> Color(0xFF8BBCEB)
        SkyPhase.DAWN, SkyPhase.TWILIGHT -> Color(0xFFFFC5A1)
        else -> palette.actionColor
    }
    val accent by animateColorAsState(targetAccent, motion, label = "watch-accent")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(top, mid, bottom))),
        contentAlignment = Alignment.Center
    ) {
        // Atmospheric celestial sky anchored in the upper half behind the foreground
        SkyIllustration(
            phase = phase,
            reduced = reduced,
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .align(Alignment.TopCenter)
                .alpha(0.72f)
        )

        // Subtle outer radial progress gauge around the round watch rim
        AnimatedVisibility(
            visible = display.stage != BedtimeStage.UNCONFIGURED,
            enter = if (reduced) EnterTransition.None else fadeIn(tween(240)),
            exit = if (reduced) ExitTransition.None else fadeOut(tween(180))
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 4.dp.toPx()
                val inset = stroke / 2f + 4.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                val topLeft = Offset(inset, inset)
                val startAngle = 140f
                val totalSweep = 260f
                drawArc(
                    color = ink.copy(alpha = 0.12f),
                    startAngle = startAngle,
                    sweepAngle = totalSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = accent.copy(alpha = 0.90f),
                    startAngle = startAngle,
                    sweepAngle = totalSweep * animProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top compact bedtime clock pill (clock only, no redundant "Bedtime" label)
            AnimatedVisibility(
                visible = bedtimeClock != null,
                enter = if (reduced) EnterTransition.None else fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.88f),
                exit = if (reduced) ExitTransition.None else fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.88f)
            ) {
                lastBedtimeClock?.let { clockVal ->
                    val desc = stringResource(R.string.bedtime_at, clockVal)
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(ink.copy(alpha = 0.14f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .semantics(mergeDescendants = true) { contentDescription = desc },
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_bedtime),
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = muted
                        )
                        Crossfade(clockVal, animationSpec = if (reduced) snap() else tween(180), label = "watch-clock-pill") { shownClock ->
                            Text(
                                text = shownClock,
                                modifier = if (shownClock != clockVal) Modifier.clearAndSetSemantics {} else Modifier,
                                color = ink,
                                style = TextStyle(
                                    fontSize = 13.sp,
                                    fontFamily = font,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            if (bedtimeClock == null) {
                Spacer(Modifier.height(14.dp))
            }

            // Center hero: large duration + concise stage caption
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp)
                    .then(if (reduced) Modifier else Modifier.animateContentSize()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                AnimatedContent(
                    targetState = display.stage,
                    transitionSpec = {
                        if (reduced) {
                            (EnterTransition.None togetherWith ExitTransition.None)
                                .using(SizeTransform(clip = false) { _, _ -> snap() })
                        } else {
                            ((fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                scaleIn(tween(220), initialScale = 0.94f)) togetherWith
                                (fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.94f)))
                                .using(SizeTransform(clip = false))
                        }
                    },
                    label = "watch-hero-stage"
                ) { activeStage ->
                    val activeHero = activeStage == display.stage
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .then(if (!activeHero) Modifier.clearAndSetSemantics {} else Modifier),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        when (activeStage) {
                            BedtimeStage.UNCONFIGURED -> {
                                Text(
                                    text = stringResource(R.string.no_plan),
                                    color = ink,
                                    fontSize = 15.sp,
                                    fontFamily = font,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2
                                )
                            }
                            BedtimeStage.RESTING -> {
                                Text(
                                    text = stringResource(R.string.resting),
                                    color = ink,
                                    fontSize = 26.sp,
                                    fontFamily = font,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1
                                )
                                Crossfade(captionText, animationSpec = if (reduced) snap() else tween(200), label = "watch-rest-caption") { cap ->
                                    Text(
                                        text = cap,
                                        modifier = if (cap != captionText) Modifier.clearAndSetSemantics {} else Modifier,
                                        color = muted,
                                        fontSize = 12.sp,
                                        fontFamily = font,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            else -> {
                                Crossfade(durationText, animationSpec = if (reduced) snap() else tween(200), label = "watch-duration") { dur ->
                                    val heroFontSize = when {
                                        dur.length <= 8 -> 33.sp
                                        dur.length <= 12 -> 28.sp
                                        else -> 22.sp
                                    }
                                    Text(
                                        text = dur,
                                        modifier = if (dur != durationText) Modifier.clearAndSetSemantics {} else Modifier,
                                        color = ink,
                                        style = TextStyle(
                                            fontSize = heroFontSize,
                                            lineHeight = (heroFontSize.value + 4f).sp,
                                            fontFamily = font,
                                            fontWeight = FontWeight.Black,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Crossfade(captionText, animationSpec = if (reduced) snap() else tween(200), label = "watch-caption") { cap ->
                                    Text(
                                        text = cap,
                                        modifier = if (cap != captionText) Modifier.clearAndSetSemantics {} else Modifier,
                                        color = muted,
                                        fontSize = 12.sp,
                                        fontFamily = font,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                val state = if (busy) R.string.syncing else outcome?.takeIf { it != WatchSyncResult.SYNCED }?.message()
                var lastStateMsg by remember { mutableStateOf<Int?>(null) }
                if (state != null) lastStateMsg = state
                AnimatedVisibility(
                    visible = state != null,
                    enter = if (reduced) EnterTransition.None else fadeIn(tween(180)),
                    exit = if (reduced) ExitTransition.None else fadeOut(tween(150))
                ) {
                    lastStateMsg?.let { msgRes ->
                        Crossfade(msgRes, animationSpec = if (reduced) snap() else tween(160), label = "watch-sync-msg") { res ->
                            Text(
                                text = stringResource(res),
                                modifier = if (res != msgRes) Modifier.clearAndSetSemantics {} else Modifier,
                                color = accent,
                                fontSize = 10.sp,
                                fontFamily = font,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Bottom compact icon button row — all actions visible on one screen
            val btnEnter = if (reduced) EnterTransition.None else fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.75f) + expandHorizontally(tween(200))
            val btnExit = if (reduced) ExitTransition.None else fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.75f) + shrinkHorizontally(tween(150))
            val snoozed = display.stage == BedtimeStage.SNOOZED
            val snoozes = display.occurrence?.let { plan.stateFor(it).snoozes } ?: 0
            Row(
                modifier = if (reduced) Modifier else Modifier.animateContentSize(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedVisibility(actionsVisible, enter = btnEnter, exit = btnExit) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WatchIconButton(
                            icon = R.drawable.ic_check_sleep,
                            label = R.string.go_to_sleep,
                            containerColor = palette.actionColor,
                            contentColor = palette.actionInk,
                            size = 46.dp,
                            reduced = reduced,
                            enabled = !busy
                        ) { onAction(WatchAction.CONFIRM) }

                        if (snoozed || snoozes < plan.config.prefs.maxSnoozes) {
                            WatchIconButton(
                                icon = if (snoozed) R.drawable.ic_cancel_snooze else R.drawable.ic_snooze,
                                label = if (snoozed) R.string.cancel_snooze else R.string.snooze,
                                containerColor = ink.copy(alpha = 0.16f),
                                contentColor = ink,
                                size = 42.dp,
                                reduced = reduced,
                                enabled = !busy
                            ) { onAction(if (snoozed) WatchAction.CANCEL_SNOOZE else WatchAction.SNOOZE) }
                        }
                    }
                }
                AnimatedVisibility(display.stage == BedtimeStage.RESTING, enter = btnEnter, exit = btnExit) {
                    WatchIconButton(
                        icon = R.drawable.ic_undo,
                        label = R.string.undo,
                        containerColor = ink.copy(alpha = 0.18f),
                        contentColor = ink,
                        size = 44.dp,
                        reduced = reduced,
                        enabled = !busy
                    ) { onAction(WatchAction.UNDO) }
                }

                val spin = if (busy && !reduced) {
                    rememberInfiniteTransition(label = "sync-spin").animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
                        label = "sync-angle"
                    ).value
                } else 0f

                WatchIconButton(
                    icon = R.drawable.ic_sync,
                    label = R.string.sync,
                    containerColor = ink.copy(alpha = 0.12f),
                    contentColor = muted,
                    size = 40.dp,
                    iconRotation = spin,
                    reduced = reduced,
                    enabled = !busy,
                    onClick = onSync
                )

                AnimatedVisibility(
                    visible = outcome == WatchSyncResult.UNPAIRED || outcome == WatchSyncResult.OFFLINE,
                    enter = btnEnter,
                    exit = btnExit
                ) {
                    WatchIconButton(
                        icon = R.drawable.ic_link,
                        label = R.string.connect_phone,
                        containerColor = ink.copy(alpha = 0.16f),
                        contentColor = ink,
                        size = 40.dp,
                        reduced = reduced,
                        enabled = !busy,
                        onClick = onPair
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchIconButton(
    icon: Int,
    label: Int,
    containerColor: Color,
    contentColor: Color,
    size: Dp,
    iconRotation: Float = 0f,
    reduced: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val description = stringResource(label)
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) 0.90f else 1f,
        animationSpec = if (reduced) snap() else tween(if (pressed) 85 else 155, easing = FastOutSlowInEasing),
        label = "watch-btn-scale"
    )
    val enabledAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.45f,
        animationSpec = if (reduced) snap() else tween(150),
        label = "watch-btn-alpha"
    )
    val animBg by animateColorAsState(containerColor, if (reduced) snap() else tween(220), label = "watch-btn-bg")
    val animInk by animateColorAsState(contentColor, if (reduced) snap() else tween(220), label = "watch-btn-ink")
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(enabledAlpha)
            .clip(CircleShape)
            .background(animBg)
            .clickable(
                interactionSource = interactions,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Crossfade(icon, animationSpec = if (reduced) snap() else tween(180), label = "watch-btn-icon") { iconRes ->
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(size * 0.50f).rotate(iconRotation),
                tint = animInk
            )
        }
    }
}

private enum class PairingUiState { PERMISSION, NO_PHONES, CODE_ENTRY }

@Composable
private fun PairingScreen(
    repository: WatchRepository,
    busy: Boolean,
    outcome: WatchSyncResult?,
    font: FontFamily,
    reduced: Boolean,
    onPair: (String, String) -> Unit,
    onBack: (() -> Unit)?
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var permission by remember { mutableStateOf(repository.hasBluetoothPermission) }
    var devices by remember { mutableStateOf(repository.pairedDevices()) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var code by rememberSaveable { mutableStateOf("") }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permission = granted
        devices = repository.pairedDevices()
    }
    LaunchedEffect(lifecycle, repository) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            permission = repository.hasBluetoothPermission
            devices = repository.pairedDevices()
        }
    }
    val address = devices.firstOrNull { it.address == selected }?.address ?: devices.singleOrNull()?.address
    val pairState = when {
        !permission && Build.VERSION.SDK_INT >= 31 -> PairingUiState.PERMISSION
        devices.isEmpty() -> PairingUiState.NO_PHONES
        else -> PairingUiState.CODE_ENTRY
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF151831))
            .verticalScroll(rememberScrollState())
            .then(if (reduced) Modifier else Modifier.animateContentSize())
            .padding(horizontal = 22.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(R.string.connect_phone), color = Color.White, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center)
        Text(stringResource(R.string.connect_help), color = Color(0xFFE1DDF4), fontFamily = font, fontSize = 13.sp, textAlign = TextAlign.Center)
        AnimatedContent(
            targetState = pairState,
            transitionSpec = {
                if (reduced) {
                    (EnterTransition.None togetherWith ExitTransition.None)
                        .using(SizeTransform(clip = false) { _, _ -> snap() })
                } else {
                    ((fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f)) togetherWith
                        (fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f)))
                        .using(SizeTransform(clip = false))
                }
            },
            label = "pairing-body"
        ) { current ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (current != pairState) Modifier.clearAndSetSemantics {} else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (current) {
                    PairingUiState.PERMISSION -> {
                        WatchButton(R.string.grant_bluetooth, font) { request.launch(Manifest.permission.BLUETOOTH_CONNECT) }
                    }
                    PairingUiState.NO_PHONES -> {
                        Text(stringResource(R.string.no_phones), color = Color.White, fontFamily = font, fontSize = 13.sp, textAlign = TextAlign.Center)
                    }
                    PairingUiState.CODE_ENTRY -> {
                        if (devices.size > 1) devices.forEach { device ->
                            Button(onClick = { selected = device.address }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                val name = device.name ?: stringResource(R.string.paired_device, device.address.takeLast(5))
                                Text(name, fontFamily = font, fontWeight = if (address == device.address) FontWeight.Bold else FontWeight.Normal, maxLines = 2)
                            }
                        }
                        val label = stringResource(R.string.pairing_code)
                        Text(label, color = Color.White, fontFamily = font, fontSize = 13.sp)
                        BasicTextField(
                            value = code,
                            onValueChange = { value -> code = value.mapNotNull { it.digitToIntOrNull() }.take(6).joinToString("") },
                            enabled = !busy,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            textStyle = TextStyle(color = Color.White, fontSize = 24.sp, textAlign = TextAlign.Center, textDirection = TextDirection.Ltr),
                            cursorBrush = SolidColor(Color.White),
                            modifier = Modifier.fillMaxWidth().border(1.dp, Color(0xFFA99BD0), RoundedCornerShape(16.dp))
                                .padding(vertical = 8.dp).semantics { contentDescription = label }
                        )
                        WatchButton(R.string.connect, font, enabled = !busy && address != null && code.length == 6) {
                            address?.let { onPair(it, code) }
                        }
                    }
                }
            }
        }
        val message = if (busy) R.string.syncing else outcome?.message()
        var lastMessage by remember { mutableStateOf<Int?>(null) }
        if (message != null) lastMessage = message
        AnimatedVisibility(
            visible = message != null,
            enter = if (reduced) EnterTransition.None else fadeIn(tween(180)),
            exit = if (reduced) ExitTransition.None else fadeOut(tween(150))
        ) {
            lastMessage?.let { msgRes ->
                Crossfade(msgRes, animationSpec = if (reduced) snap() else tween(160), label = "pairing-msg") { res ->
                    Text(stringResource(res), color = Color.White, fontFamily = font, fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            }
        }
        AnimatedVisibility(
            visible = onBack != null,
            enter = if (reduced) EnterTransition.None else fadeIn(tween(180)),
            exit = if (reduced) ExitTransition.None else fadeOut(tween(150))
        ) {
            onBack?.let { backAction ->
                WatchButton(R.string.back, font, !busy, backAction)
            }
        }
    }
}

@Composable
private fun WatchButton(label: Int, font: FontFamily, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.widthIn(max = 156.dp).fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 2.dp)
    ) {
        Text(stringResource(label), Modifier.fillMaxWidth(), fontFamily = font, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

private fun WatchSyncResult.message(): Int? = when (this) {
    WatchSyncResult.SYNCED -> R.string.synced
    WatchSyncResult.SKIPPED -> null
    WatchSyncResult.PAIRING_REJECTED -> R.string.pairing_rejected
    WatchSyncResult.UNPAIRED, WatchSyncResult.OFFLINE -> R.string.sync_unavailable
    WatchSyncResult.ACTION_REJECTED -> R.string.action_rejected
    WatchSyncResult.INCOMPATIBLE -> R.string.update_phone
}
