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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
    CompositionLocalProvider(LocalResources provides localized, LocalLayoutDirection provides direction) {
        MaterialTheme {
            val font = if (localized.configuration.locales[0].language == "fa") estedad else FontFamily.SansSerif
            val stored = plan
            if (stored == null || pairing) {
                PairingScreen(
                    repository = repository,
                    busy = busy,
                    outcome = outcome,
                    font = font,
                    onPair = { address, code -> sync({ repository.link(address, code) }) { pairing = false; outcome = null } },
                    onBack = if (stored == null) null else ({ pairing = false; outcome = null })
                )
            } else {
                val holidays = remember(stored) { stored.holidayProvider() }
                val display = remember(stored, now) { stored.display(now, holidays) }
                val reduced = stored.config.prefs.reduceMotion || !ValueAnimator.areAnimatorsEnabled() ||
                    !lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
                BedtimeScreen(
                    plan = stored,
                    display = display,
                    font = font,
                    reduced = reduced,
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
    val progress = bedtimeProgress(display, plan)
    val actionsVisible = display.stage in setOf(BedtimeStage.WIND_DOWN, BedtimeStage.SNOOZED, BedtimeStage.OVERDUE)
    val accent = when (phase) {
        SkyPhase.OVERDUE -> Color(0xFFF0C27B)
        SkyPhase.WIND_DOWN -> Color(0xFFC5B8FF)
        SkyPhase.RESTING -> Color(0xFF8BBCEB)
        SkyPhase.DAWN, SkyPhase.TWILIGHT -> Color(0xFFFFC5A1)
        else -> palette.actionColor
    }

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
        if (display.stage != BedtimeStage.UNCONFIGURED) {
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
                    sweepAngle = totalSweep * progress,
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
            if (bedtimeClock != null) {
                val desc = stringResource(R.string.bedtime_at, bedtimeClock)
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
                    Text(
                        text = bedtimeClock,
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
            } else {
                Spacer(Modifier.height(14.dp))
            }

            // Center hero: large duration + concise stage caption
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                when (display.stage) {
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
                        Text(
                            text = captionText,
                            color = muted,
                            fontSize = 12.sp,
                            fontFamily = font,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    else -> {
                        val heroFontSize = when {
                            durationText.length <= 8 -> 33.sp
                            durationText.length <= 12 -> 28.sp
                            else -> 22.sp
                        }
                        Text(
                            text = durationText,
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
                        Text(
                            text = captionText,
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
                val state = if (busy) R.string.syncing else outcome?.takeIf { it != WatchSyncResult.SYNCED }?.message()
                if (state != null) {
                    Text(
                        text = stringResource(state),
                        color = accent,
                        fontSize = 10.sp,
                        fontFamily = font,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Bottom compact icon button row — all actions visible on one screen
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (actionsVisible) {
                    WatchIconButton(
                        icon = R.drawable.ic_check_sleep,
                        label = R.string.go_to_sleep,
                        containerColor = palette.actionColor,
                        contentColor = palette.actionInk,
                        size = 46.dp,
                        enabled = !busy
                    ) { onAction(WatchAction.CONFIRM) }

                    val snoozed = display.stage == BedtimeStage.SNOOZED
                    val snoozes = display.occurrence?.let { plan.stateFor(it).snoozes } ?: 0
                    if (snoozed || snoozes < plan.config.prefs.maxSnoozes) {
                        WatchIconButton(
                            icon = if (snoozed) R.drawable.ic_cancel_snooze else R.drawable.ic_snooze,
                            label = if (snoozed) R.string.cancel_snooze else R.string.snooze,
                            containerColor = ink.copy(alpha = 0.16f),
                            contentColor = ink,
                            size = 42.dp,
                            enabled = !busy
                        ) { onAction(if (snoozed) WatchAction.CANCEL_SNOOZE else WatchAction.SNOOZE) }
                    }
                } else if (display.stage == BedtimeStage.RESTING) {
                    WatchIconButton(
                        icon = R.drawable.ic_undo,
                        label = R.string.undo,
                        containerColor = ink.copy(alpha = 0.18f),
                        contentColor = ink,
                        size = 44.dp,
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
                    enabled = !busy,
                    onClick = onSync
                )

                if (outcome == WatchSyncResult.UNPAIRED || outcome == WatchSyncResult.OFFLINE) {
                    WatchIconButton(
                        icon = R.drawable.ic_link,
                        label = R.string.connect_phone,
                        containerColor = ink.copy(alpha = 0.16f),
                        contentColor = ink,
                        size = 40.dp,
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
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val description = stringResource(label)
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor.copy(alpha = if (enabled) containerColor.alpha else containerColor.alpha * 0.45f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(size * 0.50f).rotate(iconRotation),
            tint = contentColor.copy(alpha = if (enabled) 1f else 0.5f)
        )
    }
}

@Composable
private fun PairingScreen(
    repository: WatchRepository,
    busy: Boolean,
    outcome: WatchSyncResult?,
    font: FontFamily,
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
    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF151831)).verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(R.string.connect_phone), color = Color.White, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center)
        Text(stringResource(R.string.connect_help), color = Color(0xFFE1DDF4), fontFamily = font, fontSize = 13.sp, textAlign = TextAlign.Center)
        if (!permission && Build.VERSION.SDK_INT >= 31) {
            WatchButton(R.string.grant_bluetooth, font) { request.launch(Manifest.permission.BLUETOOTH_CONNECT) }
        } else if (devices.isEmpty()) {
            Text(stringResource(R.string.no_phones), color = Color.White, fontFamily = font, fontSize = 13.sp, textAlign = TextAlign.Center)
        } else {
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
        val message = if (busy) R.string.syncing else outcome?.message()
        if (message != null) Text(stringResource(message), color = Color.White, fontFamily = font, fontSize = 12.sp, textAlign = TextAlign.Center)
        if (onBack != null) WatchButton(R.string.back, font, !busy, onBack)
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
