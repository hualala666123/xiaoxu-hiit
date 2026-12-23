package dev.bri.polarbear.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.ai.AiModels
import dev.bri.polarbear.ai.DeepSeekException
import dev.bri.polarbear.data.model.EcgRecord
import dev.bri.polarbear.ecg.EcgAi
import dev.bri.polarbear.ecg.EcgFiles
import dev.bri.polarbear.util.Loc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Screen-facing wrapper around the app-scoped ECG recorder. */
class EcgRecordViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PolarBearApp
    private val recorder = app.ecgRecorder
    val state = recorder.state
    val bleState = app.bleManager.state

    fun onEnter() = recorder.onScreenEnter()
    fun onLeave() = recorder.onScreenLeave()
    fun retry() = recorder.retryStream()
    fun startRecording(): Boolean = recorder.startRecording()
    fun pause() = recorder.pauseRecording()
    fun resume() = recorder.resumeRecording()
    fun stopAndSave() = recorder.stopAndSave()
    fun discard() = recorder.discardRecording()
    fun clearSaved() = recorder.clearSavedEvent()
}

/** ECG record list with cached sparkline thumbnails read from the raw files. */
class EcgListViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PolarBearApp
    private val dao = app.database.ecgRecordDao()
    val records = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _thumbs = MutableStateFlow<Map<Long, IntArray>>(emptyMap())
    val thumbs = _thumbs.asStateFlow()

    init {
        viewModelScope.launch {
            records.collect { list ->
                val current = _thumbs.value
                val ids = list.map { it.id }.toSet()
                val kept = current.filterKeys { it in ids }
                val missing = list.filter { it.id !in kept && it.sampleCount > 0 }
                val loaded = if (missing.isEmpty()) {
                    emptyMap()
                } else {
                    withContext(Dispatchers.IO) {
                        missing.associate { rec ->
                            val samples = EcgFiles.readSamples(rec.filePath)
                            rec.id to EcgFiles.downsample(samples, THUMB_POINTS)
                        }
                    }
                }
                if (kept !== current || loaded.isNotEmpty()) {
                    _thumbs.value = kept + loaded
                }
            }
        }
    }

    fun delete(record: EcgRecord) {
        viewModelScope.launch(Dispatchers.IO) {
            EcgFiles.delete(record.filePath)
            dao.deleteById(record.id)
        }
    }

    private companion object {
        const val THUMB_POINTS = 140
    }
}

/** Detail screen: observes one record, loads its waveform and requests the AI interpretation. */
class EcgDetailViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PolarBearApp
    private val dao = app.database.ecgRecordDao()

    private val _record = MutableStateFlow<EcgRecord?>(null)
    val record = _record.asStateFlow()

    private val _samples = MutableStateFlow(IntArray(0))
    val samples = _samples.asStateFlow()

    private val _aiLoading = MutableStateFlow(false)
    val aiLoading = _aiLoading.asStateFlow()

    private val _aiError = MutableStateFlow<String?>(null)
    val aiError = _aiError.asStateFlow()

    private var boundId = 0L
    private var observeJob: Job? = null
    private var aiJob: Job? = null

    fun bind(id: Long) {
        if (boundId == id && observeJob?.isActive == true) return
        if (boundId != id) {
            _aiError.value = null
            _aiLoading.value = false
        }
        boundId = id
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            dao.observeById(id).collect { rec ->
                _record.value = rec
            }
        }
        viewModelScope.launch {
            val samples = withContext(Dispatchers.IO) {
                val rec = dao.getById(id)
                if (rec == null) IntArray(0) else EcgFiles.readSamples(rec.filePath)
            }
            _samples.value = samples
        }
    }

    /** One-shot AI summary of this record (independent of the AI coach conversation). */
    fun interpret() {
        if (aiJob?.isActive == true) return
        val rec = _record.value ?: return
        val settings = app.aiSettings.settings.value
        if (!settings.hasKey) {
            _aiError.value = Loc.tr("请先到 AI 设置里填写 DeepSeek API Key")
            return
        }
        _aiError.value = null
        _aiLoading.value = true
        aiJob = viewModelScope.launch {
            try {
                val cached = _samples.value
                val samples = if (cached.isNotEmpty()) {
                    cached
                } else {
                    withContext(Dispatchers.IO) { EcgFiles.readSamples(rec.filePath) }
                }
                val (result, usage) = EcgAi.interpret(settings.apiKey, settings.model, rec, samples)
                val model = AiModels.safe(settings.model)
                app.aiSettings.recordUsage(usage.promptTokens, usage.completionTokens, model)
                val latest = dao.getById(rec.id) ?: rec
                dao.update(
                    latest.copy(
                        aiStatus = "DONE",
                        aiTitle = result.title,
                        aiBody = result.body,
                        aiBasis = result.basis.joinToString("\n").ifBlank { null },
                        aiError = null,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = (e as? DeepSeekException)?.userMessage
                    ?: e.message?.take(80)
                    ?: Loc.tr("AI 总结失败，请稍后重试")
                _aiError.value = msg
                runCatching {
                    val latest = dao.getById(rec.id) ?: rec
                    dao.update(
                        latest.copy(
                            aiStatus = if (latest.aiBody.isNullOrBlank()) "ERROR" else latest.aiStatus,
                            aiError = msg,
                        ),
                    )
                }
            } finally {
                _aiLoading.value = false
                aiJob = null
            }
        }
    }

    /** Deletes the record's raw waveform file and metadata row, then calls [onDone]. */
    fun delete(onDone: () -> Unit = {}) {
        val rec = _record.value ?: return
        aiJob?.cancel()
        aiJob = null
        _aiLoading.value = false
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                EcgFiles.delete(rec.filePath)
                dao.deleteById(rec.id)
            }
            onDone()
        }
    }

    fun shareCsv(context: Context) {
        val rec = _record.value ?: return
        val data = _samples.value
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { EcgFiles.exportCsv(context, rec, data) }
            EcgFiles.shareExportedFile(context, file)
        }
    }
}
