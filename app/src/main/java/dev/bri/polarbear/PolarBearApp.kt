package dev.bri.polarbear

import android.app.Application
import dev.bri.polarbear.ai.AiChatStore
import dev.bri.polarbear.ai.AiSettingsStore
import dev.bri.polarbear.ble.BleManager
import dev.bri.polarbear.data.TemplateStore
import dev.bri.polarbear.data.db.AppDatabase
import dev.bri.polarbear.ecg.EcgRecorder
import dev.bri.polarbear.repository.SessionRepository
import dev.bri.polarbear.util.Loc
import dev.bri.polarbear.util.UserSettings
import dev.bri.polarbear.voice.VoiceCoach

class PolarBearApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Loc.init(this)
    }

    val database by lazy { AppDatabase.getInstance(this) }
    val sessionRepository by lazy { SessionRepository(database.workoutSessionDao()) }
    /**
     * App-scoped BLE manager shared by the scan/home screens and the running workout session.
     * The workout collects heart-rate state itself, so timer input no longer depends on the
     * workout page being resumed.
     */
    val bleManager by lazy { BleManager(this) }
    /**
     * App-scoped experimental ECG recorder: keeps the preview stream, recording buffers and
     * foreground-service backed recording alive across screens.
     */
    val ecgRecorder by lazy {
        EcgRecorder(this, bleManager, database.ecgRecordDao()).also { bleManager.setEcgCallback(it) }
    }
    /**
     * True while a WorkoutExecutionViewModel in this process owns a running session. Used so a
     * configuration change / activity recreation does not mistake the periodic draft for an
     * interrupted session left behind by a killed process.
     */
    @Volatile
    var workoutActive: Boolean = false
    val userSettings by lazy { UserSettings(this) }
    val templateStore by lazy { TemplateStore(this) }
    /** DeepSeek API key / model / switches and local chat history for the AI coach. */
    val aiSettings by lazy { AiSettingsStore(this) }
    val aiChatStore by lazy { AiChatStore(this) }

    /**
     * App-scoped so the end-of-workout line keeps playing after the workout screen (and its
     * ViewModel) is gone.
     */
    val voiceCoach by lazy { VoiceCoach(this) { userSettings.voiceEnabled.value } }
}
