package dev.bri.polarbear.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.ble.BleUiState
import dev.bri.polarbear.ble.ScannedDevice
import kotlinx.coroutines.flow.StateFlow

class BleViewModel(application: Application) : AndroidViewModel(application) {

    // Shared with WorkoutExecutionViewModel through the application so there is only one GATT
    // connection and the workout session receives HR updates even when the UI is not resumed.
    private val bleManager = (application as PolarBearApp).bleManager
    val state: StateFlow<BleUiState> = bleManager.state

    init {
        bleManager.tryAutoReconnect()
    }

    fun startScan() = bleManager.startScan()
    fun stopScan() = bleManager.stopScan()
    fun connect(device: ScannedDevice) = bleManager.connect(device)
    fun disconnect() = bleManager.disconnect()

    override fun onCleared() {
        super.onCleared()
        // The manager is app-scoped (a workout may still be running); do not close the GATT
        // connection when this Activity-scoped ViewModel goes away.
    }
}
