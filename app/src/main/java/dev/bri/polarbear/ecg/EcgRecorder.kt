package dev.bri.polarbear.ecg

import android.content.Context
import android.os.SystemClock
import dev.bri.polarbear.EcgNotifier
import dev.bri.polarbear.ble.BleManager
import dev.bri.polarbear.ble.BleUiState
import dev.bri.polarbear.data.db.EcgRecordDao
import dev.bri.polarbear.data.model.EcgRecord
import dev.bri.polarbear.service.EcgForegroundService
import dev.bri.polarbear.util.Loc
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class EcgPhase { IDLE, PREVIEW, RECORDING, PAUSED, SAVING }

data class EcgUiState(
    val phase: EcgPhase = EcgPhase.IDLE,
    val streamReady: Boolean = false,
    val streamError: String? = null,
    val elapsedMs: Long = 0L,
    val sampleCount: Int = 0,
    val currentBpm: Int? = null,
    val lastRrMs: Int? = null,
    /** "GOOD" | "FAIR" | "POOR" | "UNKNOWN" from the live analysis window. */
    val signalQuality: String = "UNKNOWN",
    /** Last ~3 seconds of samples for the live waveform. */
    val liveSamples: List<Int> = emptyList(),
    /** Smoothed vertical scale (µV) for the live waveform so it does not jump between frames. */
    val liveScaleMicrovolts: Int = 0,
    val savedRecordId: Long? = null,
    val savedMessage: String? = null,
    val saveError: String? = null,
)

/**
 * App-scoped ECG controller. Owns the live preview stream, recording buffers, raw file writing,
 * local analysis and saving. Kept outside the screen ViewModel so recording survives navigation
 * and the foreground service keeps it alive while the app is in the background.
 */
