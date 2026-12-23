package dev.bri.polarbear.util

import android.content.Context
import dev.bri.polarbear.workout.AiFollowSettings
import dev.bri.polarbear.workout.AiVoiceLevel
import dev.bri.polarbear.workout.SmartSettings
import dev.bri.polarbear.workout.WorkoutMode
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.defaultZoneRanges
import dev.bri.polarbear.workout.normalizeZones
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Local-only user profile: age (asked on first launch), max heart rate (estimated with Tanaka,
 * optionally corrected by the user), the three configurable heart-rate zone percentage ranges,
 * the chosen workout mode and the editable smart-mode parameters.
 */
class UserSettings(context: Context) {

    private val prefs = context.getSharedPreferences("hiit_user_prefs", Context.MODE_PRIVATE)

    private val _zones = MutableStateFlow(loadZones())
    val zones: StateFlow<List<ZoneRange>> = _zones.asStateFlow()

    private val _voiceEnabled = MutableStateFlow(prefs.getBoolean(KEY_VOICE_ENABLED, true))
    /** Whether phase-change / finish voice reminders are spoken during a workout. */
    val voiceEnabled: StateFlow<Boolean> = _voiceEnabled.asStateFlow()

    private val _workoutMode = MutableStateFlow(loadWorkoutMode())
    /** Standard countdown or smart heart-rate gated mode; the choice is remembered. */
    val workoutMode: StateFlow<WorkoutMode> = _workoutMode.asStateFlow()

    private val _smartSettings = MutableStateFlow(loadSmartSettings(_zones.value))
    val smartSettings: StateFlow<SmartSettings> = _smartSettings.asStateFlow()

    private val _aiFollowSettings = MutableStateFlow(loadAiFollowSettings(_zones.value))
    /** AI follow mode: baselines, how far AI may adjust, voice level. */
    val aiFollowSettings: StateFlow<AiFollowSettings> = _aiFollowSettings.asStateFlow()

    fun updateAiFollowSettings(settings: AiFollowSettings) {
        val normalized = settings.normalized(_zones.value)
        prefs.edit()
            .putInt(KEY_AIF_TARGET_PCT, normalized.targetPct)
            .putInt(KEY_AIF_THRESHOLD_PCT, normalized.thresholdPct)
            .putInt(KEY_AIF_MAX_EXTEND, normalized.maxExtendSeconds)
            .putInt(KEY_AIF_WORK_ADJUST, normalized.workAdjustSeconds)
            .putInt(KEY_AIF_RECOVERY_ADJUST, normalized.recoveryAdjustSeconds)
            .putInt(KEY_AIF_MIN_RECOVERY, normalized.minRecoverySeconds)
            .putString(KEY_AIF_VOICE_LEVEL, normalized.voiceLevel.key)
            .putBoolean(KEY_AIF_ENABLED, normalized.aiEnabled)
            .putBoolean(KEY_AIF_AEROBIC_FIXED, normalized.aerobicFixedDuration)
            .putBoolean(KEY_AIF_DYNAMIC_WARMUP, normalized.dynamicWarmup)
            .apply()
        _aiFollowSettings.value = normalized
    }

    fun resetAiFollowSettings() {
        prefs.edit().apply {
            remove(KEY_AIF_TARGET_PCT)
            remove(KEY_AIF_THRESHOLD_PCT)
            remove(KEY_AIF_MAX_EXTEND)
            remove(KEY_AIF_WORK_ADJUST)
            remove(KEY_AIF_RECOVERY_ADJUST)
            remove(KEY_AIF_MIN_RECOVERY)
            remove(KEY_AIF_VOICE_LEVEL)
            remove(KEY_AIF_ENABLED)
            remove(KEY_AIF_AEROBIC_FIXED)
            remove(KEY_AIF_DYNAMIC_WARMUP)
        }.apply()
        _aiFollowSettings.value = AiFollowSettings.DEFAULT.normalized(_zones.value)
    }

