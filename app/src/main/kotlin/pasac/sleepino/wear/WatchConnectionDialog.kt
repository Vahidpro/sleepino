package pasac.sleepino.wear

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pasac.sleepino.R
import pasac.sleepino.ui.AppAlertDialog
import pasac.sleepino.ui.LiquidGlassButton
import pasac.sleepino.ui.LocalLiquidGlass

@Composable
internal fun WatchConnectionDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state by WatchSyncService.state.collectAsStateWithLifecycle()
    var requestedAction by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }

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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.watch_pairing_help))
                state.code?.let {
                    Text(it, style = MaterialTheme.typography.headlineMedium.copy(textDirection = TextDirection.Ltr))
                }
                val status = when {
                    failed -> R.string.watch_permission_or_start_failed
                    state.ready -> R.string.watch_sync_running
                    state.enabled -> R.string.watch_enable_bluetooth
                    else -> R.string.watch_sync_paused
                }
                Text(stringResource(status), color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.enabled) {
                    TextButton(onClick = { context.stopService(Intent(context, WatchSyncService::class.java)) }) {
                        Text(stringResource(R.string.watch_pause_sync))
                    }
                } else {
                    TextButton(onClick = { enable(WatchSyncService.ACTION_ENABLE) }) {
                        Text(stringResource(R.string.watch_resume_sync))
                    }
                }
            }
        },
        confirmButton = {
            if (LocalLiquidGlass.current) {
                LiquidGlassButton(onClick = { enable(WatchSyncService.ACTION_PAIR) }) { Text(stringResource(R.string.watch_generate_code)) }
            } else {
                Button(onClick = { enable(WatchSyncService.ACTION_PAIR) }) { Text(stringResource(R.string.watch_generate_code)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } }
    )
}
