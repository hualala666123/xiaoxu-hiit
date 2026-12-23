package dev.bri.polarbear.ble

sealed class BleUiState {
    data object Idle : BleUiState()
    data class Scanning(val devices: List<ScannedDevice> = emptyList()) : BleUiState()
    data class DevicesFound(val devices: List<ScannedDevice>) : BleUiState()
    data class Connecting(val deviceName: String) : BleUiState()
    data class Reconnecting(val deviceName: String) : BleUiState()
    /**
     * [lastReadingAt] is the monotonic clock time (elapsedRealtime) of the latest valid HR
     * notification; 0 means connected but no reading received yet. Consumers must use it to
     * reject stale values while the GATT link stays up without notifications.
     */
    data class Connected(
        val deviceName: String,
        val bpm: Int?,
        val batteryLevel: Int? = null,
        val lastReadingAt: Long = 0L,
        /** True when the Polar PMD service was found and its notifications are enabled (ECG capable). */
        val pmdReady: Boolean = false,
    ) : BleUiState()
    data class Error(val message: String) : BleUiState()
}