    fun setVoiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VOICE_ENABLED, enabled).apply()
        _voiceEnabled.value = enabled
    }

    fun setWorkoutMode(mode: WorkoutMode) {
        prefs.edit().putString(KEY_WORKOUT_MODE, mode.key).apply()
        _workoutMode.value = mode
    }

    fun updateSmartSettings(settings: SmartSettings) {
        val normalized = settings.normalized(_zones.value)
        persistSmartSettings(normalized)
        _smartSettings.value = normalized
    }

    fun resetSmartSettings() {
        prefs.edit().apply {
            remove(KEY_SMART_THRESHOLD)
            remove(KEY_SMART_TARGET)
            remove(KEY_SMART_MAX_EXTEND)
            remove(KEY_SMART_EARLY_EXIT)
            remove(KEY_SMART_MIN_RECOVERY)
            remove(KEY_SMART_RECOVERY_DROP)
            remove(KEY_SMART_RECOVERY_STABLE)
        }.apply()
        _smartSettings.value = SmartSettings.DEFAULT.normalized(_zones.value)
    }

    val isConfigured: Boolean
        get() = prefs.contains(KEY_MAX_HR)

    val age: Int
        get() = prefs.getInt(KEY_AGE, DEFAULT_AGE)

    val maxHr: Int
        get() = prefs.getInt(KEY_MAX_HR, HrMath.tanaka(age))

    fun save(age: Int, maxHr: Int) {
        prefs.edit()
            .putInt(KEY_AGE, age)
            .putInt(KEY_MAX_HR, maxHr)
            .apply()
    }

    /** Replace all three zone ranges (already clamped/ordered by the caller or here). */
    fun updateZones(zones: List<ZoneRange>) {
        val normalized = normalizeZones(zones)
        prefs.edit().apply {
            normalized.forEach { z ->
                putInt(zoneLowKey(z.slot), z.lowPct)
                putInt(zoneHighKey(z.slot), z.highPct)
            }
        }.apply()
        _zones.value = normalized
        normalizeSmartForZones(normalized)
        normalizeAiFollowForZones(normalized)
    }

    /** Restore the built-in 50–60 / 60–70 / 80–95 presets. */
    fun resetZones() {
        prefs.edit().apply {
            ZoneSlot.entries.forEach { remove(zoneLowKey(it)); remove(zoneHighKey(it)) }
        }.apply()
        _zones.value = defaultZoneRanges()
        normalizeSmartForZones(_zones.value)
        normalizeAiFollowForZones(_zones.value)
    }

    private fun normalizeSmartForZones(zones: List<ZoneRange>) {
        val current = _smartSettings.value
        val normalized = current.normalized(zones)
        if (normalized != current) {
            persistSmartSettings(normalized)
            _smartSettings.value = normalized
        }
    }

    private fun normalizeAiFollowForZones(zones: List<ZoneRange>) {
        val current = _aiFollowSettings.value
        val normalized = current.normalized(zones)
        if (normalized != current) {
            updateAiFollowSettings(normalized)
        }
    }

    private fun loadZones(): List<ZoneRange> = normalizeZones(
        ZoneSlot.entries.map { slot ->
            ZoneRange(
                slot = slot,
                lowPct = prefs.getInt(zoneLowKey(slot), slot.defaultLowPct),
                highPct = prefs.getInt(zoneHighKey(slot), slot.defaultHighPct),
            )
        }
    )

    private fun loadWorkoutMode(): WorkoutMode =
        WorkoutMode.fromKey(prefs.getString(KEY_WORKOUT_MODE, null))

    private fun loadSmartSettings(zones: List<ZoneRange>): SmartSettings = SmartSettings(
        thresholdPct = prefs.getInt(KEY_SMART_THRESHOLD, SmartSettings.DEFAULT.thresholdPct),
        targetPct = prefs.getInt(KEY_SMART_TARGET, SmartSettings.DEFAULT.targetPct),
        maxExtendSeconds = prefs.getInt(KEY_SMART_MAX_EXTEND, SmartSettings.DEFAULT.maxExtendSeconds),
        recoveryEarlyExitEnabled = prefs.getBoolean(
            KEY_SMART_EARLY_EXIT,
            SmartSettings.DEFAULT.recoveryEarlyExitEnabled,
        ),
        minRecoverySeconds = prefs.getInt(
            KEY_SMART_MIN_RECOVERY,
            SmartSettings.DEFAULT.minRecoverySeconds,
        ),
        recoveryDropBpm = prefs.getInt(KEY_SMART_RECOVERY_DROP, SmartSettings.DEFAULT.recoveryDropBpm),
        recoveryStableSeconds = prefs.getInt(
            KEY_SMART_RECOVERY_STABLE,
            SmartSettings.DEFAULT.recoveryStableSeconds,
        ),
    ).normalized(zones)

    private fun persistSmartSettings(s: SmartSettings) {
        prefs.edit()
            .putInt(KEY_SMART_THRESHOLD, s.thresholdPct)
            .putInt(KEY_SMART_TARGET, s.targetPct)
            .putInt(KEY_SMART_MAX_EXTEND, s.maxExtendSeconds)
            .putBoolean(KEY_SMART_EARLY_EXIT, s.recoveryEarlyExitEnabled)
            .putInt(KEY_SMART_MIN_RECOVERY, s.minRecoverySeconds)
            .putInt(KEY_SMART_RECOVERY_DROP, s.recoveryDropBpm)
            .putInt(KEY_SMART_RECOVERY_STABLE, s.recoveryStableSeconds)
            .apply()
    }

    private fun loadAiFollowSettings(zones: List<ZoneRange>): AiFollowSettings = AiFollowSettings(
        targetPct = prefs.getInt(KEY_AIF_TARGET_PCT, AiFollowSettings.DEFAULT.targetPct),
        thresholdPct = prefs.getInt(KEY_AIF_THRESHOLD_PCT, AiFollowSettings.DEFAULT.thresholdPct),
        maxExtendSeconds = prefs.getInt(KEY_AIF_MAX_EXTEND, AiFollowSettings.DEFAULT.maxExtendSeconds),
        workAdjustSeconds = prefs.getInt(KEY_AIF_WORK_ADJUST, AiFollowSettings.DEFAULT.workAdjustSeconds),
        recoveryAdjustSeconds = prefs.getInt(KEY_AIF_RECOVERY_ADJUST, AiFollowSettings.DEFAULT.recoveryAdjustSeconds),
        minRecoverySeconds = prefs.getInt(KEY_AIF_MIN_RECOVERY, AiFollowSettings.DEFAULT.minRecoverySeconds),
        voiceLevel = AiVoiceLevel.fromKey(prefs.getString(KEY_AIF_VOICE_LEVEL, null)),
        aiEnabled = prefs.getBoolean(KEY_AIF_ENABLED, true),
        aerobicFixedDuration = prefs.getBoolean(KEY_AIF_AEROBIC_FIXED, false),
        dynamicWarmup = prefs.getBoolean(KEY_AIF_DYNAMIC_WARMUP, false),
    ).normalized(zones)

    private fun zoneLowKey(slot: ZoneSlot) = "zone_${slot.key}_low"
    private fun zoneHighKey(slot: ZoneSlot) = "zone_${slot.key}_high"

    companion object {
        const val DEFAULT_AGE = 30
        private const val KEY_AGE = "age"
        private const val KEY_MAX_HR = "max_hr"
        private const val KEY_VOICE_ENABLED = "voice_enabled"
        private const val KEY_WORKOUT_MODE = "workout_mode"
        private const val KEY_SMART_THRESHOLD = "smart_threshold_pct"
        private const val KEY_SMART_TARGET = "smart_target_pct"
        private const val KEY_SMART_MAX_EXTEND = "smart_max_extend_seconds"
        private const val KEY_SMART_EARLY_EXIT = "smart_recovery_early_exit"
        private const val KEY_SMART_MIN_RECOVERY = "smart_min_recovery_seconds"
        private const val KEY_SMART_RECOVERY_DROP = "smart_recovery_drop_bpm"
        private const val KEY_SMART_RECOVERY_STABLE = "smart_recovery_stable_seconds"
        private const val KEY_AIF_TARGET_PCT = "aif_target_pct"
        private const val KEY_AIF_THRESHOLD_PCT = "aif_threshold_pct"
        private const val KEY_AIF_MAX_EXTEND = "aif_max_extend_seconds"
        private const val KEY_AIF_WORK_ADJUST = "aif_work_adjust_seconds"
        private const val KEY_AIF_RECOVERY_ADJUST = "aif_recovery_adjust_seconds"
        private const val KEY_AIF_MIN_RECOVERY = "aif_min_recovery_seconds"
        private const val KEY_AIF_VOICE_LEVEL = "aif_voice_level"
        private const val KEY_AIF_ENABLED = "aif_ai_enabled"
        private const val KEY_AIF_AEROBIC_FIXED = "aif_aerobic_fixed"
        private const val KEY_AIF_DYNAMIC_WARMUP = "aif_dynamic_warmup"
    }
}
