package pasac.sleepino.wear

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import pasac.sleepino.MainActivity
import pasac.sleepino.R
import pasac.sleepino.core.HolidayState
import pasac.sleepino.core.Preferences
import pasac.sleepino.core.TimeEngine
import pasac.sleepino.core.WatchAction
import pasac.sleepino.core.WatchCommand
import pasac.sleepino.core.WatchPlan
import pasac.sleepino.core.WatchProtocol
import pasac.sleepino.core.WatchReply
import pasac.sleepino.core.WatchReplyStatus
import pasac.sleepino.core.WatchRequest
import pasac.sleepino.core.watchNight
import pasac.sleepino.data.ConfigurationStore
import pasac.sleepino.data.HistoryDao
import pasac.sleepino.data.HolidayRepository
import pasac.sleepino.platform.ReminderController
import pasac.sleepino.platform.localizedContext

internal data class WatchConnectionState(val enabled: Boolean = false, val ready: Boolean = false, val code: String? = null)

@AndroidEntryPoint
class WatchSyncService : Service() {
    @Inject lateinit var store: ConfigurationStore
    @Inject lateinit var history: HistoryDao
    @Inject lateinit var holidays: HolidayRepository
    @Inject lateinit var reminderController: ReminderController
    @Inject lateinit var clock: Clock

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val authority = PairingAuthority()
    private val credentials by lazy { getSharedPreferences("watch_connection", Context.MODE_PRIVATE) }
    private var listener: Job? = null
    private var codeExpiry: Job? = null
    @Volatile private var server: BluetoothServerSocket? = null
    @Volatile private var client: BluetoothSocket? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !hasPermission(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startNotification()
        status.update { it.copy(enabled = true) }
        if (intent?.action == ACTION_PAIR) {
            val code = authority.issue()
            status.update { it.copy(code = code) }
            codeExpiry?.cancel()
            codeExpiry = scope.launch {
                delay(PairingAuthority.validMillis)
                status.update { if (it.code == code) it.copy(code = null) else it }
            }
        }
        if (listener?.isActive != true) listener = scope.launch { listen(adapter) }
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private suspend fun listen(adapter: BluetoothAdapter) = coroutineScope {
        while (isActive && hasPermission(this@WatchSyncService)) {
            try {
                adapter.listenUsingRfcommWithServiceRecord("Sleepino", WatchProtocol.serviceId).use { socket ->
                    server = socket
                    status.update { it.copy(ready = true) }
                    while (isActive) {
                        val peer = socket.accept()
                        client = peer
                        try {
                            if (isActive) respond(peer)
                        } finally {
                            closeQuietly(peer)
                            client = null
                        }
                    }
                }
            } catch (_: IOException) {
                delay(4_000)
            } catch (_: SecurityException) {
                break
            } finally {
                server = null
                status.update { it.copy(ready = false) }
            }
        }
        if (isActive) stopSelf()
    }

    @SuppressLint("MissingPermission")
    private suspend fun respond(socket: BluetoothSocket) = coroutineScope {
        val deadline = launch { delay(7_000); closeQuietly(socket) }
        try {
            if (socket.remoteDevice.bondState != BluetoothDevice.BOND_BONDED) return@coroutineScope
            val request = WatchProtocol.json.decodeFromString<WatchRequest>(
                WatchProtocol.read(socket.inputStream, WatchProtocol.maxRequestBytes)
            )
            val reply = reply(socket.remoteDevice.address, request)
            WatchProtocol.write(socket.outputStream, WatchProtocol.json.encodeToString(WatchReply.serializer(), reply), WatchProtocol.maxReplyBytes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            // A disconnected peer can retry a read. Writes are checked against the night's current state.
        } catch (_: IllegalArgumentException) {
            // Invalid or incompatible payload from the paired device.
        } catch (_: SecurityException) {
            // Bluetooth permission was revoked during the exchange.
        } finally {
            deadline.cancel()
        }
    }

    private suspend fun reply(address: String, request: WatchRequest): WatchReply {
        if (request.version != WatchProtocol.version) return WatchReply(WatchReplyStatus.INCOMPATIBLE)
        if (request.credential.length != 36 || runCatching { UUID.fromString(request.credential) }.isFailure) {
            return WatchReply(WatchReplyStatus.UNPAIRED)
        }
        val known = credentials.getString(address, null)
        if (known == null || !MessageDigest.isEqual(known.encodeToByteArray(), request.credential.encodeToByteArray())) {
            val code = request.pairingCode ?: return WatchReply(WatchReplyStatus.UNPAIRED)
            if (request.command != null || !authority.verify(code)) {
                if (!authority.hasCode()) status.update { it.copy(code = null) }
                return WatchReply(WatchReplyStatus.PAIRING_REJECTED)
            }
            status.update { it.copy(code = null) }
            if (!credentials.edit().putString(address, request.credential).commit()) throw IOException("Cannot save watch pairing")
        }
        val applied = request.command?.let { apply(it) } ?: true
        return WatchReply(if (applied) WatchReplyStatus.OK else WatchReplyStatus.ACTION_REJECTED, buildPlan())
    }

    private suspend fun apply(command: WatchCommand): Boolean {
        val night = command.expected
        return when (command.action) {
            WatchAction.CONFIRM -> reminderController.confirm(night.key, expected = night) != null
            WatchAction.SNOOZE -> reminderController.snooze(owner = night.key, expected = night)
            WatchAction.CANCEL_SNOOZE -> reminderController.cancelSnooze(night.key, expected = night)
            WatchAction.UNDO -> reminderController.undo(night.key, expected = night) != null
        }
    }

    private suspend fun buildPlan(): WatchPlan {
        val config = store.get()
        val prefs = config.prefs
        val now = clock.instant()
        val zone = prefs.zone()
        val today = now.atZone(zone).toLocalDate()
        val from = today.minusDays(2)
        val through = today.plusDays(45)
        val daysOff = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= through }
            .filter { holidays.status(it, prefs.region) == HolidayState.HOLIDAY }.map { it.toString() }.toSet()
        val occurrence = if (prefs.onboarded) TimeEngine.activeSleep(config, now) else null
        val current = occurrence?.let { watchNight(it, store.session(), history.find(it.key)?.confirmed) }
        val language = localizedContext(this, prefs).resources.configuration.locales[0].language
        val watchPrefs = Preferences(
            language = if (language == "fa") "fa" else "en",
            persianNumerals = language == "fa",
            clock24 = prefs.clock24,
            reduceMotion = prefs.reduceMotion,
            region = prefs.region,
            zoneId = zone.id,
            countWorkRemaining = prefs.countWorkRemaining,
            snoozeMinutes = prefs.snoozeMinutes,
            maxSnoozes = prefs.maxSnoozes,
            baseSleep = prefs.onboarded && prefs.baseSleep,
            baseBedtime = prefs.baseBedtime,
            baseWake = prefs.baseWake,
            showBedtime = prefs.showBedtime
        )
        val watchConfig = config.copy(
            prefs = watchPrefs,
            sleep = if (prefs.onboarded) config.sleep else emptyList(),
            work = if (prefs.countWorkRemaining) emptyList() else config.work,
            overrides = config.overrides.asSequence().filter { prefs.onboarded && it.date >= from.toString() }
                .map { it.copy(work = if (prefs.countWorkRemaining) null else it.work, exercise = null) }
                .filter { it.work != null || it.sleepEnabled != null || it.bedtime != null || it.wake != null }.toList(),
            exercise = emptyList(), reminders = emptyList(), routine = emptyList()
        )
        return WatchPlan(watchConfig, current, from.toString(), through.toString(), daysOff)
    }

    private fun startNotification() {
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.watch_settings), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, WatchSyncService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_moon)
            .setContentTitle(getString(R.string.watch_connection))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(0, getString(R.string.watch_pause_sync), stop)
            .build()
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
    }

    override fun onDestroy() {
        scope.cancel()
        closeQuietly(server)
        closeQuietly(client)
        status.value = WatchConnectionState()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "watch_sync"
        private const val NOTIFICATION_ID = 4108
        internal const val ACTION_PAIR = "pasac.sleepino.watch.PAIR"
        internal const val ACTION_ENABLE = "pasac.sleepino.watch.ENABLE"
        internal const val ACTION_STOP = "pasac.sleepino.watch.STOP"
        private val status = MutableStateFlow(WatchConnectionState())
        internal val state = status.asStateFlow()

        internal fun hasPermission(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        private fun closeQuietly(socket: java.io.Closeable?) = runCatching { socket?.close() }
    }
}

private class PairingAuthority {
    private val random = SecureRandom()
    private var code: String? = null
    private var expiry = 0L
    private var attempts = 0

    @Synchronized fun issue(): String = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000)).also {
        code = it
        expiry = SystemClock.elapsedRealtime() + validMillis
        attempts = 5
    }

    @Synchronized fun hasCode(): Boolean = code != null && SystemClock.elapsedRealtime() < expiry && attempts > 0

    @Synchronized fun verify(input: String): Boolean {
        val expected = code ?: return false
        if (!hasCode()) return false
        attempts--
        if (!MessageDigest.isEqual(expected.encodeToByteArray(), input.encodeToByteArray())) return false
        code = null
        return true
    }

    companion object { const val validMillis = 180_000L }
}
