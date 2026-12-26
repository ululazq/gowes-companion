package com.ululazq.gowescompanion.ride

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.ululazq.gowescompanion.data.HeartDao
import com.ululazq.gowescompanion.data.RideDao
import com.ululazq.gowescompanion.data.RideHeart
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.domain.HeartRate
import com.ululazq.gowescompanion.domain.HeartTotals
import com.ululazq.gowescompanion.domain.ZoneGuard
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.withTimeoutOrNull

enum class HeartStatus { OFF, NOT_ALLOWED, BLUETOOTH_OFF, SEARCHING, CONNECTED, READING, NOT_BROADCASTING }

/** [at] memakai jam sejak HP menyala, supaya tidak terpengaruh perubahan jam. */
data class HeartView(val status: HeartStatus = HeartStatus.OFF, val bpm: Int? = null, val at: Long = 0)

/** [broadcasting] false untuk band yang namanya cocok tapi belum mengumumkan siaran detak jantungnya. */
data class FoundBand(val address: String, val name: String, val broadcasting: Boolean)

/** Membaca alat apa pun yang menyiarkan detak jantung lewat Bluetooth standar, termasuk band Huawei. */
class HeartMonitor(
    private val context: Context,
    private val rides: RideDao,
    private val hearts: HeartDao,
    private val settings: SettingsRepository,
    private val notifier: RideNotifier,
) {
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val _view = MutableStateFlow(HeartView())
    val view = _view.asStateFlow()

    val exists: Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
    val on: Boolean get() = adapter?.isEnabled == true

    fun allowed(): Boolean = PERMISSIONS.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    /** Null kalau angkanya sudah basi. */
    fun freshBpm(): Int? = _view.value.let { v -> v.bpm.takeIf { SystemClock.elapsedRealtime() - v.at < STALE_MS } }

    /** Jalan selama service hidup, dan mencoba lagi sendiri kalau band terputus. */
    suspend fun record() {
        combine(rides.observeActive(), settings.settings) { ride, s -> ride?.id to s.heartAddress }
            .distinctUntilChanged()
            .collectLatest { (rideId, address) ->
                if (rideId == null || address == null || !exists) return@collectLatest
                val counter = Counter(rideId, hearts.get(rideId)?.totals ?: HeartTotals())
                try {
                    watch(address, settings.settings.first().heartName) { counter.add(it) }
                } finally {
                    _view.value = HeartView()
                }
            }
    }

    /** Untuk layar sambungan: terus menampilkan angkanya sampai layarnya ditutup. */
    suspend fun preview(address: String, name: String?) {
        try {
            watch(address, name) { }
        } finally {
            _view.value = HeartView()
        }
    }

    private inner class Counter(private val rideId: Long, private var totals: HeartTotals) {
        private val guard = ZoneGuard()
        private var readAt: Long? = null
        private var savedSec = totals.seconds

        suspend fun add(bpm: Int?) {
            val now = SystemClock.elapsedRealtime()
            val last = readAt
            if (bpm == null || last == null || now - last > STALE_MS) {
                readAt = now.takeIf { bpm != null }
                guard.lost()
                return
            }
            val sec = ((now - last) / 1000.0).roundToInt()
            if (sec == 0) return
            readAt = now
            val s = settings.settings.first()
            totals = totals.add(bpm, sec, s.zone2Upper)
            if (totals.seconds - savedSec >= SAVE_SEC) {
                hearts.save(RideHeart(rideId, totals))
                savedSec = totals.seconds
            }
            if (guard.shouldAlert(bpm, s.zone2Upper, now) && s.heartAlert) {
                context.keepAwakeBriefly()
                notifier.showHighHeart(bpm, s.zone2Upper)
            }
        }
    }

    private suspend fun watch(address: String, name: String?, onBeat: suspend (Int?) -> Unit) {
        while (true) {
            val status = when {
                !allowed() -> HeartStatus.NOT_ALLOWED
                !on -> HeartStatus.BLUETOOTH_OFF
                else -> HeartStatus.SEARCHING
            }
            _view.value = HeartView(status)
            if (status == HeartStatus.SEARCHING) {
                try {
                    val device = withTimeoutOrNull(SEARCH_MS) {
                        scan(filters(address, name), ScanSettings.SCAN_MODE_BALANCED).firstOrNull { it.matches(address, name) }?.device
                    }
                    if (device != null) read(device, onBeat)
                } catch (_: SecurityException) {
                    // Izin dicabut di tengah jalan. Putaran berikutnya menampilkannya.
                }
                onBeat(null)
                if (_view.value.status == HeartStatus.NOT_BROADCASTING) delay(RETRY_MS)
            }
            delay(RETRY_MS)
        }
    }

    private suspend fun read(device: BluetoothDevice, onBeat: suspend (Int?) -> Unit) = coroutineScope {
        val events = beats(device).buffer(Channel.UNLIMITED).produceIn(this)
        try {
            var silentMs = 0L
            while (true) {
                val result = withTimeoutOrNull(STALE_MS) { events.receiveCatching() }
                if (result == null) {
                    silentMs += STALE_MS
                    // Band yang diam tanpa memutus sambungan dianggap hilang, lalu dicari ulang
                    if (silentMs >= SILENT_MS) break
                    if (_view.value.status == HeartStatus.READING) _view.value = HeartView(HeartStatus.CONNECTED)
                    onBeat(null)
                    continue
                }
                silentMs = 0
                when (val event = result.getOrNull() ?: break) {
                    Beat.Connected -> _view.value = HeartView(HeartStatus.CONNECTED)
                    Beat.NoService -> _view.value = HeartView(HeartStatus.NOT_BROADCASTING)
                    is Beat.Value -> {
                        val status = if (event.bpm == null) HeartStatus.CONNECTED else HeartStatus.READING
                        _view.value = HeartView(status, event.bpm, SystemClock.elapsedRealtime())
                        onBeat(event.bpm)
                    }
                }
            }
        } finally {
            events.cancel()
        }
    }

    private sealed interface Beat {
        data object Connected : Beat
        data object NoService : Beat
        data class Value(val bpm: Int?) : Beat
    }

    @SuppressLint("MissingPermission")
    private fun beats(device: BluetoothDevice): Flow<Beat> = callbackFlow {
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) gatt.discoverServices()
                else if (newState == BluetoothProfile.STATE_DISCONNECTED) close()
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                val measurement = gatt.getService(SERVICE)?.getCharacteristic(MEASUREMENT)
                if (measurement == null) {
                    trySend(Beat.NoService)
                    close()
                    return
                }
                trySend(Beat.Connected)
                gatt.setCharacteristicNotification(measurement, true)
                measurement.getDescriptor(CONFIG)?.let { gatt.enable(it) }
            }

            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                trySend(Beat.Value(HeartRate.parse(value)))
            }

            @Deprecated("Hanya dipanggil di Android 12 ke bawah")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                @Suppress("DEPRECATION")
                trySend(Beat.Value(characteristic.value?.let(HeartRate::parse)))
            }
        }
        val gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        awaitClose {
            gatt?.disconnect()
            gatt?.close()
        }
    }

    @SuppressLint("MissingPermission")
    private fun BluetoothGatt.enable(config: BluetoothGattDescriptor) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            writeDescriptor(config, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        } else {
            @Suppress("DEPRECATION")
            config.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            writeDescriptor(config)
        }
    }

    /**
     * Sebagian band baru mengumumkan siaran detak jantungnya setelah tersambung, jadi band yang dikenali dari namanya ikut
     * ditampilkan.
     */
    fun find(): Flow<List<FoundBand>> = scan(filters = null, ScanSettings.SCAN_MODE_LOW_LATENCY)
        .runningFold(emptyMap<String, FoundBand>()) { found, result ->
            val band = result.toBand() ?: return@runningFold found
            val before = found[band.address]
            found + (band.address to band.copy(broadcasting = band.broadcasting || before?.broadcasting == true))
        }
        .map { found -> found.values.sortedWith(compareBy({ !it.broadcasting }, { it.name })) }
        .distinctUntilChanged()

    @SuppressLint("MissingPermission")
    private fun ScanResult.toBand(): FoundBand? {
        val name = scanRecord?.deviceName ?: device.name
        val broadcasting = scanRecord?.serviceUuids?.contains(ParcelUuid(SERVICE)) == true
        if (!broadcasting && (name == null || BAND_NAMES.none { it in name.lowercase() })) return null
        return FoundBand(device.address, name ?: "Tanpa nama", broadcasting)
    }

    /** Alamat Bluetooth band bisa berganti sendiri, jadi namanya ikut dicocokkan. */
    private fun ScanResult.matches(address: String, name: String?): Boolean =
        device.address == address || (name != null && toBand()?.name == name)

    /** Android menghentikan pencarian tanpa filter begitu layar mati. */
    private fun filters(address: String, name: String?) = listOfNotNull(
        ScanFilter.Builder().setDeviceAddress(address).build(),
        ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build(),
        name?.let { ScanFilter.Builder().setDeviceName(it).build() },
    )

    @SuppressLint("MissingPermission")
    private fun scan(filters: List<ScanFilter>?, mode: Int): Flow<ScanResult> = callbackFlow {
        val scanner = adapter?.bluetoothLeScanner
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) { trySend(result) }
            override fun onScanFailed(errorCode: Int) { close() }
        }
        try {
            if (scanner == null) close() else scanner.startScan(filters, ScanSettings.Builder().setScanMode(mode).build(), callback)
        } catch (_: IllegalStateException) {
            close()
        }
        awaitClose {
            try {
                scanner?.stopScan(callback)
            } catch (_: IllegalStateException) {
                // Bluetooth keburu dimatikan, jadi pencariannya sudah berhenti sendiri
            }
        }
    }

    companion object {
        private val SERVICE = uuid("180d")
        private val MEASUREMENT = uuid("2a37")
        private val CONFIG = uuid("2902")
        private val BAND_NAMES = listOf("band", "watch", "huawei")
        private const val STALE_MS = 10_000L
        private const val SILENT_MS = 40_000L
        private const val SEARCH_MS = 30_000L

        /** Android menolak pencarian yang dimulai lebih dari 5 kali dalam 30 detik. */
        private const val RETRY_MS = 10_000L
        private const val SAVE_SEC = 15

        val PERMISSIONS: List<String> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            else listOf(Manifest.permission.ACCESS_FINE_LOCATION)

        private fun uuid(short: String): UUID = UUID.fromString("0000$short-0000-1000-8000-00805f9b34fb")
    }
}
