package pasac.sleepino.wear

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pasac.sleepino.R
import pasac.sleepino.ui.AnimatedValueText
import pasac.sleepino.ui.AppAlertDialog
import pasac.sleepino.ui.LiquidGlassButton
import pasac.sleepino.ui.LocalLiquidGlass
import pasac.sleepino.ui.LocalReducedMotion
import pasac.sleepino.ui.enterSpec
import pasac.sleepino.ui.hideOutgoingContent
import pasac.sleepino.ui.pressScale
import pasac.sleepino.ui.sectionEnter
import pasac.sleepino.ui.sectionExit
import pasac.sleepino.ui.swapTransform

@Composable
internal fun WatchConnectionDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state by WatchSyncService.state.collectAsStateWithLifecycle()
    val reduced = LocalReducedMotion.current
    var requestedAction by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }
    var lastCode by remember { mutableStateOf<String?>(null) }
    if (state.code != null) lastCode = state.code

    fun start(action: String) {
        failed = runCatching {
            ContextCompat.startForegroundService(context, Intent(context, WatchSyncService::class.java).setAction(action))
        }.isFailure
    }

    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = requestedAction
        requestedAction = null
        if (granted && action != null) start(action) else failed = true
    }

    fun enable(action: String) {
        if (Build.VERSION.SDK_INT >= 31 && !WatchSyncService.hasPermission(context)) {
            requestedAction = action
            requestPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else start(action)
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.watch_connection)) },
        text = {
            val sizeMod = if (reduced || LocalInspectionMode.current) Modifier else Modifier.animateContentSize(enterSpec(false))
            Column(sizeMod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.watch_pairing_help))
                AnimatedVisibility(state.code != null, enter = sectionEnter(reduced), exit = sectionExit(reduced)) {
                    lastCode?.let {
                        AnimatedValueText(
                            it,
                            style = MaterialTheme.typography.headlineMedium.copy(textDirection = TextDirection.Ltr),
                            label = "watch-pairing-code"
                        )
                    }
                }
                val status = when {
                    failed -> R.string.watch_permission_or_start_failed
                    state.ready -> R.string.watch_sync_running
                    state.enabled -> R.string.watch_enable_bluetooth
                    else -> R.string.watch_sync_paused
                }
                val statusColor by animateColorAsState(
                    if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    enterSpec(reduced),
                    label = "watch-status-color"
                )
                AnimatedValueText(stringResource(status), color = statusColor, label = "watch-status-text")
                AnimatedContent(
                    targetState = state.enabled,
                    transitionSpec = { swapTransform(reduced) },
                    label = "watch-sync-toggle"
                ) { enabled ->
                    Box(Modifier.hideOutgoingContent(enabled != state.enabled)) {
                        if (enabled) {
                            TextButton(onClick = { context.stopService(Intent(context, WatchSyncService::class.java)) }) {
                                Text(stringResource(R.string.watch_pause_sync))
                            }
                        } else {
                            TextButton(onClick = { enable(WatchSyncService.ACTION_ENABLE) }) {
                                Text(stringResource(R.string.watch_resume_sync))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (LocalLiquidGlass.current) {
                LiquidGlassButton(onClick = { enable(WatchSyncService.ACTION_PAIR) }) { Text(stringResource(R.string.watch_generate_code)) }
            } else {
                val btnInt = remember { MutableInteractionSource() }
                Button(onClick = { enable(WatchSyncService.ACTION_PAIR) }, interactionSource = btnInt, modifier = Modifier.pressScale(btnInt)) {
                    Text(stringResource(R.string.watch_generate_code))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } }
    )
}
