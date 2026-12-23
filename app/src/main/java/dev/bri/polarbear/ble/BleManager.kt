package dev.bri.polarbear.ble

import dev.bri.polarbear.util.Loc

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
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.util.UUID

private val HR_SERVICE_UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
private val HR_CHAR_UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
private val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
private val BATTERY_SERVICE_UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
private val BATTERY_CHAR_UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

// Polar Measurement Data (PMD) service used by H10 ECG streaming.
private val PMD_SERVICE_UUID = UUID.fromString("FB005C80-02E7-F387-1CAD-8ACD2D8DF0C8")
private val PMD_CP_UUID = UUID.fromString("FB005C81-02E7-F387-1CAD-8ACD2D8DF0C8")
private val PMD_DATA_UUID = UUID.fromString("FB005C82-02E7-F387-1CAD-8ACD2D8DF0C8")

class BleManager(private val context: Context) {

    /** Callbacks for the experimental ECG stream; implemented by the app-scoped recorder. */
    interface EcgCallback {
        fun onEcgStarted()
        fun onEcgSamples(samples: IntArray)
        fun onEcgStartFailed(message: String)
        fun onEcgStreamStopped(reason: String)
    }

    private val bluetoothAdapter =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val prefs by lazy { context.getSharedPreferences("ble_prefs", Context.MODE_PRIVATE) }

    private val _state = MutableStateFlow<BleUiState>(BleUiState.Idle)
    val state: StateFlow<BleUiState> = _state.asStateFlow()

    private var gatt: BluetoothGatt? = null
    private val scannedDevices = mutableListOf<ScannedDevice>()
    private var connectedDeviceName = ""
    private var intentionalDisconnect = false
    private var batteryLevel: Int? = null

    // ---- PMD / ECG state (all touched on BLE binder callbacks or main thread) ----
    private val mainHandler = Handler(Looper.getMainLooper())
    private var ecgCallback: EcgCallback? = null
    private var pmdCpChar: BluetoothGattCharacteristic? = null
    private var pmdDataChar: BluetoothGattCharacteristic? = null
    private var pmdAvailable = false
    private var pmdReady = false
    private var pmdStreaming = false
    private var pmdStartPending = false
    private var ecgWanted = false
    private val pmdWriteQueue = ArrayDeque<ByteArray>()
    private var pmdWriting = false
    private val settingsBuffer = ByteArrayOutputStream()
    private var pmdTimeout: Runnable? = null
    private var writeTimeout: Runnable? = null
    private var servicesDiscoveryStarted = false
    private var discoverFallback: Runnable? = null
    private var ecgFrameCount = 0
    private var writeRetries = 0

    fun setEcgCallback(callback: EcgCallback?) {
        ecgCallback = callback
    }

    /** Starts (or restarts) the H10 ECG stream. Callback reports success/failure. */
    fun startEcg() {
        ecgWanted = true
        if (_state.value !is BleUiState.Connected || !pmdReady) {
            ecgWanted = false
            BleLog.add("PMD", "startEcg rejected: state=${_state.value::class.simpleName} pmdReady=$pmdReady")
            ecgCallback?.onEcgStartFailed(Loc.tr("心率带未连接或不支持心电数据流"))
            return
        }
        if (pmdStreaming || pmdStartPending) {
            BleLog.add("PMD", "startEcg ignored: streaming=$pmdStreaming pending=$pmdStartPending")
            return
        }
        beginEcgStart()
    }

    /** True while the device is actively streaming ECG frames to this app. */
    fun isEcgStreaming(): Boolean = pmdStreaming

    fun stopEcg() {
        ecgWanted = false
        cancelPmdTimeout()
        cancelWriteTimeout()
        pmdStartPending = false
        writeRetries = 0
        settingsBuffer.reset()
        val wasStreaming = pmdStreaming
        pmdStreaming = false
        BleLog.add("PMD", "stopEcg: wasStreaming=$wasStreaming pmdReady=$pmdReady")
        if ((wasStreaming || pmdReady) && gatt != null) {
            pmdWriteQueue.clear()
            enqueueCp(PolarPmd.stopCommand())
        }
    }

