package dev.bri.polarbear.ble

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-memory diagnostic ring buffer for BLE / Polar PMD traffic. Shown in the
 * "传感器调试日志" screen to troubleshoot connection and ECG stream problems.
 * Nothing is written to disk and entries are cleared when the process dies.
 */
object BleLog {
    private const val MAX_LINES = 400

    private val buffer = ArrayDeque<String>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    fun add(tag: String, message: String) {
        val line = synchronized(buffer) {
            "${timeFormat.format(Date())} [$tag] $message".also {
                buffer.addLast(it)
                while (buffer.size > MAX_LINES) buffer.removeFirst()
                _lines.value = buffer.toList()
            }
        }
        if (line.isEmpty()) return
    }

    fun clear() {
        synchronized(buffer) {
            buffer.clear()
            _lines.value = emptyList()
        }
    }

    fun hex(bytes: ByteArray, maxBytes: Int = 48): String {
        if (bytes.isEmpty()) return "(empty)"
        val shown = if (bytes.size > maxBytes) bytes.copyOfRange(0, maxBytes) else bytes
        val text = shown.joinToString(" ") { "%02X".format(it) }
        return if (bytes.size > maxBytes) "$text …(${bytes.size}B)" else "$text (${bytes.size}B)"
    }
}