class EcgRecorder(
    private val context: Context,
    private val bleManager: BleManager,
    private val dao: EcgRecordDao,
) : BleManager.EcgCallback {

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(EcgUiState())
    val state: StateFlow<EcgUiState> = _state.asStateFlow()

    private val liveBuffer = ArrayDeque<Int>()
    private val recorded = ArrayList<Int>(8192)
    private var fileStream: java.io.BufferedOutputStream? = null
    private var recordingFile: java.io.File? = null
    private var recordStartedAt = 0L
    private var phase = EcgPhase.IDLE
    private var acceptSamples = false
    private var tickerJob: Job? = null
    private var lastAnalysis: EcgAnalysis.Metrics? = null
    private var lastGoodBpm: Int? = null
    private var lastGoodRr: Int? = null
    private var lastGoodQuality: String = "UNKNOWN"
    private var lastGoodAtMs = 0L
    private var liveScaleMax = 0

    /** Called when the ECG screen becomes visible: starts the live preview stream if possible. */
    fun onScreenEnter() {
        synchronized(lock) {
            if (phase == EcgPhase.RECORDING || phase == EcgPhase.PAUSED || phase == EcgPhase.SAVING) return
            phase = EcgPhase.PREVIEW
            stopTickerLocked()
            liveBuffer.clear()
            resetLiveMetricsLocked()
            _state.value = EcgUiState(phase = EcgPhase.PREVIEW)
        }
        startOrReport()
    }

    /** Called when the ECG screen leaves composition (not during recording). */
    fun onScreenLeave() {
        synchronized(lock) {
            if (phase == EcgPhase.RECORDING || phase == EcgPhase.PAUSED || phase == EcgPhase.SAVING) return
            phase = EcgPhase.IDLE
            stopTickerLocked()
            liveBuffer.clear()
            _state.value = EcgUiState(phase = EcgPhase.IDLE)
        }
        bleManager.stopEcg()
    }

    fun retryStream() {
        synchronized(lock) {
            if (phase == EcgPhase.RECORDING || phase == EcgPhase.PAUSED || phase == EcgPhase.SAVING) return
            phase = EcgPhase.PREVIEW
            resetLiveMetricsLocked()
            _state.value = _state.value.copy(
                phase = EcgPhase.PREVIEW,
                streamReady = false,
                streamError = null,
                liveSamples = emptyList(),
                liveScaleMicrovolts = 0,
                currentBpm = null,
                lastRrMs = null,
                signalQuality = "UNKNOWN",
            )
        }
        startOrReport()
    }

    private fun startOrReport() {
        val connected = bleManager.state.value as? BleUiState.Connected
        when {
            connected == null -> synchronized(lock) {
                if (phase == EcgPhase.PREVIEW) {
                    _state.value = _state.value.copy(
                        streamReady = false,
                        streamError = Loc.tr("请先连接心率带"),
                    )
                }
            }
            !connected.pmdReady -> synchronized(lock) {
                if (phase == EcgPhase.PREVIEW) {
                    _state.value = _state.value.copy(
                        streamReady = false,
                        streamError = Loc.tr("当前心率带不支持心电数据流（需要 Polar H10）"),
                    )
                }
            }
            bleManager.isEcgStreaming() -> synchronized(lock) {
                if (phase == EcgPhase.PREVIEW) {
                    _state.value = _state.value.copy(streamReady = true, streamError = null)
                    startTickerLocked()
                }
            }
            else -> bleManager.startEcg()
        }
    }

    /** Starts saving samples into a new record. Returns false when the stream is not ready. */
    fun startRecording(): Boolean {
        synchronized(lock) {
            if (phase != EcgPhase.PREVIEW || !_state.value.streamReady) {
                _state.value = _state.value.copy(
                    streamError = _state.value.streamError ?: Loc.tr("心电数据流尚未就绪，请稍候或重试"),
                )
                return false
            }
            val now = System.currentTimeMillis()
            val file = EcgFiles.newRecordingFile(context, now)
            val stream = runCatching { EcgFiles.openStream(file) }.getOrNull()
            if (stream == null) {
                _state.value = _state.value.copy(streamError = Loc.tr("无法创建记录文件，请检查存储空间"))
                return false
            }
            recorded.clear()
            recordingFile = file
            fileStream = stream
            recordStartedAt = now
            phase = EcgPhase.RECORDING
            acceptSamples = true
            _state.value = _state.value.copy(
                phase = EcgPhase.RECORDING,
                elapsedMs = 0L,
                sampleCount = 0,
                savedRecordId = null,
                savedMessage = null,
                saveError = null,
            )
        }
        EcgForegroundService.start(context)
        synchronized(lock) { startTickerLocked() }
        return true
    }

    fun pauseRecording() {
        synchronized(lock) {
            if (phase != EcgPhase.RECORDING) return
            phase = EcgPhase.PAUSED
            acceptSamples = false
            _state.value = _state.value.copy(phase = EcgPhase.PAUSED)
            EcgNotifier.update(context, _state.value.elapsedMs, true)
        }
    }

    fun resumeRecording() {
        synchronized(lock) {
            if (phase != EcgPhase.PAUSED) return
            phase = EcgPhase.RECORDING
            acceptSamples = true
            _state.value = _state.value.copy(phase = EcgPhase.RECORDING)
            EcgNotifier.update(context, _state.value.elapsedMs, false)
        }
    }

    /** Stops the stream, closes the file and saves the record with local metrics. */
    fun stopAndSave(autoMessage: String? = null) {
        val samples: IntArray
        val startedAt: Long
        val filePath: String
        synchronized(lock) {
            if (phase != EcgPhase.RECORDING && phase != EcgPhase.PAUSED) return
            phase = EcgPhase.SAVING
            acceptSamples = false
            _state.value = _state.value.copy(phase = EcgPhase.SAVING, saveError = null, liveSamples = emptyList())
            stopTickerLocked()
            runCatching { fileStream?.flush() }
            runCatching { fileStream?.close() }
            fileStream = null
            samples = IntArray(recorded.size) { recorded[it] }
            startedAt = recordStartedAt
            filePath = recordingFile?.absolutePath.orEmpty()
            recorded.clear()
            recordingFile = null
            liveBuffer.clear()
        }
        EcgForegroundService.stop(context)
        EcgNotifier.cancel(context)
        bleManager.stopEcg()
        scope.launch(Dispatchers.IO) { finishSave(samples, startedAt, filePath, autoMessage) }
    }

    /** Abandons the current recording without saving (used when leaving / discarding). */
    fun discardRecording() {
        val filePath: String?
        synchronized(lock) {
            if (phase != EcgPhase.RECORDING && phase != EcgPhase.PAUSED) return
            phase = EcgPhase.IDLE
            acceptSamples = false
            stopTickerLocked()
            runCatching { fileStream?.close() }
            fileStream = null
            filePath = recordingFile?.absolutePath
            recordingFile = null
            recorded.clear()
            liveBuffer.clear()
            _state.value = EcgUiState(phase = EcgPhase.IDLE)
        }
        filePath?.let { EcgFiles.delete(it) }
        EcgForegroundService.stop(context)
        EcgNotifier.cancel(context)
        bleManager.stopEcg()
    }

    fun clearSavedEvent() {
        synchronized(lock) {
            if (phase == EcgPhase.IDLE || phase == EcgPhase.PREVIEW) {
                _state.value = _state.value.copy(savedRecordId = null, savedMessage = null)
            }
        }
    }

    private suspend fun finishSave(
        samples: IntArray,
        startedAt: Long,
        filePath: String,
        autoMessage: String?,
    ) {
        try {
            if (samples.size < MIN_SAMPLES) {
                EcgFiles.delete(filePath)
                synchronized(lock) {
                    phase = EcgPhase.PREVIEW
                    stopTickerLocked()
                    liveBuffer.clear()
                    _state.value = EcgUiState(
                        phase = EcgPhase.PREVIEW,
                        streamReady = false,
                        streamError = Loc.tr("记录时间太短（至少 2 秒），未保存"),
                    )
                }
                return
            }
            val metrics = EcgAnalysis.analyze(samples, EcgFiles.SAMPLE_RATE)
            val record = EcgRecord(
                startedAt = startedAt,
                durationMs = metrics.durationMs,
                sampleRate = EcgFiles.SAMPLE_RATE,
                sampleCount = metrics.sampleCount,
                beatCount = metrics.beatCount,
                avgHr = metrics.avgHr,
                minHr = metrics.minHr,
                maxHr = metrics.maxHr,
                rmssdMs = metrics.rmssdMs,
                sdnnMs = metrics.sdnnMs,
                noisePct = metrics.noisePct,
                irregularPct = metrics.irregularPct,
                quality = metrics.quality,
                filePath = filePath,
            )
            val id = dao.insert(record)
            synchronized(lock) {
                phase = EcgPhase.IDLE
                stopTickerLocked()
                liveBuffer.clear()
                _state.value = EcgUiState(
                    phase = EcgPhase.IDLE,
                    savedRecordId = id,
                    savedMessage = autoMessage,
                )
            }
        } catch (e: Exception) {
            synchronized(lock) {
                phase = EcgPhase.PREVIEW
                _state.value = EcgUiState(
                    phase = EcgPhase.PREVIEW,
                    streamReady = false,
                    streamError = Loc.tr("保存失败：{0}", e.message ?: "未知错误"),
                )
            }
        }
    }

    // ---- BLE callbacks (binder thread) ----

    override fun onEcgStarted() {
        synchronized(lock) {
            if (phase == EcgPhase.PREVIEW) {
                _state.value = _state.value.copy(streamReady = true, streamError = null)
                startTickerLocked()
            }
        }
    }

    override fun onEcgStartFailed(message: String) {
        synchronized(lock) {
            if (phase == EcgPhase.PREVIEW) {
                stopTickerLocked()
                _state.value = _state.value.copy(
                    streamReady = false,
                    streamError = message,
                    liveSamples = emptyList(),
                    currentBpm = null,
                    lastRrMs = null,
                    signalQuality = "UNKNOWN",
                )
            }
        }
    }

    override fun onEcgStreamStopped(reason: String) {
        var autoSave = false
        synchronized(lock) {
            if (phase == EcgPhase.RECORDING || phase == EcgPhase.PAUSED) {
                autoSave = true
            } else if (phase == EcgPhase.PREVIEW) {
                stopTickerLocked()
                _state.value = _state.value.copy(
                    streamReady = false,
                    streamError = reason,
                    liveSamples = emptyList(),
                    currentBpm = null,
                    lastRrMs = null,
                    signalQuality = "UNKNOWN",
                )
            }
        }
        if (autoSave) stopAndSave(autoMessage = reason)
    }

    override fun onEcgSamples(samples: IntArray) {
        var autoStop = false
        synchronized(lock) {
            for (s in samples) {
                liveBuffer.addLast(s)
                while (liveBuffer.size > LIVE_CAPACITY) liveBuffer.removeFirst()
            }
            if (acceptSamples && phase == EcgPhase.RECORDING) {
                for (s in samples) recorded.add(s)
                val stream = fileStream
                if (stream != null) {
                    runCatching {
                        for (s in samples) EcgFiles.writeSample(stream, s)
                    }
                }
                if (recorded.size >= MAX_SAMPLES) autoStop = true
            }
        }
        if (autoStop) stopAndSave(autoMessage = Loc.tr("已到 10 分钟上限，自动结束并保存"))
    }

    private fun resetLiveMetricsLocked() {
        lastAnalysis = null
        lastGoodBpm = null
        lastGoodRr = null
        lastGoodQuality = "UNKNOWN"
        lastGoodAtMs = 0L
        liveScaleMax = 0
    }

    private fun startTickerLocked() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            var tick = 0
            while (isActive) {
                delay(TICK_MS)
                tick++
                val arr: IntArray
                val phaseNow: EcgPhase
                val elapsed: Long
                val count: Int
                synchronized(lock) {
                    phaseNow = phase
                    if (phaseNow != EcgPhase.PREVIEW && phaseNow != EcgPhase.RECORDING && phaseNow != EcgPhase.PAUSED) {
                        return@launch
                    }
                    arr = liveBuffer.toIntArray()
                    val recording = phaseNow == EcgPhase.RECORDING || phaseNow == EcgPhase.PAUSED
                    elapsed = if (recording) recorded.size * 1000L / EcgFiles.SAMPLE_RATE else 0L
                    count = if (recording) recorded.size else 0
                }
                if (tick % ANALYSIS_INTERVAL_TICKS == 0 && arr.size >= EcgFiles.SAMPLE_RATE * 2) {
                    val quick = runCatching { EcgAnalysis.analyze(arr, EcgFiles.SAMPLE_RATE) }.getOrNull()
                    if (quick != null) {
                        lastAnalysis = quick
                        if (quick.beatCount >= 2 && quick.avgHr != null) {
                            lastGoodBpm = quick.avgHr
                            lastGoodRr = quick.lastRrMs
                            lastGoodQuality = quick.quality
                            lastGoodAtMs = SystemClock.elapsedRealtime()
                        }
                    }
                    // Smooth the vertical scale: rise quickly to the current peak, decay slowly,
                    // so the live trace does not jump when a QRS complex enters or leaves the window.
                    var peak = 0
                    for (v in arr) {
                        val a = if (v < 0) -v else v
                        if (a > peak) peak = a
                    }
                    val decayed = (liveScaleMax * 0.97f).toInt()
                    liveScaleMax = maxOf(peak, decayed, MIN_LIVE_SCALE_UV)
                }
                val liveTail = if (arr.size > LIVE_DISPLAY_SAMPLES) {
                    arr.copyOfRange(arr.size - LIVE_DISPLAY_SAMPLES, arr.size)
                } else {
                    arr
                }
                val quick = lastAnalysis
                val fresh = quick != null && quick.beatCount >= 2 && quick.avgHr != null
                val nowElapsed = SystemClock.elapsedRealtime()
                val holdGood = lastGoodAtMs > 0 && nowElapsed - lastGoodAtMs <= GOOD_HOLD_MS
                val bpm = when {
                    fresh -> quick?.avgHr
                    holdGood -> lastGoodBpm
                    else -> null
                }
                val rr = when {
                    fresh -> quick?.lastRrMs
                    holdGood -> lastGoodRr
                    else -> null
                }
                val quality = when {
                    fresh -> quick?.quality ?: "UNKNOWN"
                    holdGood -> lastGoodQuality
                    else -> "UNKNOWN"
                }
                var notifElapsed = -1L
                synchronized(lock) {
                    val nowPhase = phase
                    if (nowPhase == EcgPhase.PREVIEW || nowPhase == EcgPhase.RECORDING || nowPhase == EcgPhase.PAUSED) {
                        val cur = _state.value
                        val recording = nowPhase == EcgPhase.RECORDING || nowPhase == EcgPhase.PAUSED
                        _state.value = cur.copy(
                            elapsedMs = if (recording) elapsed else 0L,
                            sampleCount = if (recording) count else 0,
                            liveSamples = liveTail.toList(),
                            liveScaleMicrovolts = liveScaleMax,
                            currentBpm = bpm,
                            lastRrMs = rr,
                            signalQuality = quality,
                        )
                        if (tick % NOTIFY_INTERVAL_TICKS == 0 && nowPhase == EcgPhase.RECORDING) notifElapsed = elapsed
                    }
                }
                if (notifElapsed >= 0L) EcgNotifier.update(context, notifElapsed, false)
            }
        }
    }

    private fun stopTickerLocked() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private companion object {
        const val LIVE_CAPACITY = EcgFiles.SAMPLE_RATE * 5
        const val LIVE_DISPLAY_SAMPLES = EcgFiles.SAMPLE_RATE * 3
        const val MIN_SAMPLES = EcgFiles.SAMPLE_RATE * 2
        const val MAX_SAMPLES = EcgFiles.SAMPLE_RATE * 60 * 10
        const val TICK_MS = 50L
        const val ANALYSIS_INTERVAL_TICKS = 6 // ~300 ms
        const val NOTIFY_INTERVAL_TICKS = 20 // ~1 s
        const val GOOD_HOLD_MS = 4_000L
        const val MIN_LIVE_SCALE_UV = 400
    }
}