    private fun beginEcgStart() {
        if (pmdStartPending || pmdStreaming) return
        pmdStartPending = true
        writeRetries = 0
        settingsBuffer.reset()
        pmdWriteQueue.clear()
        BleLog.add("PMD", "beginEcgStart: query settings")
        enqueueCp(PolarPmd.getSettingsCommand())
        schedulePmdTimeout(SETTINGS_TIMEOUT_MS) {
            // No settings response: try the well-known H10 ECG defaults.
            if (pmdStartPending && !pmdStreaming) {
                BleLog.add("PMD", "settings query timeout, using default ECG settings")
                sendStartWith(PolarPmd.DEFAULT_ECG_SETTINGS)
            }
        }
    }

    private fun sendStartWith(settings: PolarPmd.EcgSettings) {
        cancelPmdTimeout()
        BleLog.add(
            "PMD",
            "sendStartWith: rate=${settings.sampleRate} res=${settings.resolution} range=${settings.range} ch=${settings.channels}",
        )
        enqueueCp(PolarPmd.startEcgCommand(settings))
        schedulePmdTimeout(START_TIMEOUT_MS) {
            if (pmdStartPending && !pmdStreaming) {
                pmdStartPending = false
                ecgWanted = false
                BleLog.add("PMD", "start command timeout")
                ecgCallback?.onEcgStartFailed(Loc.tr("心电数据流启动超时，请重试"))
            }
        }
    }

    private fun scheduleWriteTimeout() {
        cancelWriteTimeout()
        val runnable = Runnable {
            writeTimeout = null
            synchronized(this@BleManager) {
                if (pmdWriting) {
                    pmdWriting = false
                    pmdWriteQueue.clear()
                    BleLog.add("PMD", "CP write callback timeout (stuck write cleared)")
                    if (pmdStartPending && !pmdStreaming) {
                        pmdStartPending = false
                        ecgWanted = false
                        cancelPmdTimeout()
                        ecgCallback?.onEcgStartFailed(Loc.tr("心电控制命令无响应，请重试"))
                    }
                }
            }
        }
        writeTimeout = runnable
        mainHandler.postDelayed(runnable, WRITE_TIMEOUT_MS)
    }

    private fun cancelWriteTimeout() {
        writeTimeout?.let { mainHandler.removeCallbacks(it) }
        writeTimeout = null
    }

