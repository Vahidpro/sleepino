package pasac.sleepino.wear

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.wear.tiles.TileService
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import pasac.sleepino.core.WatchCommand
import pasac.sleepino.core.WatchPlan
import pasac.sleepino.core.WatchProtocol
import pasac.sleepino.core.WatchReply
import pasac.sleepino.core.WatchReplyStatus
import pasac.sleepino.core.WatchRequest

private val Context.watchStore by preferencesDataStore("watch_plan")

internal data class PairedDevice(val address: String, val name: String?)
internal enum class WatchSyncResult { SYNCED, SKIPPED, PAIRING_REJECTED, UNPAIRED, ACTION_REJECTED, INCOMPATIBLE, OFFLINE }

internal class WatchRepository private constructor(private val context: Context) {
    private val mutex = Mutex()
    private var lastAttempt: Long? = null
    private val planKey = stringPreferencesKey("phone_plan")
    private val addressKey = stringPreferencesKey("phone_address")
    private val credentialKey = stringPreferencesKey("phone_credential")
    private val settings = context.watchStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }
    val plan = settings.map { preferences ->
        preferences[planKey]?.let { runCatching { WatchProtocol.json.decodeFromString<WatchPlan>(it) }.getOrNull() }
    }.distinctUntilChanged()

    val hasBluetoothPermission: Boolean get() = Build.VERSION.SDK_INT < 31 ||
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun pairedDevices(): List<PairedDevice> {
        if (!hasBluetoothPermission) return emptyList()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        return try {
            adapter.bondedDevices.orEmpty().sortedWith(
                compareByDescending<android.bluetooth.BluetoothDevice> { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PHONE }
                    .thenBy { it.name.orEmpty() }
            ).map { PairedDevice(it.address, it.name) }
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    suspend fun link(address: String, code: String): WatchSyncResult = mutex.withLock {
        val credential = UUID.randomUUID().toString()
        val reply = exchange(address, WatchRequest(credential, pairingCode = code)) ?: return@withLock WatchSyncResult.OFFLINE
        persist(reply, address, credential)
    }

    suspend fun refresh(force: Boolean = false, command: WatchCommand? = null): WatchSyncResult = mutex.withLock {
        val now = SystemClock.elapsedRealtime()
        val previous = lastAttempt
        if (!force && command == null && previous != null && now - previous < minRefreshMillis) return@withLock WatchSyncResult.SKIPPED
        val stored = settings.first()
        val address = stored[addressKey] ?: return@withLock WatchSyncResult.UNPAIRED
        val credential = stored[credentialKey] ?: return@withLock WatchSyncResult.UNPAIRED
        lastAttempt = now
        val reply = exchange(address, WatchRequest(credential, command = command)) ?: return@withLock WatchSyncResult.OFFLINE
        persist(reply, address, credential)
    }

    private suspend fun persist(reply: WatchReply, address: String, credential: String): WatchSyncResult {
        val synced = reply.plan
        if (synced != null) {
            val serialized = WatchProtocol.json.encodeToString(WatchPlan.serializer(), synced)
            var changed = false
            context.watchStore.edit {
                changed = it[planKey] != serialized
                it[planKey] = serialized
                it[addressKey] = address
                it[credentialKey] = credential
            }
            if (changed) {
                runCatching { TileService.getUpdater(context).requestUpdate(SleepinoTileService::class.java) }
                runCatching { SleepinoWearWidget().triggerUpdateAll(context) }
            }
        }
        return when (reply.status) {
            WatchReplyStatus.OK -> if (synced != null) WatchSyncResult.SYNCED else WatchSyncResult.INCOMPATIBLE
            WatchReplyStatus.PAIRING_REJECTED -> WatchSyncResult.PAIRING_REJECTED
            WatchReplyStatus.UNPAIRED -> WatchSyncResult.UNPAIRED
            WatchReplyStatus.ACTION_REJECTED -> WatchSyncResult.ACTION_REJECTED
            WatchReplyStatus.INCOMPATIBLE -> WatchSyncResult.INCOMPATIBLE
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun exchange(address: String, request: WatchRequest): WatchReply? {
        if (!hasBluetoothPermission) return null
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return null
        return withTimeoutOrNull(6_000) {
            suspendCancellableCoroutine { continuation ->
                val active = AtomicReference<BluetoothSocket?>()
                continuation.invokeOnCancellation { runCatching { active.get()?.close() } }
                Dispatchers.IO.dispatch(continuation.context) {
                    val reply = runCatching {
                        adapter.getRemoteDevice(address).createRfcommSocketToServiceRecord(WatchProtocol.serviceId).use { socket ->
                            active.set(socket)
                            if (!continuation.isActive) return@use null
                            socket.connect()
                            WatchProtocol.write(socket.outputStream, WatchProtocol.json.encodeToString(WatchRequest.serializer(), request), WatchProtocol.maxRequestBytes)
                            WatchProtocol.json.decodeFromString<WatchReply>(WatchProtocol.read(socket.inputStream, WatchProtocol.maxReplyBytes))
                        }
                    }.getOrNull()
                    continuation.resume(reply)
                }
            }
        }
    }

    companion object {
        private const val minRefreshMillis = 30_000L
        @Volatile private var instance: WatchRepository? = null
        fun get(context: Context): WatchRepository = instance ?: synchronized(this) {
            instance ?: WatchRepository(context.applicationContext).also { instance = it }
        }
    }
}
