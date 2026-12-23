package dev.bri.polarbear.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.data.model.WorkoutSession
import dev.bri.polarbear.data.model.WorkoutSessionWithDetails
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class WorkoutHistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val sessionRepo = (application as PolarBearApp).sessionRepository

    val sessions: StateFlow<List<WorkoutSession>> = sessionRepo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun deleteSession(id: Long) {
        viewModelScope.launch { sessionRepo.delete(id) }
    }
}

/** Loads one session row (with phase records) for the finish page. */
class FinishViewModel(application: Application) : AndroidViewModel(application) {
    private val sessionRepo = (application as PolarBearApp).sessionRepository

    private val _details = MutableStateFlow<WorkoutSessionWithDetails?>(null)
    val details: StateFlow<WorkoutSessionWithDetails?> = _details.asStateFlow()

    private var job: Job? = null

    fun load(sessionId: Long) {
        job?.cancel()
        job = viewModelScope.launch {
            sessionRepo.observeWithDetails(sessionId).collect { _details.value = it }
        }
    }
}

/** Loads a session with its heart-rate samples and phase records for the record detail page. */
class WorkoutSessionDetailViewModel(application: Application) : AndroidViewModel(application) {
    private val sessionRepo = (application as PolarBearApp).sessionRepository

    private val _details = MutableStateFlow<WorkoutSessionWithDetails?>(null)
    val details: StateFlow<WorkoutSessionWithDetails?> = _details.asStateFlow()

    private var job: Job? = null
    private var currentId: Long = -1

    fun load(sessionId: Long) {
        if (currentId == sessionId && job != null) return
        currentId = sessionId
        job?.cancel()
        job = viewModelScope.launch {
            sessionRepo.observeWithDetails(sessionId).collect { _details.value = it }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val id = currentId
        if (id <= 0) return
        viewModelScope.launch {
            sessionRepo.delete(id)
            onDeleted()
        }
    }
}