    private fun schedulePmdTimeout(delayMs: Long, action: () -> Unit) {
        cancelPmdTimeout()
        val runnable = Runnable {
            pmdTimeout = null
            action()
        }
        pmdTimeout = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelPmdTimeout() {
        pmdTimeout?.let { mainHandler.removeCallbacks(it) }
        pmdTimeout = null
    }

    private fun enqueueCp(bytes: ByteArray) {
        pmdWriteQueue.addLast(bytes)
        pumpCpQueue()
    }

    @Synchronized
    private fun pumpCpQueue() {
        if (pmdWriting) return
        val next = pmdWriteQueue.removeFirstOrNull() ?: return
        val g = gatt
        val cp = pmdCpChar
        if (g == null || cp == null || !pmdReady) {
            BleLog.add("PMD", "pumpCpQueue dropped: gatt=${g != null} cp=${cp != null} pmdReady=$pmdReady")
            pmdWriteQueue.clear()
            return
        }
        pmdWriting = true
        val ok = writeCharacteristicCompat(g, cp, next)
        if (!ok) {
            pmdWriting = false
            if (writeRetries < MAX_WRITE_RETRIES) {
                writeRetries++
                pmdWriteQueue.addFirst(next)
                BleLog.add("PMD", "CP write busy, retry #$writeRetries: ${BleLog.hex(next)}")
                mainHandler.postDelayed({ pumpCpQueue() }, WRITE_RETRY_DELAY_MS)
            } else {
                pmdWriteQueue.clear()
                writeRetries = 0
                BleLog.add("PMD", "CP write rejected by stack: ${BleLog.hex(next)}")
                if (pmdStartPending && !pmdStreaming) {
                    pmdStartPending = false
                    ecgWanted = false
                    cancelPmdTimeout()
                    ecgCallback?.onEcgStartFailed(Loc.tr("写入心电控制命令失败，请重试"))
                }
            }
        } else {
            writeRetries = 0
            BleLog.add("PMD", "CP >> ${BleLog.hex(next)}")
            scheduleWriteTimeout()
        }
    }

    private fun writeCharacteristicCompat(
        g: BluetoothGatt,
        c: BluetoothGattCharacteristic,
        value: ByteArray,
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(c, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == 0
        } else {
            @Suppress("DEPRECATION")
            c.value = value
            @Suppress("DEPRECATION")
            g.writeCharacteristic(c)
        }
    }

    private fun resetPmdState(stopReason: String?) {
        val wasStreaming = pmdStreaming
        BleLog.add("BLE", "resetPmdState: wasStreaming=$wasStreaming reason=${stopReason ?: "-"}")
        pmdReady = false
        pmdAvailable = false
        pmdStreaming = false
        pmdStartPending = false
        pmdCpChar = null
        pmdDataChar = null
        pmdWriteQueue.clear()
        pmdWriting = false
        writeRetries = 0
        ecgFrameCount = 0
        settingsBuffer.reset()
        cancelPmdTimeout()
        cancelWriteTimeout()
        if (wasStreaming) {
            ecgWanted = false
            ecgCallback?.onEcgStreamStopped(stopReason ?: Loc.tr("心电数据流已停止"))
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: result.device.address
            val idx = scannedDevices.indexOfFirst { it.address == result.device.address }
            val scanned = ScannedDevice(
                name = name,
                address = result.device.address,
                rssi = result.rssi,
                bluetoothDevice = result.device,
            )
            if (idx < 0) scannedDevices.add(scanned) else scannedDevices[idx] = scanned
            _state.value = BleUiState.Scanning(scannedDevices.toList())
        }

        override fun onScanFailed(errorCode: Int) {
            _state.value = BleUiState.Error(Loc.tr("扫描失败（错误码 {0}）— 请确认蓝牙已开启", errorCode))
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            BleLog.add("BLE", "onConnectionStateChange status=$status newState=$newState")
            if (status != BluetoothGatt.GATT_SUCCESS) {
                val msg = if (status == 133)
                    Loc.tr("连接失败（状态码 133）— 心率带可能已有 2 个活动连接")
                else
                    Loc.tr("连接错误（状态码 {0}）", status)
                resetPmdState(Loc.tr("心率带连接已断开"))
                _state.value = BleUiState.Error(msg)
                gatt.close()
                this@BleManager.gatt = null
                return
            }
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> requestMtuThenDiscover(gatt)
                BluetoothProfile.STATE_DISCONNECTED -> {
                    resetPmdState(Loc.tr("心率带连接已断开"))
                    cancelDiscoverFallback()
                    if (intentionalDisconnect) {
                        intentionalDisconnect = false
                        batteryLevel = null
                        _state.value = BleUiState.Idle
                        gatt.close()
                        this@BleManager.gatt = null
                    } else {
                        _state.value = BleUiState.Reconnecting(connectedDeviceName)
                        gatt.connect()
                    }
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            BleLog.add("BLE", "onMtuChanged mtu=$mtu status=$status")
            discoverServicesOnce(gatt)
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            BleLog.add("BLE", "onServicesDiscovered status=$status")
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _state.value = BleUiState.Error(Loc.tr("服务发现失败（状态码 {0}）", status))
                return
            }
            val hrChar = gatt.getService(HR_SERVICE_UUID)?.getCharacteristic(HR_CHAR_UUID)
            if (hrChar == null) {
                _state.value = BleUiState.Error(Loc.tr("此设备未提供标准心率服务 (0x180D)"))
                return
            }
            val pmdService = gatt.getService(PMD_SERVICE_UUID)
            val cp = pmdService?.getCharacteristic(PMD_CP_UUID)
            val data = pmdService?.getCharacteristic(PMD_DATA_UUID)
            pmdCpChar = cp
            pmdDataChar = data
            pmdAvailable = cp != null && data != null
            BleLog.add(
                "BLE",
                "chars: hr props=${props(hrChar)} pmdCp=${cp?.let { props(it) } ?: "none"} pmdData=${data?.let { props(it) } ?: "none"}",
            )
            if (!enableNotifications(gatt, hrChar)) {
                // Descriptor chain never ran, so PMD notifications were never enabled.
                pmdAvailable = false
                finishConnect(gatt)
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            val charUuid = descriptor.characteristic?.uuid
            BleLog.add("BLE", "onDescriptorWrite char=$charUuid status=$status")
            if (charUuid == null) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                // Keep the HR connection usable even if an optional PMD descriptor failed.
                if (charUuid == HR_CHAR_UUID || charUuid == PMD_CP_UUID) pmdAvailable = false
                finishConnect(gatt)
                return
            }
            when (charUuid) {
                HR_CHAR_UUID -> {
                    val cp = pmdCpChar
                    if (pmdAvailable && cp != null) {
                        if (!enableNotifications(gatt, cp)) {
                            pmdAvailable = false
                            finishConnect(gatt)
                        }
                    } else {
                        pmdAvailable = false
                        finishConnect(gatt)
                    }
                }
                PMD_CP_UUID -> {
                    val data = pmdDataChar
                    if (data != null) {
                        if (!enableNotifications(gatt, data)) {
                            pmdAvailable = false
                            finishConnect(gatt)
                        }
                    } else {
                        pmdAvailable = false
                        finishConnect(gatt)
                    }
                }
                PMD_DATA_UUID -> finishConnect(gatt)
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (characteristic.uuid == PMD_CP_UUID) {
                synchronized(this@BleManager) {
                    cancelWriteTimeout()
                    pmdWriting = false
                    BleLog.add("PMD", "CP write done status=$status")
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        pmdWriteQueue.clear()
                        if (pmdStartPending && !pmdStreaming) {
                            pmdStartPending = false
                            ecgWanted = false
                            cancelPmdTimeout()
                            ecgCallback?.onEcgStartFailed(Loc.tr("写入心电控制命令失败，请重试"))
                        }
                    } else {
                        pumpCpQueue()
                    }
                }
            }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                && characteristic.uuid == BATTERY_CHAR_UUID
                && status == BluetoothGatt.GATT_SUCCESS
            ) {
                handleBatteryRead(characteristic.value)
            }
        }

        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            if (characteristic.uuid == BATTERY_CHAR_UUID && status == BluetoothGatt.GATT_SUCCESS) {
                handleBatteryRead(value)
            }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                when (characteristic.uuid) {
                    HR_CHAR_UUID -> handleHrNotification(characteristic.value)
                    PMD_CP_UUID -> handlePmdCpNotification(characteristic.value)
                    PMD_DATA_UUID -> handlePmdDataNotification(characteristic.value)
                }
            }
        }

        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            when (characteristic.uuid) {
                HR_CHAR_UUID -> handleHrNotification(value)
                PMD_CP_UUID -> handlePmdCpNotification(value)
                PMD_DATA_UUID -> handlePmdDataNotification(value)
            }
        }
    }

    private fun props(c: BluetoothGattCharacteristic): String {
        val p = c.properties
        val list = ArrayList<String>()
        if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) list.add("N")
        if (p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) list.add("I")
        if (p and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) list.add("W")
        if (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) list.add("WNR")
        if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) list.add("R")
        return list.joinToString("/").ifEmpty { "none" }
    }

    private fun requestMtuThenDiscover(gatt: BluetoothGatt) {
        servicesDiscoveryStarted = false
        cancelDiscoverFallback()
        val requested = runCatching { gatt.requestMtu(PREFERRED_MTU) }.getOrDefault(false)
        BleLog.add("BLE", "requestMtu($PREFERRED_MTU) -> $requested")
        if (!requested) {
            discoverServicesOnce(gatt)
            return
        }
        val runnable = Runnable { discoverServicesOnce(gatt) }
        discoverFallback = runnable
        mainHandler.postDelayed(runnable, MTU_TIMEOUT_MS)
    }

    private fun discoverServicesOnce(gatt: BluetoothGatt) {
        if (servicesDiscoveryStarted) return
        servicesDiscoveryStarted = true
        cancelDiscoverFallback()
        val started = runCatching { gatt.discoverServices() }.getOrDefault(false)
        BleLog.add("BLE", "discoverServices -> $started")
    }

    private fun cancelDiscoverFallback() {
        discoverFallback?.let { mainHandler.removeCallbacks(it) }
        discoverFallback = null
    }

    private fun enableNotifications(gatt: BluetoothGatt, char: BluetoothGattCharacteristic): Boolean {
        // The PMD Control Point on the H10 is an indicate-only characteristic; writing the
        // notification CCCD value silently enables nothing and control responses never arrive.
        val value = PolarPmd.chooseCccdValue(
            preferIndicate = char.uuid == PMD_CP_UUID,
            properties = char.properties,
        ) ?: run {
            BleLog.add("BLE", "enable ${char.uuid}: no notify/indicate property (${props(char)})")
            return false
        }
        if (!gatt.setCharacteristicNotification(char, true)) {
            BleLog.add("BLE", "enable ${char.uuid}: setCharacteristicNotification failed")
            return false
        }
        val cccd = char.getDescriptor(CCCD_UUID)
        if (cccd == null) {
            BleLog.add("BLE", "enable ${char.uuid}: CCCD missing")
            return false
        }
        BleLog.add("BLE", "enable ${char.uuid} props=${props(char)} cccd=${BleLog.hex(value)}")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(cccd, value) == 0
        } else {
            @Suppress("DEPRECATION")
            cccd.value = value
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(cccd)
        }
    }

    private fun finishConnect(gatt: BluetoothGatt) {
        pmdReady = pmdAvailable
        BleLog.add("BLE", "finishConnect pmdReady=$pmdReady ecgWanted=$ecgWanted")
        // Connected but no HR packet yet: lastReadingAt stays 0 so the workout waits
        // for a fresh reading instead of treating the link as valid heart-rate data.
        _state.value = BleUiState.Connected(
            deviceName = connectedDeviceName,
            bpm = null,
            batteryLevel = batteryLevel,
            lastReadingAt = 0L,
            pmdReady = pmdReady,
        )
        // Read battery level if Battery Service is present
        gatt.getService(BATTERY_SERVICE_UUID)?.getCharacteristic(BATTERY_CHAR_UUID)
            ?.let { gatt.readCharacteristic(it) }
        if (ecgWanted && pmdReady) beginEcgStart()
    }

    private fun handleHrNotification(value: ByteArray) {
        val bpm = HrParser.parse(value) ?: return
        val current = _state.value as? BleUiState.Connected
        _state.value = BleUiState.Connected(
            deviceName = connectedDeviceName,
            bpm = bpm,
            batteryLevel = batteryLevel,
            // Every valid packet gets a new timestamp, even when the bpm value is unchanged.
            lastReadingAt = SystemClock.elapsedRealtime(),
            pmdReady = current?.pmdReady ?: pmdReady,
        )
    }

    private fun handlePmdCpNotification(value: ByteArray) {
        BleLog.add("PMD", "CP << ${BleLog.hex(value)}")
        if (PolarPmd.isDeviceStopNotification(value)) {
            val wasStreaming = pmdStreaming
            pmdStreaming = false
            pmdStartPending = false
            cancelPmdTimeout()
            if (wasStreaming) {
                ecgWanted = false
                ecgCallback?.onEcgStreamStopped(Loc.tr("设备已停止心电数据流"))
            }
            return
        }
        val resp = PolarPmd.parseControlResponse(value) ?: return
        when (resp.opCode) {
            PolarPmd.CMD_GET_SETTINGS -> {
                if (resp.status == 0) {
                    settingsBuffer.write(resp.parameters)
                    if (resp.more) return
                    val combined = settingsBuffer.toByteArray()
                    settingsBuffer.reset()
                    var parsed = PolarPmd.parseSettings(combined)
                    var chosen = PolarPmd.chooseEcgSettings(parsed)
                    if (chosen == null && value.size > 4) {
                        // Some H10 firmware sends the settings payload without the "more" byte.
                        val alt = PolarPmd.parseSettings(value.copyOfRange(4, value.size))
                        val altChosen = PolarPmd.chooseEcgSettings(alt)
                        if (altChosen != null) {
                            parsed = alt
                            chosen = altChosen
                        }
                    }
                    BleLog.add("PMD", "settings parsed=$parsed chosen=$chosen")
                    sendStartWith(chosen ?: PolarPmd.DEFAULT_ECG_SETTINGS)
                } else {
                    settingsBuffer.reset()
                    BleLog.add("PMD", "settings query failed status=${resp.status}")
                    sendStartWith(PolarPmd.DEFAULT_ECG_SETTINGS)
                }
            }
            PolarPmd.CMD_START -> {
                if (resp.status == 0) {
                    cancelPmdTimeout()
                    pmdStartPending = false
                    pmdStreaming = true
                    ecgFrameCount = 0
                    ecgCallback?.onEcgStarted()
                } else {
                    cancelPmdTimeout()
                    pmdStartPending = false
                    ecgWanted = false
                    ecgCallback?.onEcgStartFailed(
                        Loc.tr("心电启动失败：{0}", PolarPmd.statusMessage(resp.status)),
                    )
                }
            }
        }
    }

    private fun handlePmdDataNotification(value: ByteArray) {
        if (!pmdStreaming && !pmdStartPending) return
        val samples = PolarPmd.parseEcgFrame(value) ?: return
        if (samples.isNotEmpty()) {
            ecgFrameCount++
            if (ecgFrameCount <= 3 || ecgFrameCount % 50 == 0) {
                BleLog.add("PMD", "DATA #$ecgFrameCount len=${value.size} samples=${samples.size}")
            }
            ecgCallback?.onEcgSamples(samples)
        }
    }

    private fun handleBatteryRead(value: ByteArray) {
        batteryLevel = value.getOrNull(0)?.toInt()?.and(0xFF)
        val current = _state.value as? BleUiState.Connected ?: return
        _state.value = current.copy(batteryLevel = batteryLevel)
    }

    fun tryAutoReconnect() {
        val current = _state.value
        if (current is BleUiState.Connected || current is BleUiState.Connecting ||
            current is BleUiState.Reconnecting || gatt != null
        ) {
            BleLog.add("BLE", "tryAutoReconnect skipped: already ${current::class.simpleName}")
            return
        }
        val address = prefs.getString("last_address", null) ?: return
        val name = prefs.getString("last_name", address) ?: address
        if (bluetoothAdapter?.isEnabled != true) return
        try {
            val device = bluetoothAdapter.getRemoteDevice(address) ?: return
            BleLog.add("BLE", "tryAutoReconnect -> $address")
            connectedDeviceName = name
            batteryLevel = null
            _state.value = BleUiState.Reconnecting(name)
            gatt = device.connectGatt(context, true, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (_: Exception) {
            _state.value = BleUiState.Idle
        }
    }

    fun startScan() {
        if (bluetoothAdapter?.isEnabled != true) {
            _state.value = BleUiState.Error(Loc.tr("蓝牙未开启 — 请开启蓝牙后重试"))
            return
        }
        scannedDevices.clear()
        _state.value = BleUiState.Scanning()

        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(HR_SERVICE_UUID))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        bluetoothAdapter.bluetoothLeScanner?.startScan(listOf(filter), settings, scanCallback)
    }

    fun stopScan() {
        bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
        val current = _state.value
        if (current is BleUiState.Scanning) {
            _state.value = BleUiState.DevicesFound(scannedDevices.toList())
        }
    }

    fun connect(device: ScannedDevice) {
        stopScan()
        BleLog.add("BLE", "connect -> ${device.name} ${device.address}")
        connectedDeviceName = device.name
        batteryLevel = null
        _state.value = BleUiState.Connecting(device.name)
        prefs.edit()
            .putString("last_address", device.address)
            .putString("last_name", device.name)
            .apply()
        gatt = device.bluetoothDevice.connectGatt(
            context,
            false,
            gattCallback,
            BluetoothDevice.TRANSPORT_LE,
        )
    }

    fun disconnect() {
        BleLog.add("BLE", "disconnect")
        intentionalDisconnect = true
        ecgWanted = false
        cancelDiscoverFallback()
        resetPmdState(Loc.tr("心率带已断开"))
        gatt?.disconnect()
    }

    fun close() {
        bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
        cancelDiscoverFallback()
        resetPmdState(null)
        gatt?.close()
        gatt = null
    }

    private companion object {
        const val SETTINGS_TIMEOUT_MS = 3_000L
        const val START_TIMEOUT_MS = 4_000L
        // The H10 can take well over a second to acknowledge the start write.
        const val WRITE_TIMEOUT_MS = 4_000L
        const val WRITE_RETRY_DELAY_MS = 150L
        const val MAX_WRITE_RETRIES = 10
        const val PREFERRED_MTU = 232
        const val MTU_TIMEOUT_MS = 1_500L
    }
}
