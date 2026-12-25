package dev.bri.polarbear.viewmodel

import dev.bri.polarbear.util.Loc

import android.app.Application
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.WorkoutNotifier
import dev.bri.polarbear.ai.AiAdjustment
import dev.bri.polarbear.ai.AiAerobicCoach
import dev.bri.polarbear.ai.AiAerobicContext
import dev.bri.polarbear.ai.AiAerobicDecision
import dev.bri.polarbear.ai.AiChatContext
import dev.bri.polarbear.ai.AiChatReply
import dev.bri.polarbear.ai.AiCoachChat
import dev.bri.polarbear.ai.AiFollowCoach
import dev.bri.polarbear.ai.AiFollowContext
import dev.bri.polarbear.ai.AiFollowDecision
import dev.bri.polarbear.ai.AiModels
import dev.bri.polarbear.ai.ChatLimits
import dev.bri.polarbear.ai.CrossRoundKey
import dev.bri.polarbear.ai.CrossRoundPlanResult
import dev.bri.polarbear.ai.buildCrossRoundSnapshot
import dev.bri.polarbear.ai.computeRemainingPlanChange
import dev.bri.polarbear.ai.crossRoundKey
import dev.bri.polarbear.ai.DeepSeekClient
import dev.bri.polarbear.ai.DeepSeekException
import dev.bri.polarbear.ble.BleUiState
import dev.bri.polarbear.data.model.HrSample
import dev.bri.polarbear.data.model.SessionPhaseRecord
import dev.bri.polarbear.data.model.WorkoutSession
import dev.bri.polarbear.data.model.ZoneSnapshot
import dev.bri.polarbear.service.WorkoutForegroundService
import dev.bri.polarbear.util.HrMath
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.workout.AI_AEROBIC_EXTEND_MAX_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_HIGH_GRACE_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_LOW_GRACE_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_EXTEND_MIN_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_MAX_TEMPLATE_PCT
import dev.bri.polarbear.workout.AI_AEROBIC_SESSION_EXTEND_CAP_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_USER_CAP_TEMPLATE_PCT
import dev.bri.polarbear.workout.AI_AEROBIC_USER_SESSION_EXTEND_CAP_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_WALKS_PER_PHASE
import dev.bri.polarbear.workout.AI_AEROBIC_WALK_GAP_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_WALK_MAX_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_WALK_MIN_SECONDS
import dev.bri.polarbear.workout.AI_HR_HIGH_FLOOR_PCT
import dev.bri.polarbear.workout.AI_HR_LOW_FLOOR_PCT
import dev.bri.polarbear.workout.AI_HR_MAX_STEP_PCT
import dev.bri.polarbear.workout.AI_MAX_ADDED_ROUNDS_PCT
import dev.bri.polarbear.workout.AI_MAX_EXTENDS_PER_ROUND
import dev.bri.polarbear.workout.AI_MAX_TARGET_SCALE_PCT
import dev.bri.polarbear.workout.AI_MIN_TARGET_SCALE_PCT
import dev.bri.polarbear.workout.AI_RECOVERY_DROP_BPM
import dev.bri.polarbear.workout.AI_RECOVERY_SCALE_MAX_PCT
import dev.bri.polarbear.workout.AI_RECOVERY_SCALE_MIN_PCT
import dev.bri.polarbear.workout.AI_RECOVERY_STABLE_SECONDS
import dev.bri.polarbear.workout.AI_SAFETY_PEAK_PCT
import dev.bri.polarbear.workout.AI_SAFETY_PEAK_SECONDS
import dev.bri.polarbear.workout.AI_TOTAL_HARD_WORK_PCT
import dev.bri.polarbear.workout.AiFollowSettings
import dev.bri.polarbear.workout.AiPolicy
import dev.bri.polarbear.workout.AiVoiceLevel
import dev.bri.polarbear.workout.HrPoint
import dev.bri.polarbear.workout.PlanPhase
import dev.bri.polarbear.workout.PlanSegment
import dev.bri.polarbear.workout.SmartSettings
import dev.bri.polarbear.workout.WorkoutDraft
import dev.bri.polarbear.workout.WorkoutDraftStore
import dev.bri.polarbear.workout.WorkoutMode
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.advanceHeartRateStreak
import dev.bri.polarbear.workout.aerobicCapExtendNeeded
import dev.bri.polarbear.workout.aerobicCruiseCue
import dev.bri.polarbear.workout.CruiseCue
import dev.bri.polarbear.workout.fixedPhaseComplete
import dev.bri.polarbear.workout.isTimedShortInterval
import dev.bri.polarbear.workout.warmupCap
import dev.bri.polarbear.workout.boundedRoundAddition
import dev.bri.polarbear.workout.unstartedTailRounds
import dev.bri.polarbear.workout.isTimedAiWork
import dev.bri.polarbear.workout.isComparableTo
import dev.bri.polarbear.workout.recoveryBaselineMedian
import dev.bri.polarbear.workout.roundHeartRates
import dev.bri.polarbear.workout.RoundHeartRate
import dev.bri.polarbear.workout.aiEffectiveThresholdPct
import dev.bri.polarbear.workout.aiHardCapSeconds
import dev.bri.polarbear.workout.aiInitialTarget
import dev.bri.polarbear.workout.aiMinRecoverySeconds
import dev.bri.polarbear.workout.aiRecoveryAdjustLimit
import dev.bri.polarbear.workout.aiRecoveryCapFor
import dev.bri.polarbear.workout.aiScaledTarget
import dev.bri.polarbear.workout.aiTargetPctFor
import dev.bri.polarbear.workout.aiWorkAdjustLimit
import dev.bri.polarbear.workout.countCompletedRounds
import dev.bri.polarbear.workout.countFinishedPhases
import dev.bri.polarbear.workout.defaultZoneRanges
import dev.bri.polarbear.workout.flattenTemplate
import dev.bri.polarbear.workout.recoveryCapBounds
import dev.bri.polarbear.workout.smartTargetSeconds
import dev.bri.polarbear.workout.templateSummaryLine
import dev.bri.polarbear.workout.templateTotalRounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

enum class ZoneStatus { IN_ZONE, TOO_LOW, TOO_HIGH, UNKNOWN }

/** What a phase means for heart-rate reminders; derived from its zone and position in the plan. */
private enum class PhaseRole { WARMUP, AEROBIC, HARD, RECOVERY, COOLDOWN }

/** Extra seconds on top of the aerobic template duration for AI/smart follow (before AI adds more). */
private const val AEROBIC_AI_BASE_EXTRA_SECONDS = 60
/** First aerobic AI check after 5:00 (heart rate settles), then every 10:00. */
private const val AEROBIC_FIRST_CHECK_SECONDS = 300
private const val AEROBIC_CHECK_INTERVAL_SECONDS = 600
/** Near the cap AI gets a final check 60 s before time runs out. */
private const val AEROBIC_CAP_CHECK_LEAD_SECONDS = 60
/** Extra time appended when the user chooses 继续锻炼 after the plan has finished. */
private const val CONTINUE_AEROBIC_SECONDS = 300
private const val CONTINUE_EASY_SECONDS = 300

/** How long to wait before nagging about an out-of-zone reading, and what to say. */
private data class ZoneRule(val graceSeconds: Int, val text: String)

/** AI follow checkpoints (per-phase bit mask), shared by the engine and the status-strip hint. */
private const val CP_80 = 1
private const val CP_TARGET = 2
private const val CP_CAP = 4
/** Hard phase: elapsed has reached the target seconds but the effective time has not. */
private const val CP_LAG = 8
private const val CP_REC20 = 1
private const val CP_REC_CAP = 2

/**
 * What the AI status strip shows before the next checkpoint has been answered: which checkpoint
 * comes next in the current phase and how far away it is.
 */
fun nextAiCheckpointHint(s: WorkoutState.Active): String? {
    val phase = s.current
    val mask = s.aiCpMask
    return when (phase.zone) {
        ZoneSlot.EASY -> Loc.tr("进入高强度后开始检查")
        ZoneSlot.AEROBIC -> {
            if (s.fixedAerobic) return Loc.tr("固定时长 · 本地心率巡航")
            val target = s.aiTargetSeconds.coerceAtLeast(1)
            val cap = s.aerobicCapNow
            when {
                s.aerobicWalkRemaining > 0 -> Loc.tr("步行恢复中（{0}）", formatMinSec(s.aerobicWalkRemaining))
                s.aiAerobicOffer != null && s.effectiveSeconds < target -> Loc.tr("等待你选择继续或结束")
                s.phaseElapsedSeconds >= cap && s.effectiveSeconds < target -> Loc.tr("已到最长 · 等你选择继续或结束")
                mask and CP_TARGET == 0 -> if (s.effectiveSeconds >= target) {
                    Loc.tr("到达目标（即将检查）")
                } else {
                    Loc.tr("到达目标（有效还差 {0}）", formatMinSec(target - s.effectiveSeconds))
                }
                mask and CP_CAP == 0 -> {
                    val left = (cap - AEROBIC_CAP_CHECK_LEAD_SECONDS - s.phaseElapsedSeconds).coerceAtLeast(0)
                    if (left > 0) Loc.tr("临近上限（{0} 后）", formatMinSec(left)) else Loc.tr("临近上限（即将检查）")
                }
                else -> Loc.tr("等待下次检查")
            }
        }
        ZoneSlot.HARD -> {
            if (s.timedShortInterval) return Loc.tr("短间歇 · 按模板时间切段")
            val target = s.aiTargetSeconds.coerceAtLeast(1)
            val cap = s.hardCapSeconds
            when {
                mask and CP_TARGET == 0 -> if (s.effectiveSeconds >= target) {
                    Loc.tr("到达目标（即将检查）")
                } else {
                    Loc.tr("到达目标（有效还差 {0}）", formatMinSec(target - s.effectiveSeconds))
                }
                mask and CP_LAG == 0 -> {
                    val left = (target - s.phaseElapsedSeconds).coerceAtLeast(0)
                    if (left > 0) Loc.tr("到目标用时（{0} 后）", formatMinSec(left)) else Loc.tr("到目标用时（即将检查）")
                }
                mask and CP_CAP == 0 -> {
                    val left = (cap - 15 - s.phaseElapsedSeconds).coerceAtLeast(0)
                    if (left > 0) Loc.tr("临近单段最长（{0} 后）", formatMinSec(left)) else Loc.tr("临近单段最长（即将检查）")
                }
                else -> Loc.tr("本轮等待结束")
            }
        }
        ZoneSlot.RECOVERY -> {
            val cap = s.aiTargetSeconds.coerceAtLeast(1)
            val firstAt = minOf(60, cap / 2)
            when {
                cap > 25 && mask and CP_REC20 == 0 -> {
                    val left = (firstAt - s.phaseElapsedSeconds).coerceAtLeast(0)
                    if (left > 0) Loc.tr("进入恢复 {0}（{1} 后）", formatMinSec(firstAt), formatMinSec(left)) else Loc.tr("进入恢复 {0}（即将检查）", formatMinSec(firstAt))
                }
                mask and CP_REC_CAP == 0 -> {
                    val left = (cap - 15 - s.phaseElapsedSeconds).coerceAtLeast(0)
                    if (left > 0) Loc.tr("临近恢复上限（{0} 后）", formatMinSec(left)) else Loc.tr("临近恢复上限（即将检查）")
                }
                else -> Loc.tr("等待恢复结束")
            }
        }
    }
}

/** Latest AI-follow judgement shown on the workout screen. */
data class AiDecisionUi(
    /** "hard" or "recovery". */
    val zone: String,
    val rounds: Int,
    /** Round index inside the repeat block (0 when unknown). */
    val round: Int = 0,
    /** Short label, e.g. "追加 15 秒". */
    val label: String,
    val headline: String,
    val say: String,
    /** "AI" or "LOCAL". */
    val source: String,
    val latencyMs: Long,
    val checkpointLabel: String,
    /** Wall-clock time when the decision was applied (shown in the message box and log). */
    val atMillis: Long = 0L,
    /** Why the local rule took over when source == "LOCAL"; null for normal AI answers. */
    val reason: String? = null,
)

/** One entry in the AI coach conversation: chat message, checkpoint card or system note. */
data class AiChatItem(
    val id: Long,
    /** "user" | "ai" | "note". For "ai", [source] says AI or LOCAL. */
    val role: String,
    val text: String,
    val atMillis: Long,
    /** "user" | "chat" | "checkpoint" | "proactive". */
    val kind: String = "chat",
    /** "AI" | "LOCAL" | null. */
    val source: String? = null,
    /** Short action label, e.g. "已执行 · 3 项" / "建议 · 等你确认" / "追加 15 秒". */
    val label: String = "",
    /** Bold headline for checkpoint cards. */
    val headline: String = "",
    /** Spoken line, used to show 正在播报 / 已播报. */
    val say: String = "",
    val latencyMs: Long = 0L,
    val reason: String? = null,
    val checkpointLabel: String? = null,
    val zone: String = "",
    val round: Int = 0,
    val rounds: Int = 0,
    /** Lines describing applied / proposed changes. */
    val execLines: List<String> = emptyList(),
    /** Proposal waiting for confirmation (shows the two buttons). */
    val pending: Boolean = false,
    /** Offer to end the workout (shows [结束并保存]). */
    val endOffer: Boolean = false,
) {
    val execPending: Boolean get() = pending
    val hasDecision: Boolean get() = role == "ai"
}

data class LiveRoundAdjustment(val title: String, val detail: String, val blocked: Boolean, val blockId: Long?)

/** Aerobic checkpoint proposal that waits for the user to choose continue/extend or finish. */
data class AerobicOffer(
    val chatId: Long,
    val checkpoint: String,
    val phaseIndex: Int,
    val epoch: Int,
    val planRev: Int,
    val source: String,
    /** True when the AI (or local rule) recommends extending; otherwise it recommends finishing. */
    val recommendExtend: Boolean,
    /** Seconds the cap would increase by if the user chooses to continue; 0 when unavailable. */
    val extendSec: Int,
    val addTargetSec: Int,
    val oldTargetSec: Int,
    val newTargetSec: Int,
    val oldCapSec: Int,
    val newCapSec: Int,
    val newTargetPct: Int,
    val templateSec: Int,
    val headline: String,
    val say: String,
    val reason: String?,
    val latencyMs: Long,
    val atMillis: Long,
    /** Effective seconds accumulated when the offer was created (used for "还差" wording). */
    val effectiveSec: Int = 0,
    /**
     * Cap-only offer (the hard cap was reached before the effective target): choosing "continue"
     * only raises the cap and keeps the effective target unchanged, so the configured target
     * percentage stays meaningful.
     */
    val capOnly: Boolean = false,
) {
    val canExtend: Boolean get() = extendSec >= AI_AEROBIC_EXTEND_MIN_SECONDS
    /** Effective seconds still missing to the target when the offer was created. */
    val remainingSec: Int get() = (oldTargetSec - effectiveSec).coerceAtLeast(0)
}

sealed class WorkoutState {
    data object Loading : WorkoutState()

    data class Active(
        val templateName: String,
        val templateSummary: String,
        val plan: List<PlanPhase>,
        /** Workout timeline: actual length for finished phases, planned length for the rest. */
        val segments: List<PlanSegment>,
        /** Zone percentage snapshot captured when the workout started. */
        val zones: List<ZoneRange>,
        val totalDurationSeconds: Int,
        val currentIndex: Int,
        val remainingSeconds: Int,
        val elapsedSeconds: Int,
        val phaseElapsedSeconds: Int,
        val currentBpm: Int?,
        /** True when the current BPM comes from a fresh HR packet credited to this second. */
        val hrFresh: Boolean = false,
        val maxHr: Int,
        val zoneStatus: ZoneStatus,
        val outOfZoneSignaled: Boolean,
        val isPaused: Boolean,
        val samples: List<HrPoint>,
        // Smart-mode snapshot and live progress (ignored in standard mode)
        val mode: WorkoutMode = WorkoutMode.STANDARD,
        val smart: SmartSettings = SmartSettings(),
        val effectiveSeconds: Int = 0,
        val hardPeakBpm: Int? = null,
        val lastHardPeakBpm: Int? = null,
        val recoveryStableSeconds: Int = 0,
        val recoveryMet: Boolean = false,
        // AI follow snapshot and live progress (ignored in standard / smart modes)
        val aiFollow: AiFollowSettings = AiFollowSettings.DEFAULT,
        /** Current hard-phase target (effective seconds) or recovery cap (seconds). */
        val aiTargetSeconds: Int = 0,
        /** Target / cap at phase start, before any AI adjustment in this phase. */
        val aiInitialSeconds: Int = 0,
        /** Net adjustment applied in this phase (target - initial). */
        val aiAdjustSeconds: Int = 0,
        /** "AI" or "LOCAL" when an adjustment was applied in this phase. */
        val aiSource: String? = null,
        val aiDecision: AiDecisionUi? = null,
        val aiThinking: Boolean = false,
        val aiPendingCheckpoint: String? = null,
        val aiCpMask: Int = 0,
        val aiExtendCount: Int = 0,
        val aiPeakHighSeconds: Int = 0,
        val aiSafetyTriggered: Boolean = false,
        /** AI is switched on and an API key is configured (otherwise local rules only). */
        val aiReady: Boolean = false,
        /** Result of the latest real checkpoint request: null = none yet, true = AI answered. */
        val aiOnline: Boolean? = null,
        val aiOfflineReason: String? = null,
        val aiLatencyMs: Long = 0L,
        /** Every AI / local decision of this session, oldest first (shown in 消息记录). */
        val aiMessages: List<AiDecisionUi> = emptyList(),
        /** Total extra seconds AI has added to hard phases in this session. */
        val aiSessionAddedSeconds: Int = 0,
        /** Session-wide coach adjustments (later targets, intensity band, recovery, rounds). */
        val aiPolicy: AiPolicy = AiPolicy(),
        /** The AI coach conversation of this session, oldest first. */
        val aiChat: List<AiChatItem> = emptyList(),
        /** A chat / proactive request is in flight. */
        val aiChatBusy: Boolean = false,
        /** Replies arrived while the chat panel was closed. */
        val aiUnread: Int = 0,
        /** The coach suggested ending the workout; shows [结束并保存]. */
        val aiEndOffer: Boolean = false,
        /** Aerobic AI phase: current cap in seconds (template + AI extension + walk breaks). */
        val aerobicCapSeconds: Int = 0,
        /** Aerobic walk break in progress: seconds left / total length of the break. */
        val aerobicWalkRemaining: Int = 0,
        val aerobicWalkTotal: Int = 0,
        val aerobicGuidance: String? = null,
        val recoveryBaselineApplied: Boolean = false,
        val roundAdjustment: LiveRoundAdjustment? = null,
        /** Aerobic checkpoint waiting for the user to confirm extension or finish. */
        val aiAerobicOffer: AerobicOffer? = null,
        /** The planned workout is over: waiting for the user's 结束 / 继续锻炼 choice (never auto-saved). */
        val planEnded: Boolean = false,
        /** Label of what 继续锻炼 will add, e.g. 再来一轮（1:00 + 恢复 2:00）. */
        val planEndContinueText: String = "",
    ) : WorkoutState() {
        val current: PlanPhase get() = plan[currentIndex]
        val next: PlanPhase? get() = plan.getOrNull(currentIndex + 1)
        /** Zones actually in force: the hard ceiling may have been lowered by the coach. */
        val effectiveZones: List<ZoneRange>
            get() {
                val hardCap = if (current.zone == ZoneSlot.HARD) current.aiHrHighPct ?: aiPolicy.hrHighPct else aiPolicy.hrHighPct
                val aeroCap = aiPolicy.aerobicHighPct
                if (hardCap == null && aeroCap == null) return zones
                return zones.map {
                    when {
                        it.slot == ZoneSlot.HARD && hardCap != null -> it.copy(highPct = minOf(it.highPct, hardCap))
                        it.slot == ZoneSlot.AEROBIC && aeroCap != null -> it.copy(highPct = minOf(it.highPct, aeroCap))
                        else -> it
                    }
                }
            }
        val currentZoneRange: ZoneRange get() = effectiveZones.first { it.slot == current.zone }
        val isSmart: Boolean get() = mode == WorkoutMode.SMART
        val isAi: Boolean get() = mode == WorkoutMode.AI
        /** Smart or AI follow: both count effective seconds / allow early recovery exit. */
        val isAdaptive: Boolean get() = mode == WorkoutMode.SMART || mode == WorkoutMode.AI
        val hardThresholdPct: Int
            get() = when {
                isAi -> {
                    val base = aiEffectiveThresholdPct(current.durationSeconds, aiFollow, zones)
                    val low = current.aiHrLowPct ?: aiPolicy.hrLowPct
                    if (low != null) minOf(base, low) else base
                }
                isSmart -> smart.effectivePct(zones)
                else -> zones.first { it.slot == ZoneSlot.HARD }.lowPct
            }
        val effectiveThresholdPct: Int
            get() = if (isAdaptive && current.zone == ZoneSlot.HARD) hardThresholdPct else currentZoneRange.lowPct
        val bpmLow: Int get() = HrMath.bpm(maxHr, effectiveThresholdPct)
        val bpmHigh: Int get() = HrMath.bpm(maxHr, currentZoneRange.highPct)
        val fixedAerobic: Boolean get() = isAi && current.zone == ZoneSlot.AEROBIC && aiFollow.aerobicFixedDuration
        val timedShortInterval: Boolean get() = isAi && isTimedShortInterval(current)
        val dynamicWarmup: Boolean get() = isAi && aiFollow.dynamicWarmup && currentIndex == 0 &&
            current.zone == ZoneSlot.EASY && plan.drop(1).any { it.zone == ZoneSlot.HARD || it.zone == ZoneSlot.AEROBIC }
        val recordedAiTarget: Int get() = if (isAi && !fixedAerobic && !timedShortInterval && current.zone != ZoneSlot.EASY) aiTargetSeconds else 0
        /** Aerobic phase cap in force: smart = template + setting; AI = tracked in state. */
        val aerobicCapNow: Int
            get() = when {
                current.zone != ZoneSlot.AEROBIC -> current.durationSeconds
                isAi -> aerobicCapSeconds.coerceAtLeast(aiTargetSeconds)
                isSmart -> current.durationSeconds + smart.maxExtendSeconds
                else -> current.durationSeconds
            }
        val targetEffectiveSeconds: Int
            get() = when {
                isAi && current.zone == ZoneSlot.HARD -> aiTargetSeconds.coerceAtLeast(1)
                isAi && current.zone == ZoneSlot.RECOVERY -> aiTargetSeconds.coerceAtLeast(1)
                isAi && current.zone == ZoneSlot.AEROBIC -> aiTargetSeconds.coerceAtLeast(1)
                isSmart && current.zone == ZoneSlot.HARD ->
                    smartTargetSeconds(current.durationSeconds, smart.targetPct)
                isSmart && current.zone == ZoneSlot.AEROBIC ->
                    smartTargetSeconds(current.durationSeconds, smart.targetPct)
                else -> current.durationSeconds
            }
        val hardCapSeconds: Int
            get() = if (isAdaptive && current.zone == ZoneSlot.HARD && !timedShortInterval) {
                if (isAi) aiHardCapSeconds(current.durationSeconds, aiFollow)
                else current.durationSeconds + smart.maxExtendSeconds
            } else {
                current.durationSeconds
            }
        val recoveryStableTargetSeconds: Int
            get() = if (isAi) AI_RECOVERY_STABLE_SECONDS else smart.recoveryStableSeconds
        val recoveryEarlyExitAllowed: Boolean
            get() = if (isAi) true else smart.recoveryEarlyExitEnabled
        val recoveryDrop: Int?
            get() = lastHardPeakBpm?.let { peak -> currentBpm?.let { peak - it } }
    }

    data class Finished(val sessionId: Long) : WorkoutState()

    /** Saving the workout failed; the in-memory draft is kept so the user can retry or discard. */
    data class SaveFailed(
        val earlyExit: Boolean,
        val message: String,
    ) : WorkoutState()
}

class WorkoutExecutionViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PolarBearApp
    private val sessionRepo = app.sessionRepository
    private var recoveryHistory: List<List<RoundHeartRate>> = emptyList()
    private val settings = app.userSettings
    private val templateStore = app.templateStore

    private val _state = MutableStateFlow<WorkoutState>(WorkoutState.Loading)
    val state: StateFlow<WorkoutState> = _state.asStateFlow()

    private var plan: List<PlanPhase> = emptyList()
    private var zonesUsed: List<ZoneRange> = defaultZoneRanges()
    private var maxHrUsed = 180
    private var modeUsed = WorkoutMode.STANDARD
    private var smartUsed = SmartSettings()
    private var aiFollowUsed = AiFollowSettings.DEFAULT
    private var aiEpoch = 0
    private var aiReady = false
    /** Index of the last hard phase in the plan (no AI extension there). */
    private var lastHardIndex = -1
    private var pendingRecoveryBonus = 0
    private val recentAiAdjustments = mutableListOf<String>()
    private var lastHrVoiceAt = 0L
    private var maxHrTest = false
    private var templateName = ""
    private var templateSummary = ""
    private var blockRoundsTotal = 0
    private var highPlannedSeconds = 0
    private var sessionStartedAt = 0L
    /** Template hard-phase seconds of the original template (150 % ceiling base). */
    private var plannedHardTemplateSeconds = 0
    /** Block rounds in the original template (50 % added-rounds base). */
    private var blockRoundsOriginal = 0
    private var aiPolicyUsed = AiPolicy()
    private var chatSeq = 0L
    /** Recent chat turns, oldest first: "user" / "ai" to text. */
    private val chatHistory = mutableListOf<Pair<String, String>>()
    private var chatPanelOpen = false
    private var lastProactivePhaseIndex = -1
    private var lastProactiveAt = 0L
    private val pendingChatActions = mutableMapOf<Long, PendingChatAction>()
    // Aerobic AI follow bookkeeping (per phase)
    private var aerobicNextPeriodicAt = AEROBIC_FIRST_CHECK_SECONDS
    private var aerobicWalksThisPhase = 0
    private var aerobicLastWalkAt = -100_000
    private var aerobicExtendCountThisPhase = 0
    private var aerobicSessionExtendedSeconds = 0

    private var timerJob: Job? = null
    private var notificationJob: Job? = null
    private var bleJob: Job? = null
    private var started = false
    private var isSaving = false
    private var lastSampleElapsed = -1
    private var lastZoneVoiceAt = 0L
    /** Monotonic timestamp of the newest HR packet received from the strap (0 = none). */
    private var lastBleReadingAt = 0L
    /** Newest packet timestamp already handled as a BLE state event (avoids duplicate events). */
    private var lastHandledReadingAt = 0L
    /** Newest packet timestamp already credited as one fresh 1 Hz second. */
    private var lastCreditedReadingAt = 0L
    /** Bumped whenever the plan/policy changes; in-flight AI requests and confirm cards bind to it. */
    private var planRevision = 0
    /** Last elapsed-second bucket written to the crash/interruption draft. */
    private var lastDraftBucket = -1

    private val recordedSamples = mutableListOf<HrPoint>()
    private val recordedRecords = mutableListOf<SessionPhaseRecord>()
    /** Actual hard caps captured at phase end, keyed by the recorded phase's sortOrder. */
    private val hardCapBySortOrder = mutableMapOf<Int, Int>()
    /** Cross-round evaluations already answered for this session (block + latest completed round). */
    private val crossRoundEvaluated = mutableSetOf<CrossRoundKey>()

    /** Loads the template and starts the workout (called once from the workout screen). */
    fun start(templateId: Long) {
        if (started) return
        val template = templateStore.get(templateId) ?: templateStore.current()
        val flat = flattenTemplate(template.items)
        if (flat.isEmpty()) return

        started = true
        app.workoutActive = true
        lastDraftBucket = -1
        WorkoutDraftStore.clear(app)
        plan = flat
        zonesUsed = settings.zones.value
        maxHrUsed = settings.maxHr
        maxHrTest = template.isMaxHrTest
        // A max-heart-rate test must not be gated by heart-rate zones: always fixed timing.
        modeUsed = if (maxHrTest) WorkoutMode.STANDARD else settings.workoutMode.value
        smartUsed = if (modeUsed == WorkoutMode.SMART) {
            settings.smartSettings.value.normalized(zonesUsed)
        } else {
            settings.smartSettings.value
        }
        aiFollowUsed = settings.aiFollowSettings.value.normalized(zonesUsed)
        aiReady = aiFollowUsed.aiEnabled && app.aiSettings.settings.value.hasKey
        aiEpoch = 0
        lastHardIndex = flat.indexOfLast { it.zone == ZoneSlot.HARD }
        pendingRecoveryBonus = 0
        recentAiAdjustments.clear()
        lastHrVoiceAt = 0L
        lastZoneVoiceAt = 0L
        lastBleReadingAt = 0L
        lastHandledReadingAt = 0L
        lastCreditedReadingAt = 0L
        planRevision = 0
        templateName = template.name
        templateSummary = templateSummaryLine(template.items).substringAfter(" · ", "")
        blockRoundsTotal = templateTotalRounds(template.items)
        blockRoundsOriginal = blockRoundsTotal
        aiPolicyUsed = AiPolicy()
        plannedHardTemplateSeconds = flat.filter { it.zone == ZoneSlot.HARD }.sumOf { it.durationSeconds }
        chatSeq = 0L
        chatHistory.clear()
        chatPanelOpen = false
        lastProactivePhaseIndex = -1
        lastProactiveAt = 0L
        pendingChatActions.clear()
        hardCapBySortOrder.clear()
        crossRoundEvaluated.clear()
        aerobicNextPeriodicAt = AEROBIC_FIRST_CHECK_SECONDS
        aerobicWalksThisPhase = 0
        aerobicLastWalkAt = -100_000
        aerobicExtendCountThisPhase = 0
        aerobicSessionExtendedSeconds = 0
        highPlannedSeconds = when (modeUsed) {
            WorkoutMode.SMART -> flat.filter { it.zone == ZoneSlot.HARD }
                .sumOf { smartTargetSeconds(it.durationSeconds, smartUsed.targetPct) }
            WorkoutMode.AI -> {
                var seenHard = false
                flat.filter { it.zone == ZoneSlot.HARD }.sumOf { phase ->
                    val target = aiInitialTarget(phase.durationSeconds, aiFollowUsed, isFirstHard = !seenHard)
                    seenHard = true
                    if (isTimedShortInterval(phase)) 0 else target
                }
            }
            else -> flat.filter { it.zone == ZoneSlot.HARD }.sumOf { it.durationSeconds }
        }
        sessionStartedAt = System.currentTimeMillis()
        recoveryHistory = emptyList()
        if (modeUsed == WorkoutMode.AI && flat.any { it.zone == ZoneSlot.HARD }) {
            val name = templateName
            val summary = templateSummary
            val time = sessionStartedAt
            val max = maxHrUsed
            viewModelScope.launch {
                recoveryHistory = withContext(Dispatchers.Default) {
                    try {
                        sessionRepo.recentComparable(name, summary, time)
                            .filter { it.session.mode == "AI" && it.session.maxHrUsed == max }
                            .map(::roundHeartRates)
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }
        }

        val first = plan.first()
        val firstIsFirstHard = first.zone == ZoneSlot.HARD
        val firstTarget = initialPhaseTarget(first, firstIsFirstHard)
        val firstRemaining = when {
            modeUsed == WorkoutMode.SMART && first.zone == ZoneSlot.HARD ->
                smartTargetSeconds(first.durationSeconds, smartUsed.targetPct)
            modeUsed == WorkoutMode.SMART && first.zone == ZoneSlot.AEROBIC ->
                smartTargetSeconds(first.durationSeconds, smartUsed.targetPct)
            modeUsed == WorkoutMode.AI -> firstTarget
            else -> first.durationSeconds
        }
        _state.value = WorkoutState.Active(
            templateName = templateName,
            templateSummary = templateSummary,
            plan = plan,
            segments = buildSegments(),
            zones = zonesUsed,
            totalDurationSeconds = plan.sumOf { it.durationSeconds },
            currentIndex = 0,
            remainingSeconds = firstRemaining,
            elapsedSeconds = 0,
            phaseElapsedSeconds = 0,
            currentBpm = null,
            maxHr = maxHrUsed,
            zoneStatus = ZoneStatus.UNKNOWN,
            outOfZoneSignaled = false,
            isPaused = false,
            samples = emptyList(),
            mode = modeUsed,
            smart = smartUsed,
            aiFollow = aiFollowUsed,
            aiTargetSeconds = firstTarget,
            aiInitialSeconds = firstTarget,
            aerobicCapSeconds = if (modeUsed == WorkoutMode.AI && first.zone == ZoneSlot.AEROBIC) {
                first.durationSeconds + if (aiFollowUsed.aerobicFixedDuration) 0 else AEROBIC_AI_BASE_EXTRA_SECONDS
            } else 0,
            aiReady = aiReady,
            aiOnline = null,
            aiOfflineReason = null,
            aiLatencyMs = 0L,
            aiMessages = emptyList(),
            aiSessionAddedSeconds = 0,
        )
        WorkoutForegroundService.start(app)
        startTimer()
        startStatusBar()
        // Heart-rate input is owned by the session, not by WorkoutScreen: the timer must keep
        // receiving fresh BLE packets while the UI is in the background or recreated.
        bleJob?.cancel()
        bleJob = viewModelScope.launch {
            app.bleManager.state.collect { onBleStateChange(it) }
        }
        val firstCueTarget = when {
            modeUsed == WorkoutMode.SMART && (first.zone == ZoneSlot.HARD || first.zone == ZoneSlot.AEROBIC) ->
                smartTargetSeconds(first.durationSeconds, smartUsed.targetPct)
            modeUsed == WorkoutMode.AI && !isTimedShortInterval(first) && (first.zone == ZoneSlot.HARD || first.zone == ZoneSlot.AEROBIC) -> firstTarget
            else -> null
        }
        app.voiceCoach.announce(
            phaseCue(
                first,
                isFirst = true,
                previous = null,
                targetSecondsOverride = firstCueTarget,
            )
        )
    }

    /** 200 % of the original template's hard time: the ceiling for AI-added hard work. */
    private fun hardTimeCapTotal(): Int = plannedHardTemplateSeconds * AI_TOTAL_HARD_WORK_PCT / 100

    /** Seconds of hard work still available under the session ceiling (extends + extra rounds). */
    private fun hardBudgetRemainingFor(s: WorkoutState.Active): Int {
        val hardInPlan = s.plan.filter { it.zone == ZoneSlot.HARD }.sumOf { it.durationSeconds }
        return (hardTimeCapTotal() - hardInPlan - s.aiSessionAddedSeconds).coerceAtLeast(0)
    }

    /** Target / cap a phase starts with before any AI adjustment. */
    private fun initialPhaseTarget(phase: PlanPhase, isFirstHard: Boolean): Int = when {
        modeUsed == WorkoutMode.AI && isTimedShortInterval(phase) -> phase.durationSeconds
        modeUsed == WorkoutMode.AI && phase.zone == ZoneSlot.HARD ->
            aiInitialTarget(phase.durationSeconds, aiFollowUsed, isFirstHard)
        modeUsed == WorkoutMode.AI && phase.zone == ZoneSlot.AEROBIC ->
            if (aiFollowUsed.aerobicFixedDuration) phase.durationSeconds else aerobicAiTarget(phase.durationSeconds, aiFollowUsed.targetPct)
        modeUsed == WorkoutMode.AI && phase.zone == ZoneSlot.RECOVERY -> phase.durationSeconds
        else -> phase.durationSeconds
    }

    /** Effective target for an AI-follow aerobic phase: targetPct of the template duration. */
    private fun aerobicAiTarget(durationSeconds: Int, targetPct: Int): Int =
        Math.round(durationSeconds.coerceAtLeast(1) * targetPct.coerceIn(60, 100) / 100.0).toInt().coerceAtLeast(1)

    private fun startStatusBar() {
        notificationJob?.cancel()
        notificationJob = viewModelScope.launch {
            _state.collect { s ->
                when (s) {
                    is WorkoutState.Active -> {
                        WorkoutNotifier.update(app, s)
                        maybePersistDraft(s)
                    }
                    is WorkoutState.Finished -> WorkoutNotifier.cancelAll(app)
                    else -> Unit
                }
            }
        }
    }

    private fun maybePersistDraft(s: WorkoutState.Active) {
        if (isSaving) return
        val bucket = s.elapsedSeconds / 15
        if (bucket != lastDraftBucket) {
            lastDraftBucket = bucket
            persistDraft(s)
        }
    }

    /**
     * Write a lightweight checkpoint of finished phases (plus the interrupted current phase) so
     * a process kill does not lose the session. Never stores the HR curve or API data.
     */
    private fun persistDraft(s: WorkoutState.Active) {
        if (isSaving || recordedRecords.isEmpty() && s.phaseElapsedSeconds <= 0) return
        val records = recordedRecords.toMutableList()
        if (s.phaseElapsedSeconds > 0) {
            records += newRecord(
                phase = s.current,
                status = "INTERRUPTED",
                actualSeconds = s.phaseElapsedSeconds,
                effectiveSeconds = s.effectiveSeconds,
                aiTarget = s.recordedAiTarget,
                aiAdjust = if (s.isAi) s.aiAdjustSeconds else 0,
                aiSource = if (s.isAi) s.aiSource else null,
                peak = if (s.isAi) {
                    (if (s.current.zone == ZoneSlot.HARD) s.hardPeakBpm else s.lastHardPeakBpm)
                } else {
                    null
                },
                zoneLowPct = s.effectiveThresholdPct,
                zoneHighPct = s.currentZoneRange.highPct,
            )
        }
        val isSmart = modeUsed == WorkoutMode.SMART
        val isAdaptive = isSmart || modeUsed == WorkoutMode.AI
        val highInZone = if (isAdaptive) {
            recordedRecords.filter { it.zoneKey == ZoneSlot.HARD.key && !(s.isAi && it.isTimedAiWork()) }.sumOf { it.effectiveSeconds } +
                if (s.current.zone == ZoneSlot.HARD && !s.timedShortInterval) s.effectiveSeconds else 0
        } else {
            0
        }
        val policyHrHigh = aiPolicyUsed.hrHighPct
        val policyAerobicHigh = aiPolicyUsed.aerobicHighPct
        val zones = zonesUsed.mapIndexed { index, z ->
            val high = when {
                z.slot == ZoneSlot.HARD && policyHrHigh != null -> minOf(z.highPct, policyHrHigh)
                z.slot == ZoneSlot.AEROBIC && policyAerobicHigh != null -> minOf(z.highPct, policyAerobicHigh)
                else -> z.highPct
            }
            ZoneSnapshot(
                sessionId = 0,
                name = z.slot.key,
                colorArgb = z.slot.bandColor.toArgb(),
                bpmMin = HrMath.bpm(maxHrUsed, z.lowPct),
                bpmMax = HrMath.bpm(maxHrUsed, high),
                sortOrder = index,
                lowPct = z.lowPct,
                highPct = high,
            )
        }
        val draft = WorkoutDraft(
            templateName = templateName,
            templateSummary = if (modeUsed == WorkoutMode.AI) aiAdjustedSummary(templateSummary) else templateSummary,
            mode = modeUsed.name,
            startedAt = sessionStartedAt,
            updatedAt = System.currentTimeMillis(),
            maxHrUsed = maxHrUsed,
            blockRoundsTotal = blockRoundsTotal,
            completedRounds = countCompletedRounds(plan, recordedRecords),
            totalPhasesPlanned = plan.size,
            highPlannedSeconds = highPlannedSeconds,
            highInZoneSeconds = highInZone,
            smartTargetPct = if (isAdaptive) (if (modeUsed == WorkoutMode.AI) aiFollowUsed.targetPct else smartUsed.targetPct) else 0,
            smartThresholdPct = if (isAdaptive) {
                if (modeUsed == WorkoutMode.AI) aiFollowUsed.effectivePct(zonesUsed) else smartUsed.effectivePct(zonesUsed)
            } else {
                0
            },
            records = records,
            zones = zones,
        )
        runCatching { WorkoutDraftStore.save(app, draft) }
    }

    /**
     * True while the newest HR packet is recent enough to represent the present moment.
     * A GATT link that stays connected without notifications becomes stale after this window.
     */
    private fun isHrFresh(now: Long): Boolean =
        lastBleReadingAt > 0L && now - lastBleReadingAt in 0..HR_FRESH_WINDOW_MS

    /**
     * One 1 Hz timer second may use the latest HR packet only once: a packet that arrived
     * after the previous credited packet counts, while catch-up seconds after a stall all
     * see the same packet and only the first one is credited. Same-value new packets still
     * work because every packet carries a new monotonic timestamp.
     */
    private fun creditFreshSecond(now: Long, currentBpm: Int?): Boolean {
        if (currentBpm == null) return false
        if (!isHrFresh(now)) return false
        if (lastBleReadingAt <= lastCreditedReadingAt) return false
        lastCreditedReadingAt = lastBleReadingAt
        return true
    }

    private fun markHrLost(active: WorkoutState.Active): WorkoutState.Active = active.copy(
        currentBpm = null,
        hrFresh = false,
        zoneStatus = ZoneStatus.UNKNOWN,
        outOfZoneSignaled = false,
        recoveryStableSeconds = if (active.isAdaptive) 0 else active.recoveryStableSeconds,
        recoveryMet = if (active.isAdaptive) false else active.recoveryMet,
        aiPeakHighSeconds = 0,
    )

    /** Session-level BLE input collector: updates heart rate, zone status and standard samples. */
    fun onBleStateChange(bleState: BleUiState) {
        if (isSaving) return
        val previous = _state.value as? WorkoutState.Active ?: return
        val connected = bleState as? BleUiState.Connected
        val bpm = connected?.bpm
        val readingAt = connected?.lastReadingAt ?: 0L
        if (bpm == null || readingAt <= 0L) {
            lastBleReadingAt = 0L
            lastHandledReadingAt = 0L
            _state.value = markHrLost(previous)
            return
        }
        // Battery reads and duplicate states keep the same lastReadingAt: not a new sample.
        if (readingAt <= lastHandledReadingAt) return
        val previousReadingAt = lastBleReadingAt
        lastHandledReadingAt = readingAt
        lastBleReadingAt = readingAt
        val now = SystemClock.elapsedRealtime()
        if (!isHrFresh(now)) {
            _state.value = markHrLost(previous)
            return
        }
        // A packet may arrive after the last reading expired but before the timer observed it.
        val active = if (previousReadingAt > 0L && readingAt - previousReadingAt > HR_FRESH_WINDOW_MS) {
            markHrLost(previous)
        } else {
            previous
        }

        // Standard mode keeps the original sampling (on each distinct BLE update); adaptive modes
        // are sampled at 1 Hz by the timer so effective seconds and the chart are complete.
        var samples = active.samples
        if (!active.isAdaptive && !active.isPaused && active.elapsedSeconds > lastSampleElapsed) {
            recordedSamples += HrPoint(active.elapsedSeconds, bpm)
            lastSampleElapsed = active.elapsedSeconds
            samples = recordedSamples.takeLast(MAX_LIVE_SAMPLES)
        }

        val status = if (active.isAdaptive) {
            adaptiveCompliance(bpm, active.current.zone, active.maxHr, active.effectiveZones, active.effectiveThresholdPct)
        } else {
            compliance(bpm, active.current.zone, maxHrUsed, zonesUsed)
        }
        val peak = if (active.isAdaptive && active.current.zone == ZoneSlot.HARD) {
            active.hardPeakBpm?.let { maxOf(it, bpm) } ?: bpm
        } else {
            active.hardPeakBpm
        }
        val recoveryMet = if (active.isAdaptive && active.current.zone == ZoneSlot.RECOVERY) {
            recoveryConditionMet(
                bpm,
                active.lastHardPeakBpm,
                if (active.isAi) AI_RECOVERY_DROP_BPM else active.smart.recoveryDropBpm,
                active.maxHr,
                active.zones,
            )
        } else {
            active.recoveryMet
        }

        // Break the streak on a non-qualifying packet even if another packet arrives before the next tick.
        val withReading = active.copy(
            currentBpm = bpm,
            hrFresh = true,
            zoneStatus = status,
            samples = samples,
            hardPeakBpm = peak,
            recoveryMet = recoveryMet,
            recoveryStableSeconds = if (recoveryMet) active.recoveryStableSeconds else 0,
            aiPeakHighSeconds = if (isSafetyHigh(bpm, active.maxHr, safetyPeakPct(active.zones))) active.aiPeakHighSeconds else 0,
        )
        if (status == ZoneStatus.IN_ZONE) {
            _state.value = withReading.copy(outOfZoneSignaled = false)
            return
        }

        // Grace depends on the phase role and on the direction of the miss: ramp-up at the
        // start of a phase / warm-up / recovery is not nagged; once over, the episode is
        // signalled once (sound, vibration, notification and voice all share this rule).
        val rule = if (maxHrTest || (active.isAi && active.current.zone == ZoneSlot.AEROBIC) ||
            (status == ZoneStatus.TOO_LOW && (active.timedShortInterval || active.dynamicWarmup))) {
            null // Short intervals and warm-up do not ask the user to chase heart rate.
        } else {
            zoneRule(
                plan = active.plan,
                index = active.currentIndex,
                status = status,
                isSmart = active.isSmart,
                smart = active.smart,
                isAdaptiveMode = active.isAi,
            )
        }
        val shouldSignal = rule != null && active.phaseElapsedSeconds >= rule.graceSeconds && !active.outOfZoneSignaled
        if (shouldSignal) {
            triggerOutOfZoneFeedback()
            WorkoutNotifier.outOfZone(app, status, active.bpmLow, active.bpmHigh)
            if (!active.isPaused && now - lastZoneVoiceAt >= ZONE_VOICE_COOLDOWN_MS) {
                app.voiceCoach.announce(rule!!.text)
                lastZoneVoiceAt = now
            }
        }
        _state.value = withReading.copy(outOfZoneSignaled = active.outOfZoneSignaled || shouldSignal)
    }

    /** Invalidate in-flight checkpoint answers and pending confirm cards tied to the old state. */
    private fun invalidateAiWork() {
        aiEpoch += 1
        val s = _state.value as? WorkoutState.Active ?: return
        val pendingId = s.aiPendingCheckpoint
        var mask = if (pendingId != null) s.aiCpMask and checkpointBit(pendingId).inv() else s.aiCpMask
        if (s.aiAerobicOffer?.checkpoint == "aerobic_target") mask = mask and CP_TARGET.inv()
        val cleared = if (s.aiAerobicOffer != null) expireAerobicOffer(s, Loc.tr("训练状态已变化，这次选择已失效")) else s
        _state.value = cleared.copy(
            aiThinking = false,
            aiPendingCheckpoint = null,
            aiCpMask = mask,
            aiChat = expirePendingCards(cleared.aiChat),
        )
    }

    private fun expirePendingCards(cards: List<AiChatItem>): List<AiChatItem> =
        if (cards.none { it.pending }) cards else cards.map {
            if (it.pending) it.copy(
                pending = false,
                label = Loc.tr("已失效"),
                execLines = listOf(Loc.tr("训练状态已变化，请重新让教练调整")),
                say = "",
            ) else it
        }

    fun pause() = pauseWithMessage(Loc.tr("已暂停"))

    private fun pauseWithMessage(message: String) {
        if (isSaving) return
        val active = _state.value as? WorkoutState.Active ?: return
        if (active.isPaused) return
        // A paused workout must not accept a delayed checkpoint or a confirmation card that
        // was created before the pause.
        pendingChatActions.clear()
        aiEpoch += 1
        val pendingId = active.aiPendingCheckpoint
        var mask = if (pendingId != null) active.aiCpMask and checkpointBit(pendingId).inv() else active.aiCpMask
        if (active.aiAerobicOffer?.checkpoint == "aerobic_target") mask = mask and CP_TARGET.inv()
        val cleared = if (active.aiAerobicOffer != null) {
            expireAerobicOffer(active, Loc.tr("训练已暂停，恢复后会重新判断"))
        } else active
        val paused = cleared.copy(
            isPaused = true,
            recoveryStableSeconds = 0,
            aiPeakHighSeconds = 0,
            aiThinking = false,
            aiPendingCheckpoint = null,
            aiCpMask = mask,
            aiChatBusy = false,
            aiChat = expirePendingCards(cleared.aiChat),
        )
        _state.value = paused
        persistDraft(paused)
        app.voiceCoach.announce(message)
    }

    fun resume() {
        val active = _state.value as? WorkoutState.Active ?: return
        if (!active.isPaused) return
        if (active.dynamicWarmup && active.phaseElapsedSeconds >= warmupCap(active.current.durationSeconds)) {
            if (active.hrFresh && active.zoneStatus == ZoneStatus.TOO_HIGH) {
                app.voiceCoach.announce(Loc.tr("心率仍偏高，先保持暂停"))
                return
            }
            finishCurrentPhase(active.copy(isPaused = false), "COMPLETED", active.phaseElapsedSeconds)
            return
        }
        _state.value = active.copy(isPaused = false)
        app.voiceCoach.announce(Loc.tr("继续，还剩 {0}", spokenDuration(active.remainingSeconds)))
    }

    /** Quick mute / unmute from the workout screen; the choice is kept for the next workout. */
    fun setVoiceEnabled(enabled: Boolean) {
        settings.setVoiceEnabled(enabled)
        if (!enabled) app.voiceCoach.stop()
    }

    fun skipPhase() {
        if (isSaving) return
        val active = _state.value as? WorkoutState.Active ?: return
        pendingChatActions.clear()
        aiEpoch += 1
        finishCurrentPhase(
            active.copy(
                aiPendingCheckpoint = null,
                aiThinking = false,
                aiChatBusy = false,
                aiChat = expirePendingCards(active.aiChat),
            ),
            status = "SKIPPED",
            actualSeconds = active.phaseElapsedSeconds,
            effectiveSeconds = active.effectiveSeconds,
        )
    }

    /** User pressed 结束: save what has been done so far as an early exit. */
    fun end() {
        if (isSaving) return
        aiEpoch += 1
        pendingChatActions.clear()
        val active = _state.value as? WorkoutState.Active ?: return
        recordedRecords += newRecord(
            phase = active.current,
            status = "SKIPPED",
            actualSeconds = active.phaseElapsedSeconds,
            effectiveSeconds = active.effectiveSeconds,
            aiTarget = active.recordedAiTarget,
            aiAdjust = active.aiAdjustSeconds.takeIf { active.isAi } ?: 0,
            aiSource = active.aiSource.takeIf { active.isAi },
            peak = (if (active.current.zone == ZoneSlot.HARD) active.hardPeakBpm else active.lastHardPeakBpm)
                .takeIf { active.isAi },
            zoneLowPct = active.effectiveThresholdPct,
            zoneHighPct = active.currentZoneRange.highPct,
        )
        completeSession(earlyExit = true)
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            var lastTick = SystemClock.elapsedRealtime()
            var carryMs = 0L
            while (isActive) {
                delay(200)
                val active = _state.value as? WorkoutState.Active ?: break
                val now = SystemClock.elapsedRealtime()
                if (active.isPaused || active.planEnded) {
                    lastTick = now
                    carryMs = 0L
                    continue
                }
                carryMs += now - lastTick
                lastTick = now
                val seconds = (carryMs / 1_000L).toInt()
                if (seconds <= 0) continue
                carryMs %= 1_000L
                consumeSeconds(seconds)
            }
        }
    }

    private fun consumeSeconds(seconds: Int) {
        var left = seconds
        while (left > 0) {
            if (isSaving) return
            val s = _state.value as? WorkoutState.Active ?: return
            if (s.isPaused || s.planEnded) return
            if (s.isAdaptive) {
                advanceSmartSecond(s)
                left -= 1
                continue
            }
            if (left < s.remainingSeconds) {
                val remaining = s.remainingSeconds - left
                val phaseElapsed = s.current.durationSeconds - remaining
                _state.value = s.copy(
                    remainingSeconds = remaining,
                    phaseElapsedSeconds = phaseElapsed,
                    elapsedSeconds = completedActualSeconds() + phaseElapsed,
                )
                return
            }
            left -= s.remainingSeconds
            finishCurrentPhase(s, status = "COMPLETED", actualSeconds = s.current.durationSeconds)
        }
    }

    /** One 1 Hz step of a smart-mode workout (hard accumulation, recovery drop or fixed easy). */
    private fun advanceSmartSecond(s: WorkoutState.Active) {
        if (s.isAi) {
            advanceAiSecond(s)
            return
        }
        val now = SystemClock.elapsedRealtime()
        val hrFreshNow = isHrFresh(now)
        val fresh = creditFreshSecond(now, s.currentBpm)
        // Display / zone status keeps the still-fresh reading even if this timer second has no
        // new packet; only accumulation (effective / recovery / safety) requires a new packet.
        val bpm = if (hrFreshNow) s.currentBpm else null
        val base = if (hrFreshNow) {
            if (s.hrFresh) s else s.copy(hrFresh = true)
        } else {
            markHrLost(s)
        }
        val phase = base.current
        val actual = base.phaseElapsedSeconds + 1
        val elapsed = completedActualSeconds() + actual
        val samples = if (fresh && bpm != null && elapsed > lastSampleElapsed) {
            recordedSamples += HrPoint(elapsed, bpm)
            lastSampleElapsed = elapsed
            recordedSamples.takeLast(MAX_LIVE_SAMPLES)
        } else {
            base.samples
        }
        val status = smartCompliance(bpm, phase.zone, base.maxHr, base.zones, base.smart)
        val signaled = if (status == ZoneStatus.IN_ZONE) false else base.outOfZoneSignaled
        val s = base

        when (phase.zone) {
            ZoneSlot.EASY -> {
                val remaining = (phase.durationSeconds - actual).coerceAtLeast(0)
                val updated = s.copy(
                    phaseElapsedSeconds = actual,
                    elapsedSeconds = elapsed,
                    remainingSeconds = remaining,
                    zoneStatus = status,
                    outOfZoneSignaled = signaled,
                    samples = samples,
                )
                if (actual >= phase.durationSeconds) {
                    finishCurrentPhase(updated, status = "COMPLETED", actualSeconds = actual)
                } else {
                    _state.value = updated
                }
            }

            ZoneSlot.HARD -> {
                val target = smartTargetSeconds(phase.durationSeconds, s.smart.targetPct)
                val cap = phase.durationSeconds + s.smart.maxExtendSeconds
                val thresholdBpm = HrMath.bpm(s.maxHr, s.smart.effectivePct(s.zones))
                val peak = if (bpm != null) maxOf(s.hardPeakBpm ?: bpm, bpm) else s.hardPeakBpm
                val effective = s.effectiveSeconds + if (fresh && bpm != null && bpm >= thresholdBpm) 1 else 0
                val updated = s.copy(
                    phaseElapsedSeconds = actual,
                    elapsedSeconds = elapsed,
                    effectiveSeconds = effective,
                    hardPeakBpm = peak,
                    lastHardPeakBpm = peak ?: s.lastHardPeakBpm,
                    remainingSeconds = (target - effective).coerceAtLeast(0),
                    zoneStatus = status,
                    outOfZoneSignaled = signaled,
                    samples = samples,
                )
                when {
                    effective >= target -> finishCurrentPhase(
                        updated,
                        status = "COMPLETED",
                        actualSeconds = actual,
                        effectiveSeconds = effective,
                        prefix = Loc.tr("达标，"),
                    )
                    actual >= cap -> finishCurrentPhase(
                        updated,
                        status = "TIME_UP",
                        actualSeconds = actual,
                        effectiveSeconds = effective,
                        prefix = Loc.tr("时间到，"),
                    )
                    else -> _state.value = updated
                }
            }

            ZoneSlot.AEROBIC -> {
                val zr = s.effectiveZones.first { it.slot == ZoneSlot.AEROBIC }
                val lo = HrMath.bpm(s.maxHr, zr.lowPct)
                val hi = HrMath.bpm(s.maxHr, zr.highPct)
                val target = smartTargetSeconds(phase.durationSeconds, s.smart.targetPct)
                val cap = phase.durationSeconds + s.smart.maxExtendSeconds
                val inZone = bpm != null && bpm in lo..hi
                val effective = s.effectiveSeconds + if (fresh && inZone) 1 else 0
                val updated = s.copy(
                    phaseElapsedSeconds = actual,
                    elapsedSeconds = elapsed,
                    effectiveSeconds = effective,
                    remainingSeconds = (target - effective).coerceAtLeast(0),
                    zoneStatus = status,
                    outOfZoneSignaled = signaled,
                    samples = samples,
                )
                when {
                    effective >= target -> finishCurrentPhase(
                        updated,
                        status = "COMPLETED",
                        actualSeconds = actual,
                        effectiveSeconds = effective,
                        prefix = Loc.tr("达标，"),
                    )
                    actual >= cap -> finishCurrentPhase(
                        updated,
                        status = "TIME_UP",
                        actualSeconds = actual,
                        effectiveSeconds = effective,
                        prefix = Loc.tr("时间到，"),
                    )
                    else -> _state.value = updated
                }
            }

            ZoneSlot.RECOVERY -> {
                val met = recoveryConditionMet(bpm, s.lastHardPeakBpm, s.smart.recoveryDropBpm, s.maxHr, s.zones)
                val earlyAllowed = s.smart.recoveryEarlyExitEnabled && actual >= s.smart.minRecoverySeconds
                val stable = advanceHeartRateStreak(s.recoveryStableSeconds, earlyAllowed && met, fresh)
                val updated = s.copy(
                    phaseElapsedSeconds = actual,
                    elapsedSeconds = elapsed,
                    recoveryStableSeconds = stable,
                    recoveryMet = met,
                    remainingSeconds = (phase.durationSeconds - actual).coerceAtLeast(0),
                    zoneStatus = status,
                    outOfZoneSignaled = signaled,
                    samples = samples,
                )
                when {
                    s.smart.recoveryEarlyExitEnabled && stable >= s.smart.recoveryStableSeconds ->
                        finishCurrentPhase(
                            updated,
                            status = "COMPLETED",
                            actualSeconds = actual,
                            prefix = Loc.tr("恢复完成，"),
                        )
                    actual >= phase.durationSeconds ->
                        finishCurrentPhase(
                            updated,
                            status = "TIME_UP",
                            actualSeconds = actual,
                            prefix = Loc.tr("时间到，"),
                        )
                    else -> _state.value = updated
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // AI follow mode: checkpoints ask DeepSeek, local rules are the fallback
    // -----------------------------------------------------------------------

    private fun advanceAiSecond(s: WorkoutState.Active) {
        val now = SystemClock.elapsedRealtime()
        val hrFreshNow = isHrFresh(now)
        val fresh = creditFreshSecond(now, s.currentBpm)
        val bpm = if (hrFreshNow) s.currentBpm else null
        val s0 = if (hrFreshNow) {
            if (s.hrFresh) s else s.copy(hrFresh = true)
        } else {
            markHrLost(s)
        }
        val phase = s0.current
        val actual = s0.phaseElapsedSeconds + 1
        val elapsed = completedActualSeconds() + actual
        val samples = if (fresh && bpm != null && elapsed > lastSampleElapsed) {
            recordedSamples += HrPoint(elapsed, bpm)
            lastSampleElapsed = elapsed
            recordedSamples.takeLast(MAX_LIVE_SAMPLES)
        } else {
            s0.samples
        }
        val status = adaptiveCompliance(bpm, phase.zone, s0.maxHr, s0.effectiveZones, s0.effectiveThresholdPct)
        val signaled = if (status == ZoneStatus.IN_ZONE) false else s0.outOfZoneSignaled

        maybeSpeakHeartRate(s0, actual)

        when (phase.zone) {
            ZoneSlot.EASY -> {
                val planned = phase.durationSeconds
                val cap = if (s0.dynamicWarmup) warmupCap(planned) else planned
                val extend = s0.dynamicWarmup && actual >= planned && actual < cap && bpm != null && status != ZoneStatus.IN_ZONE
                val guidance = if (!s0.dynamicWarmup) null else when {
                    status == ZoneStatus.TOO_HIGH -> Loc.tr("热身心率偏高，先放慢")
                    extend -> Loc.tr("多热身一会儿，保持轻松，不用追心率")
                    status == ZoneStatus.IN_ZONE -> Loc.tr("已进入热身区，继续保持")
                    bpm == null -> Loc.tr("暂无心率，按模板时间热身")
                    else -> Loc.tr("按轻松节奏逐步热身")
                }
                val updated = s0.copy(
                    phaseElapsedSeconds = actual,
                    elapsedSeconds = elapsed,
                    remainingSeconds = ((if (extend) cap else planned) - actual).coerceAtLeast(0),
                    zoneStatus = status,
                    outOfZoneSignaled = signaled,
                    samples = samples,
                    aerobicGuidance = guidance,
                )
                if (actual == planned && extend) app.voiceCoach.announce(guidance.orEmpty())
                if (actual >= planned && !extend) {
                    val holdHigh = s0.dynamicWarmup && status == ZoneStatus.TOO_HIGH
                    if (holdHigh) {
                        _state.value = updated
                        pauseWithMessage(Loc.tr("热身时间已到，心率仍偏高。训练已暂停，放慢并确认后再继续。"))
                    } else finishCurrentPhase(updated, status = "COMPLETED", actualSeconds = actual)
                } else {
                    _state.value = updated
                }
            }

            ZoneSlot.HARD -> advanceAiHard(s0, actual, elapsed, bpm, fresh, status, signaled, samples)
            ZoneSlot.AEROBIC -> advanceAiAerobic(s0, actual, elapsed, bpm, fresh, status, signaled, samples)
            ZoneSlot.RECOVERY -> advanceAiRecovery(s0, actual, elapsed, bpm, fresh, status, signaled, samples)
        }
    }

    private fun advanceAiHard(
        s: WorkoutState.Active,
        actual: Int,
        elapsed: Int,
        bpm: Int?,
        fresh: Boolean,
        status: ZoneStatus,
        signaled: Boolean,
        samples: List<HrPoint>,
    ) {
        val target = s.aiTargetSeconds.coerceAtLeast(1)
        val cap = s.hardCapSeconds
        val thresholdBpm = s.bpmLow
        val peak = if (fresh && bpm != null) maxOf(s.hardPeakBpm ?: bpm, bpm) else s.hardPeakBpm
        val inZone = fresh && bpm != null && bpm >= thresholdBpm
        val effective = s.effectiveSeconds + if (inZone) 1 else 0
        // A short packet gap holds the streak, but only a new high reading can advance it.
        val safetyPct = safetyPeakPct(s.zones)
        val highPeakSec = advanceHeartRateStreak(s.aiPeakHighSeconds, isSafetyHigh(bpm, s.maxHr, safetyPct), fresh)
        val updated = s.copy(
            phaseElapsedSeconds = actual,
            elapsedSeconds = elapsed,
            effectiveSeconds = effective,
            hardPeakBpm = peak,
            lastHardPeakBpm = peak ?: s.lastHardPeakBpm,
            remainingSeconds = (target - effective).coerceAtLeast(0),
            zoneStatus = status,
            outOfZoneSignaled = signaled,
            samples = samples,
            aiPeakHighSeconds = highPeakSec,
        )

        // Local safety guard: at/above 97% HRmax for 5 consecutive seconds cuts this round now.
        if (!s.aiSafetyTriggered && highPeakSec >= AI_SAFETY_PEAK_SECONDS) {
            pendingRecoveryBonus = 15
            val say = Loc.tr("心率过高，提前收这一轮，恢复多给 15 秒")
            if (!s.isPaused) app.voiceCoach.announce(say)
            val ui = AiDecisionUi(
                zone = "hard",
                rounds = s.current.totalRounds ?: 0,
                round = s.current.roundIndex ?: 0,
                label = Loc.tr("安全提前收"),
                headline = Loc.tr("心率接近极限，本地安全闸提前结束本轮"),
                say = say,
                source = "LOCAL",
                latencyMs = 0L,
                checkpointLabel = Loc.tr("安全闸"),
                atMillis = System.currentTimeMillis(),
                reason = Loc.tr("心率 ≥{0}% HRmax 持续 {1} 秒", safetyPct, AI_SAFETY_PEAK_SECONDS),
            )
            aiEpoch += 1
            val safeCard = AiChatItem(
                id = nextChatId(),
                role = "ai",
                kind = "checkpoint",
                source = "LOCAL",
                label = ui.label,
                text = ui.headline,
                headline = ui.headline,
                say = say,
                latencyMs = 0L,
                reason = ui.reason,
                checkpointLabel = ui.checkpointLabel,
                zone = ui.zone,
                round = ui.round,
                rounds = ui.rounds,
                atMillis = ui.atMillis,
            )
            val ended = updated.copy(
                aiDecision = ui,
                aiMessages = (updated.aiMessages + ui).takeLast(40),
                aiChat = (updated.aiChat + safeCard).takeLast(80),
                aiThinking = false,
                aiPendingCheckpoint = null,
                aiSafetyTriggered = true,
            )
            finishCurrentPhase(ended, status = "SAFETY_CUT", actualSeconds = actual, effectiveSeconds = effective, prefix = "")
            return
        }

        if (s.timedShortInterval) {
            val timed = updated.copy(remainingSeconds = (s.current.durationSeconds - actual).coerceAtLeast(0))
            if (fixedPhaseComplete(actual, s.current.durationSeconds)) {
                finishCurrentPhase(timed, status = "COMPLETED", actualSeconds = actual, prefix = Loc.tr("时间到，"))
            } else _state.value = timed
            return
        }

        // Hard cap reached before the target: stop (time is up).
        if (actual >= cap && effective < target) {
            aiEpoch += 1
            finishCurrentPhase(
                updated.copy(aiPendingCheckpoint = null, aiThinking = false),
                status = "TIME_UP",
                actualSeconds = actual,
                effectiveSeconds = effective,
                prefix = Loc.tr("时间到，"),
            )
            return
        }

        // Proactive check-in: heart rate at / above the (possibly lowered) ceiling.
        if (bpm != null && updated.aiPendingCheckpoint == null && actual >= 15 &&
            updated.aiChat.none { it.pending }
        ) {
            val ceiling = updated.bpmHigh
            // Trigger exactly at the user's (or AI-lowered) ceiling — no hidden 95 % override.
            if (bpm >= ceiling) {
                val reason = Loc.tr("高强度第 {0} 轮：心率 {1} 已到或超过上限 {2} bpm", updated.current.roundIndex ?: 1, bpm, ceiling) +
                    Loc.tr("（本段峰值 {0}，有效阈值 {1} bpm，目标 {2} 秒 / 已累计 {3} 秒）", updated.hardPeakBpm ?: bpm, updated.bpmLow, updated.aiTargetSeconds, effective)
                if (maybeTriggerProactive(updated, reason)) return
            }
        }

        // One checkpoint at a time; timing keeps running while the request is in flight.
        // Hard checkpoints: target reached; elapsed passed the target seconds without reaching it
        // (heart rate lagging, e.g. a cold start after skipping the warm-up); and near the cap.
        if (updated.aiPendingCheckpoint == null) {
            val mask = updated.aiCpMask
            val cp = when {
                effective >= target && mask and CP_TARGET == 0 -> "target"
                actual >= target && mask and CP_LAG == 0 -> "lagging"
                actual >= cap - 15 && effective < target && mask and CP_CAP == 0 -> "near_cap"
                else -> null
            }
            when {
                cp != null -> {
                    if (markCheckpointAndAsk(updated, cp)) return
                }
                effective >= target && mask and CP_TARGET != 0 &&
                    updated.aiExtendCount >= AI_MAX_EXTENDS_PER_ROUND -> {
                    aiEpoch += 1
                    finishCurrentPhase(
                        updated,
                        status = "COMPLETED",
                        actualSeconds = actual,
                        effectiveSeconds = effective,
                        prefix = Loc.tr("达标，"),
                    )
                    return
                }
            }
        }
        _state.value = updated
    }

    private fun advanceAiRecovery(
        s: WorkoutState.Active,
        actual: Int,
        elapsed: Int,
        bpm: Int?,
        fresh: Boolean,
        status: ZoneStatus,
        signaled: Boolean,
        samples: List<HrPoint>,
    ) {
        val hard = recordedRecords.lastOrNull()?.takeIf { it.zoneKey == ZoneSlot.HARD.key && it.completionStatus == "COMPLETED" }
        if ((actual == 30 || actual == 60) && hard != null && fresh && recoveryHistory.size >= 3 &&
            !s.aiThinking && !s.recoveryBaselineApplied
        ) {
            val currentRecord = newRecord(s.current, "COMPLETED", actual,
                zoneLowPct = s.effectiveThresholdPct, zoneHighPct = s.currentZoneRange.highPct)
            val start = elapsed - actual - hard.actualDurationSeconds
            val current = roundHeartRates(listOf(hard, currentRecord), recordedSamples.asReversed().asSequence()
                .takeWhile { it.elapsedSec > start }.map { HrPoint(it.elapsedSec - start, it.bpm) }.toList(), s.maxHr).lastOrNull()
            if (current != null) {
                val currentDrop = if (actual == 30) current.drop30 else current.drop60
                val values = recoveryHistory.mapNotNull { rounds ->
                    rounds.firstOrNull { it.hard.completionStatus == "COMPLETED" && current.isComparableTo(it, s.maxHr, s.maxHr) }
                        ?.let { if (actual == 30) it.drop30 else it.drop60 }
                }
                val baseline = recoveryBaselineMedian(values)
                if (currentDrop != null && baseline != null && baseline - currentDrop >= 10 &&
                    !recoveryConditionMet(bpm, s.lastHardPeakBpm, AI_RECOVERY_DROP_BPM, s.maxHr, s.zones)) {
                    val oldCap = s.aiTargetSeconds
                    val newCap = minOf(oldCap + 15, recoveryCapBounds(s.current.durationSeconds, s.aiFollow).last)
                    if (newCap > oldCap && actual < oldCap) {
                        val note = Loc.tr("本轮恢复 {0} 秒回落 {1} 拍；近期 {2} 次同轮中位数 {3} 拍。本地延长恢复 {4} 秒。",
                            actual, currentDrop, values.size, baseline, newCap - oldCap)
                        val matched = s.copy(aiTargetSeconds = newCap, aiAdjustSeconds = newCap - s.current.durationSeconds,
                            aiSource = "LOCAL", aerobicGuidance = note, recoveryBaselineApplied = true)
                        // Personal-history figures stay on-device, including checkpoint and chat prompts.
                        applyAiRecoverySecond(matched, actual, elapsed, bpm, fresh, status, signaled, samples)
                        return
                    }
                }
            }
        }
        applyAiRecoverySecond(s, actual, elapsed, bpm, fresh, status, signaled, samples)
    }

    private fun applyAiRecoverySecond(
        s: WorkoutState.Active, actual: Int, elapsed: Int, bpm: Int?, fresh: Boolean,
        status: ZoneStatus, signaled: Boolean, samples: List<HrPoint>,
    ) {
        val cap = s.aiTargetSeconds.coerceAtLeast(1)
        val met = recoveryConditionMet(bpm, s.lastHardPeakBpm, AI_RECOVERY_DROP_BPM, s.maxHr, s.zones)
        val earlyAllowed = actual >= aiMinRecoverySeconds(s.current.durationSeconds, s.aiFollow)
        val stable = advanceHeartRateStreak(s.recoveryStableSeconds, earlyAllowed && met, fresh)
        val updated = s.copy(
            phaseElapsedSeconds = actual,
            elapsedSeconds = elapsed,
            recoveryStableSeconds = stable,
            recoveryMet = met,
            remainingSeconds = (cap - actual).coerceAtLeast(0),
            zoneStatus = status,
            outOfZoneSignaled = signaled,
            samples = samples,
        )
        when {
            stable >= AI_RECOVERY_STABLE_SECONDS -> {
                aiEpoch += 1
                finishCurrentPhase(
                    updated.copy(aiPendingCheckpoint = null, aiThinking = false),
                    status = "COMPLETED",
                    actualSeconds = actual,
                    prefix = Loc.tr("恢复完成，"),
                )
                return
            }
            actual >= cap -> {
                aiEpoch += 1
                finishCurrentPhase(
                    updated.copy(aiPendingCheckpoint = null, aiThinking = false),
                    status = "TIME_UP",
                    actualSeconds = actual,
                    prefix = Loc.tr("时间到，"),
                )
                return
            }
        }
        // Proactive check-in: 45 s into recovery and heart rate has barely dropped.
        val dropNow = updated.lastHardPeakBpm?.let { p -> bpm?.let { p - it } }
        if (actual == 45 && dropNow != null && dropNow < 20 &&
            updated.aiPendingCheckpoint == null && updated.aiChat.none { it.pending }
        ) {
            val reason = Loc.tr("恢复第 {0} 轮后：已恢复 45 秒只回落 {1} 拍", updated.current.roundIndex ?: 1, dropNow) +
                Loc.tr("（峰值 {0}，现在 {1}；回落 <20 拍偏慢，目标上限 {2} 秒）", updated.lastHardPeakBpm, updated.currentBpm ?: bpm, updated.aiTargetSeconds)
            if (maybeTriggerProactive(updated, reason)) return
        }
        if (updated.aiPendingCheckpoint == null) {
            val mask = updated.aiCpMask
            // First recovery check after 60 s (or half of a shorter recovery) so the 1-minute
            // heart-rate recovery is meaningful; the second one sits just before the cap.
            val firstCheckAt = minOf(60, cap / 2)
            val cp = when {
                actual >= firstCheckAt && cap > 25 && mask and CP_REC20 == 0 -> "recovery_20s"
                actual >= cap - 15 && mask and CP_REC_CAP == 0 -> "recovery_near_cap"
                else -> null
            }
            if (cp != null) {
                if (markCheckpointAndAsk(updated, cp)) return
            }
        }
        _state.value = updated
    }

    private fun checkpointBit(cp: String): Int = when (cp) {
        "recovery_20s" -> CP_80
        "target", "recovery_near_cap", "aerobic_target" -> CP_TARGET
        "near_cap", "aerobic_cap" -> CP_CAP
        "lagging" -> CP_LAG
        else -> 0
    }

    /**
     * Mark a checkpoint, show "AI 正在判断…" and launch the request (or the local fallback).
     * Automatic checkpoints share the chat/proactive busy state; if another automatic request
     * is in flight, the checkpoint is not marked and the next tick retries it.
     */
    private fun markCheckpointAndAsk(s: WorkoutState.Active, checkpoint: String): Boolean {
        if (isSaving || s.aiChatBusy || s.aiThinking || s.aiPendingCheckpoint != null ||
            s.aiAerobicOffer != null || s.aiChat.any { it.pending }
        ) {
            return false
        }
        val crossKey = if (s.current.zone == ZoneSlot.HARD || s.current.zone == ZoneSlot.RECOVERY) {
            crossRoundCandidate(s)
        } else null
        val next = s.copy(
            aiPendingCheckpoint = checkpoint,
            aiCpMask = s.aiCpMask or checkpointBit(checkpoint),
            aiThinking = true,
        )
        _state.value = next
        if (s.current.zone == ZoneSlot.AEROBIC) {
            askAiForAerobicCheckpoint(next, checkpoint)
        } else {
            askAiForCheckpoint(next, checkpoint, crossKey)
        }
        return true
    }

    /** Latest completed hard round in the current block that has not yet had its cross-round answer. */
    private fun crossRoundCandidate(s: WorkoutState.Active): CrossRoundKey? {
        if (!s.isAi) return null
        val key = crossRoundKey(recordedRecords, s.plan, s.currentIndex) ?: return null
        return key.takeIf { it !in crossRoundEvaluated }
    }

    // -----------------------------------------------------------------------
    // Aerobic AI follow: steady-state checkpoints (keep / extend / walk / finish)
    // -----------------------------------------------------------------------

    private fun advanceAiAerobic(
        s: WorkoutState.Active,
        actual: Int,
        elapsed: Int,
        bpm: Int?,
        fresh: Boolean,
        status: ZoneStatus,
        signaled: Boolean,
        samples: List<HrPoint>,
    ) {
        val target = s.aiTargetSeconds.coerceAtLeast(1)
        val cap = s.aerobicCapSeconds.coerceAtLeast(target)
        val zr = s.effectiveZones.first { it.slot == ZoneSlot.AEROBIC }
        val lo = HrMath.bpm(s.maxHr, zr.lowPct)
        val hi = HrMath.bpm(s.maxHr, zr.highPct)
        val inZone = fresh && bpm != null && bpm in lo..hi
        val walking = s.aerobicWalkRemaining > 0
        var walkRemain = s.aerobicWalkRemaining
        var effective = s.effectiveSeconds
        if (walking) {
            walkRemain -= 1
            if (walkRemain == 0 && !s.isPaused) app.voiceCoach.announce(Loc.tr("步行结束，继续有氧"))
        } else if (inZone) {
            effective += 1
        }
        val fixed = s.fixedAerobic
        val signal = if (walking) CruiseCue.HOLD else aerobicCruiseCue(samples, elapsed, elapsed - actual, bpm, lo, hi)
        val guidance = if (walking) Loc.tr("步行恢复 · 暂停巡航提醒") else when (signal) {
            CruiseCue.WAIT -> Loc.tr("等待实时心率")
            CruiseCue.HOLD -> Loc.tr("保持当前节奏")
            CruiseCue.EASE -> Loc.tr("心率接近上沿且持续上升，稍微放慢")
            CruiseCue.SLOW -> Loc.tr("心率偏高，先降低节奏")
            CruiseCue.PICK_UP -> Loc.tr("心率持续偏低且在下降，可略微加快")
        }
        val warnHigh = signal == CruiseCue.SLOW && fresh && !signaled && actual < cap
        if (warnHigh) {
            triggerOutOfZoneFeedback()
            WorkoutNotifier.outOfZone(app, ZoneStatus.TOO_HIGH, lo, hi)
        }
        val speakCruise = warnHigh || (!s.aiThinking && signal in setOf(CruiseCue.EASE, CruiseCue.PICK_UP))
        if (fresh && speakCruise && actual < cap) {
            val now = SystemClock.elapsedRealtime()
            if (lastZoneVoiceAt == 0L || now - lastZoneVoiceAt >= ZONE_VOICE_COOLDOWN_MS) {
                lastZoneVoiceAt = now
                app.voiceCoach.announce(guidance)
            }
        }
        val updated = s.copy(
            phaseElapsedSeconds = actual,
            elapsedSeconds = elapsed,
            effectiveSeconds = effective,
            remainingSeconds = (if (fixed) cap - actual else target - effective).coerceAtLeast(0),
            zoneStatus = status,
            outOfZoneSignaled = signaled || warnHigh,
            samples = samples,
            aerobicGuidance = guidance,
            aerobicWalkRemaining = walkRemain,
            aerobicWalkTotal = if (walkRemain > 0) s.aerobicWalkTotal else 0,
            aiPeakHighSeconds = advanceHeartRateStreak(s.aiPeakHighSeconds, isSafetyHigh(bpm, s.maxHr, safetyPeakPct(s.zones)), fresh),
        )
        if (updated.aiPeakHighSeconds >= AI_SAFETY_PEAK_SECONDS) {
            aiEpoch += 1
            if (!warnHigh) {
                triggerOutOfZoneFeedback()
                WorkoutNotifier.outOfZone(app, ZoneStatus.TOO_HIGH, lo, hi)
            }
            finishCurrentPhase(
                updated.copy(aiPendingCheckpoint = null, aiThinking = false, aiSource = "LOCAL"),
                status = "SAFETY_CUT",
                actualSeconds = actual,
                effectiveSeconds = effective,
                prefix = Loc.tr("心率过高，提前结束本段。"),
            )
            return
        }
        // Fixed-duration aerobic phases end on the template clock. For target-based AI aerobic
        // phases the cap never ends the phase on its own: reaching it asks the user to choose
        // between continuing (cap extended, effective target kept) and finishing. While that
        // choice is pending the phase keeps running and counting in-zone seconds.
        if (fixedPhaseComplete(actual, cap)) {
            if (fixed) {
                aiEpoch += 1
                finishCurrentPhase(
                    updated.copy(aiPendingCheckpoint = null, aiThinking = false),
                    status = "COMPLETED",
                    actualSeconds = actual,
                    effectiveSeconds = effective,
                    prefix = Loc.tr("时间到，"),
                )
                return
            }
            val busyNow = updated.aiPendingCheckpoint != null || updated.aiThinking ||
                updated.aiChat.any { it.pending }
            _state.value = if (updated.aiAerobicOffer == null && !busyNow) {
                withLocalCapOffer(updated)
            } else {
                updated
            }
            return
        }
        if (fixed) {
            _state.value = updated
            return
        }
        val busy = updated.aiPendingCheckpoint != null || updated.aiThinking ||
            updated.aiAerobicOffer != null || updated.aiChat.any { it.pending }
        if (!busy) {
            val mask = updated.aiCpMask
            val cp = when {
                effective >= target && mask and CP_TARGET == 0 -> "aerobic_target"
                actual >= cap - AEROBIC_CAP_CHECK_LEAD_SECONDS && effective < target && mask and CP_CAP == 0 -> "aerobic_cap"
                !walking && actual >= aerobicNextPeriodicAt -> "aerobic_periodic"
                else -> null
            }
            if (cp != null) {
                if (cp == "aerobic_periodic") aerobicNextPeriodicAt += AEROBIC_CHECK_INTERVAL_SECONDS
                markCheckpointAndAsk(updated, cp)
                return
            }
        }
        _state.value = updated
    }

    /**
     * The aerobic cap is reached and the effective target has not been met (or the target was met
     * right at the cap): never finish silently. Build a local offer so the user chooses between
     * continuing (cap extended; the effective target is kept when it is still unmet) and ending.
     */
    private fun withLocalCapOffer(s: WorkoutState.Active): WorkoutState.Active {
        val phase = s.current
        val target = s.aiTargetSeconds
        val effective = s.effectiveSeconds
        val cap = s.aerobicCapSeconds
        val targetMet = effective >= target
        val capLimit = if (targetMet) {
            maxOf(phase.durationSeconds * AI_AEROBIC_MAX_TEMPLATE_PCT / 100,
                phase.durationSeconds * AI_AEROBIC_USER_CAP_TEMPLATE_PCT / 100)
        } else {
            phase.durationSeconds * AI_AEROBIC_USER_CAP_TEMPLATE_PCT / 100
        }
        val sessionLimit = if (targetMet) AI_AEROBIC_SESSION_EXTEND_CAP_SECONDS
        else AI_AEROBIC_USER_SESSION_EXTEND_CAP_SECONDS
        val sessionLeft = (sessionLimit - aerobicSessionExtendedSeconds).coerceAtLeast(0)
        val extendRoom = minOf((capLimit - cap).coerceAtLeast(0), sessionLeft)
        val wanted = if (targetMet) 180 else aerobicCapExtendNeeded((target - effective).coerceAtLeast(0), s.aiFollow.targetPct)
        val extendSec = minOf(wanted, extendRoom).coerceAtLeast(0)
        val canExtend = extendSec >= AI_AEROBIC_EXTEND_MIN_SECONDS
        val targetPct = s.aiFollow.targetPct.coerceIn(60, 100)
        val addTargetSec = if (canExtend && targetMet) {
            Math.round(extendSec * targetPct / 100.0).toInt().coerceAtLeast(1)
        } else 0
        val newTarget = target + addTargetSec
        val newCap = cap + extendSec
        val newPct = if (targetMet) {
            Math.round(newTarget * 100.0 / phase.durationSeconds.coerceAtLeast(1)).toInt()
        } else {
            Math.round(target * 100.0 / phase.durationSeconds.coerceAtLeast(1)).toInt()
        }
        val remaining = (target - effective).coerceAtLeast(0)
        val headline = if (targetMet) {
            Loc.tr("已到最长 {0}，有效目标已达成", formatMinSec(cap))
        } else {
            Loc.tr("已到最长 {0}，有效还差 {1}", formatMinSec(cap), formatMinSec(remaining))
        }
        val say = when {
            targetMet && canExtend -> Loc.tr("最长 {0} 到了，目标已经达成。要再练几分钟，还是现在结束？", formatMinSec(cap))
            targetMet -> Loc.tr("最长 {0} 到了，目标已经达成。现在结束吗？", formatMinSec(cap))
            canExtend -> Loc.tr("最长 {0} 到了，有效还差 {1}。要继续练到达标，还是现在结束？", formatMinSec(cap), formatMinSec(remaining))
            else -> Loc.tr("最长 {0} 到了，有效还差 {1}，已到本场上限。现在结束吗？", formatMinSec(cap), formatMinSec(remaining))
        }
        val atMillis = System.currentTimeMillis()
        val ui = AiDecisionUi(
            zone = "aerobic",
            rounds = phase.totalRounds ?: 0,
            round = phase.roundIndex ?: 0,
            label = Loc.tr("待你选择"),
            headline = headline,
            say = say,
            source = "LOCAL",
            latencyMs = 0L,
            checkpointLabel = Loc.tr("上限检查"),
            atMillis = atMillis,
        )
        val primaryText = if (canExtend) Loc.tr("继续练（最长延到 {0}）", formatMinSec(newCap)) else Loc.tr("结束本段")
        val optionLines = listOfNotNull(
            Loc.tr("建议：{0}", if (canExtend) Loc.tr("继续练") else Loc.tr("结束")),
            Loc.tr("选项 1：{0}", primaryText),
            if (canExtend) Loc.tr("选项 2：{0}", Loc.tr("结束本段")) else null,
        )
        val chatId = nextChatId()
        val card = AiChatItem(
            id = chatId,
            role = "ai",
            kind = "checkpoint",
            source = "LOCAL",
            label = Loc.tr("待你选择"),
            text = headline,
            headline = headline,
            say = say,
            latencyMs = 0L,
            checkpointLabel = Loc.tr("上限检查"),
            zone = "aerobic",
            execLines = optionLines,
            atMillis = atMillis,
        )
        val offer = AerobicOffer(
            chatId = chatId,
            checkpoint = "aerobic_cap",
            phaseIndex = s.currentIndex,
            epoch = aiEpoch,
            planRev = planRevision,
            source = "LOCAL",
            recommendExtend = canExtend,
            extendSec = extendSec,
            addTargetSec = addTargetSec,
            oldTargetSec = target,
            newTargetSec = newTarget,
            oldCapSec = cap,
            newCapSec = newCap,
            newTargetPct = newPct,
            templateSec = phase.durationSeconds,
            headline = headline,
            say = say,
            reason = null,
            latencyMs = 0L,
            atMillis = atMillis,
            effectiveSec = effective,
            capOnly = !targetMet,
        )
        val next = s.copy(
            aiDecision = ui,
            aiMessages = (s.aiMessages + ui).takeLast(40),
            aiChat = (s.aiChat + card).takeLast(80),
            aiUnread = if (chatPanelOpen) 0 else s.aiUnread + 1,
            aiAerobicOffer = offer,
        )
        if (!s.isPaused && say.isNotBlank()) app.voiceCoach.announce(say)
        return next
    }

    private fun buildAerobicContext(s: WorkoutState.Active, checkpoint: String): AiAerobicContext {
        val phaseBase = completedActualSeconds()
        val phaseSamples = recordedSamples.filter { it.elapsedSec > phaseBase }
        val elapsed = s.phaseElapsedSeconds
        fun avgOf(list: List<HrPoint>): Int? =
            if (list.isEmpty()) null else Math.round(list.map { it.bpm }.average()).toInt()
        val avg = avgOf(phaseSamples)
        val halfAt = (elapsed / 2).coerceAtLeast(60)
        var firstSamples = phaseSamples.filter { it.elapsedSec - phaseBase in 30..halfAt }
        if (firstSamples.isEmpty() && phaseSamples.isNotEmpty()) {
            firstSamples = phaseSamples.take((phaseSamples.size / 2).coerceAtLeast(1))
        }
        // The recent window starts after the first-half window ends, so the two averages never
        // share samples. Without pace/power this is only a heart-rate trend, not true decoupling.
        val recentStart = maxOf(halfAt, elapsed - 300)
        val recentSamples = phaseSamples.filter { it.elapsedSec - phaseBase >= recentStart }
        val firstAvg = avgOf(firstSamples)
        val recentAvg = avgOf(recentSamples)
        val drift = if (elapsed >= 360 && firstSamples.size >= 30 && recentSamples.size >= 30 &&
            firstAvg != null && recentAvg != null && firstAvg > 0
        ) {
            Math.round((recentAvg - firstAvg) * 100f / firstAvg)
        } else null
        val zr = s.effectiveZones.first { it.slot == ZoneSlot.AEROBIC }
        val lowBpm = HrMath.bpm(s.maxHr, zr.lowPct)
        val highBpm = HrMath.bpm(s.maxHr, zr.highPct)
        val capOnlyCtx = checkpoint == "aerobic_cap"
        val capMax = s.current.durationSeconds * AI_AEROBIC_MAX_TEMPLATE_PCT / 100
        val sessionLeft = (AI_AEROBIC_SESSION_EXTEND_CAP_SECONDS - aerobicSessionExtendedSeconds).coerceAtLeast(0)
        val extendRoom = if (capOnlyCtx) {
            // Near the cap without the target yet: "continue" is the user's call and may extend
            // past the AI limits (up to the generous user safety bound).
            val userCapMax = s.current.durationSeconds * AI_AEROBIC_USER_CAP_TEMPLATE_PCT / 100
            val userSessionLeft = (AI_AEROBIC_USER_SESSION_EXTEND_CAP_SECONDS - aerobicSessionExtendedSeconds).coerceAtLeast(0)
            minOf((userCapMax - s.aerobicCapSeconds).coerceAtLeast(0), userSessionLeft)
        } else {
            minOf(AI_AEROBIC_EXTEND_MAX_SECONDS, (capMax - s.aerobicCapSeconds).coerceAtLeast(0), sessionLeft)
        }
        val canExtend = (checkpoint == "aerobic_target" || capOnlyCtx) && extendRoom >= AI_AEROBIC_EXTEND_MIN_SECONDS
        val canWalk = aerobicWalksThisPhase < AI_AEROBIC_WALKS_PER_PHASE &&
            (elapsed - aerobicLastWalkAt) >= AI_AEROBIC_WALK_GAP_SECONDS &&
            s.aerobicWalkRemaining == 0 && elapsed >= 60
        return AiAerobicContext(
            checkpoint = checkpoint,
            elapsedSec = elapsed,
            effectiveSec = s.effectiveSeconds,
            targetSec = s.aiTargetSeconds,
            capSec = s.aerobicCapSeconds,
            currentBpm = s.currentBpm,
            avgBpm = avg,
            firstAvgBpm = firstAvg,
            recentAvgBpm = recentAvg,
            driftPct = drift,
            hrTrend = phaseSamples.takeLast(60).map { it.bpm },
            lowBpm = lowBpm,
            highBpm = highBpm,
            lowPct = zr.lowPct,
            highPct = zr.highPct,
            walkRemainingSec = s.aerobicWalkRemaining,
            walksUsed = aerobicWalksThisPhase,
            canWalkNow = canWalk,
            canExtend = canExtend,
            maxExtendSecNow = minOf(extendRoom, AI_AEROBIC_EXTEND_MAX_SECONDS),
            totalElapsedSec = s.elapsedSeconds,
            recentAdjustments = recentAiAdjustments.takeLast(6),
            currentFresh = s.hrFresh && s.currentBpm != null,
            recentSampleCount = recentSamples.size,
        )
    }

    private fun askAiForAerobicCheckpoint(s: WorkoutState.Active, checkpoint: String) {
        val phaseIndex = s.currentIndex
        val epoch = aiEpoch
        val planRev = planRevision
        val ctx = buildAerobicContext(s, checkpoint)
        val prefs = app.aiSettings.settings.value
        if (!aiReady || !s.aiFollow.aiEnabled || !prefs.hasKey) {
            val reason = when {
                !s.aiFollow.aiEnabled -> Loc.tr("AI 调整已关闭")
                !prefs.hasKey -> Loc.tr("未配置 API Key")
                else -> Loc.tr("AI 未就绪")
            }
            applyAiAerobicDecision(phaseIndex, epoch, planRev, checkpoint, AiAerobicCoach.localFallback(ctx).copy(reason = reason))
            return
        }
        val messages = AiAerobicCoach.buildMessages(ctx)
        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            var failure: Throwable? = null
            val result = runCatching {
                withTimeoutOrNull(AI_TIMEOUT_MS) {
                    DeepSeekClient.complete(
                        apiKey = prefs.apiKey,
                        model = AiModels.FLASH,
                        messages = messages,
                        maxTokens = 200,
                        connectTimeoutMs = 2_000,
                        readTimeoutMs = 3_500,
                    )
                }
            }.onFailure { failure = it }.getOrNull()
            val latency = SystemClock.elapsedRealtime() - startedAt
            if (isSaving || epoch != aiEpoch || planRev != planRevision) return@launch
            val parsed = result?.let { AiAerobicCoach.parseResponse(ctx, it.content, latency) }
            val decision = if (parsed != null) {
                parsed
            } else {
                val reason = when {
                    failure != null -> (failure as? DeepSeekException)?.userMessage ?: Loc.tr("网络错误")
                    result == null -> Loc.tr("请求超时 {0} 秒", "%.1f".format(latency / 1000.0))
                    else -> Loc.tr("AI 回复无法解析")
                }
                AiAerobicCoach.localFallback(ctx, latency).copy(reason = reason)
            }
            if (result != null && parsed != null) {
                runCatching {
                    app.aiSettings.recordUsage(result.usage.promptTokens, result.usage.completionTokens, AiModels.FLASH)
                }
            }
            applyAiAerobicDecision(phaseIndex, epoch, planRev, checkpoint, decision)
        }
    }

    private fun applyAiAerobicDecision(
        phaseIndex: Int,
        epoch: Int,
        planRev: Int,
        checkpoint: String,
        decision: AiAerobicDecision,
    ) {
        if (isSaving || epoch != aiEpoch || planRev != planRevision) return
        val s = _state.value as? WorkoutState.Active ?: return
        if (s.currentIndex != phaseIndex || s.current.zone != ZoneSlot.AEROBIC) return
        if (s.aiPendingCheckpoint != checkpoint) return
        val phase = s.current
        val fresh = s.hrFresh && s.currentBpm != null
        val bpm = if (fresh) s.currentBpm else null
        val zr = s.effectiveZones.first { it.slot == ZoneSlot.AEROBIC }
        val lo = HrMath.bpm(s.maxHr, zr.lowPct)
        val hi = HrMath.bpm(s.maxHr, zr.highPct)
        val inZone = bpm != null && bpm in lo..hi
        val walking = s.aerobicWalkRemaining > 0
        val capMax = phase.durationSeconds * AI_AEROBIC_MAX_TEMPLATE_PCT / 100
        val sessionLeft = (AI_AEROBIC_SESSION_EXTEND_CAP_SECONDS - aerobicSessionExtendedSeconds).coerceAtLeast(0)
        val extendRoom = minOf(AI_AEROBIC_EXTEND_MAX_SECONDS, (capMax - s.aerobicCapSeconds).coerceAtLeast(0), sessionLeft)
        // User-approved "keep going" near/at the cap may extend past the AI limits.
        val userCapMax = phase.durationSeconds * AI_AEROBIC_USER_CAP_TEMPLATE_PCT / 100
        val userSessionLeft = (AI_AEROBIC_USER_SESSION_EXTEND_CAP_SECONDS - aerobicSessionExtendedSeconds).coerceAtLeast(0)
        val userRoom = minOf((userCapMax - s.aerobicCapSeconds).coerceAtLeast(0), userSessionLeft)
        val phaseBase = completedActualSeconds()
        val phaseSampleCount = recordedSamples.count { it.elapsedSec > phaseBase }
        val capOnly = checkpoint == "aerobic_cap"
        val roomForOffer = if (capOnly) userRoom else extendRoom
        val canExtendNow = (checkpoint == "aerobic_target" || capOnly) && fresh && inZone && !walking &&
            roomForOffer >= AI_AEROBIC_EXTEND_MIN_SECONDS && phaseSampleCount >= 30
        val canWalkNow = aerobicWalksThisPhase < AI_AEROBIC_WALKS_PER_PHASE &&
            (s.phaseElapsedSeconds - aerobicLastWalkAt) >= AI_AEROBIC_WALK_GAP_SECONDS &&
            s.aerobicWalkRemaining == 0 && s.phaseElapsedSeconds >= 60 && fresh && bpm != null
        val requested = decision.action
        val action = when (requested) {
            "extend" -> if (canExtendNow) "extend" else "keep"
            "walk" -> if (canWalkNow) "walk" else "keep"
            "finish" -> "finish"
            else -> "keep"
        }
        val atTarget = checkpoint == "aerobic_target" && s.effectiveSeconds >= s.aiTargetSeconds
        val rejected = action != requested

        // Aerobic extension and finishing both need an explicit user choice. The model's
        // judgement (or local fallback) is shown as a proposal with two options.
        if (atTarget || action == "finish" || (capOnly && action == "extend")) {
            val recommendExtend = requested == "extend" && canExtendNow
            // Offer the "keep going" option whenever there is room, even if the HR reading is
            // momentarily stale or a walk break is running: choosing it re-checks those conditions
            // and keeps the card open, instead of showing a card whose only button ends the phase.
            val canOfferExtend = roomForOffer >= AI_AEROBIC_EXTEND_MIN_SECONDS
            val neededCapSec = aerobicCapExtendNeeded((s.aiTargetSeconds - s.effectiveSeconds).coerceAtLeast(0), s.aiFollow.targetPct)
            val extendSec = when {
                // Cap check without the target yet: continuing is cap-only and sized to reach the
                // effective target (never shrinks the target).
                capOnly && recommendExtend -> minOf(maxOf(decision.addSeconds, neededCapSec), roomForOffer)
                capOnly && canOfferExtend -> minOf(180, roomForOffer)
                recommendExtend ->
                    minOf(decision.addSeconds.coerceIn(AI_AEROBIC_EXTEND_MIN_SECONDS, AI_AEROBIC_EXTEND_MAX_SECONDS), roomForOffer)
                canOfferExtend -> minOf(180, roomForOffer)
                else -> 0
            }.coerceAtLeast(0)
            val targetPct = s.aiFollow.targetPct.coerceIn(60, 100)
            val addTargetSec = if (extendSec > 0 && !capOnly) {
                Math.round(extendSec * targetPct / 100.0).toInt().coerceAtLeast(1)
            } else 0
            val newTarget = s.aiTargetSeconds + addTargetSec
            val newCap = s.aerobicCapSeconds + extendSec
            val newPct = if (capOnly) {
                Math.round(s.aiTargetSeconds * 100.0 / phase.durationSeconds.coerceAtLeast(1)).toInt()
            } else {
                Math.round(newTarget * 100.0 / phase.durationSeconds.coerceAtLeast(1)).toInt()
            }
            val offerHeadline = when {
                recommendExtend && capOnly -> decision.headline.ifBlank { Loc.tr("已到最长时长，继续练到目标？") }
                recommendExtend -> decision.headline
                requested == "extend" -> Loc.tr("本地校验：当前条件不满足加时")
                decision.headline.isNotBlank() -> decision.headline
                else -> Loc.tr("是否结束本次运动？")
            }
            val offerSay = when {
                recommendExtend -> decision.say
                requested == "extend" -> if (canOfferExtend) {
                    Loc.tr("现在不适合加太多，目标到了，要结束还是再练几分钟？")
                } else Loc.tr("目标到了，先收尾吧")
                decision.say.isNotBlank() -> decision.say
                else -> if (canOfferExtend) Loc.tr("目标到了，要结束还是再练几分钟？") else Loc.tr("目标到了，是否结束本次运动？")
            }
            val offerReason = if (rejected) {
                listOfNotNull(decision.reason, Loc.tr("本地校验未通过（读数/区间/数据量/检查点）")).joinToString("；")
            } else decision.reason
            val offerLabel = if (recommendExtend) {
                if (capOnly) Loc.tr("建议继续") else Loc.tr("建议加时")
            } else Loc.tr("建议结束")
            val aiAnswered = decision.source == "AI"
            val checkpointLabel = decision.checkpointLabel.ifBlank { AiAerobicCoach.checkpointLabel(checkpoint) }
            val ui = AiDecisionUi(
                zone = "aerobic",
                rounds = phase.totalRounds ?: 0,
                round = phase.roundIndex ?: 0,
                label = Loc.tr("待你选择"),
                headline = offerHeadline,
                say = offerSay,
                source = decision.source,
                latencyMs = decision.latencyMs,
                checkpointLabel = checkpointLabel,
                atMillis = System.currentTimeMillis(),
                reason = offerReason,
            )
            val primaryText = when {
                recommendExtend && capOnly -> Loc.tr("继续练（最长延到 {0}）", formatMinSec(newCap))
                recommendExtend -> Loc.tr("同意，延长到 {0}（模板 {1}%）", formatMinSec(newTarget), newPct)
                capOnly -> Loc.tr("结束本段")
                else -> Loc.tr("结束本次运动")
            }
            val secondaryText = when {
                recommendExtend -> if (capOnly) Loc.tr("结束本段") else Loc.tr("就此结束")
                extendSec >= AI_AEROBIC_EXTEND_MIN_SECONDS -> if (capOnly) {
                    Loc.tr("继续练（最长延到 {0}）", formatMinSec(newCap))
                } else {
                    Loc.tr("再练 {0}", formatMinSec(extendSec))
                }
                else -> null
            }
            val optionLines = listOfNotNull(
                Loc.tr("建议：{0}", offerLabel),
                Loc.tr("选项 1：{0}", primaryText),
                secondaryText?.let { Loc.tr("选项 2：{0}", it) },
            )
            val chatId = nextChatId()
            val chatCard = AiChatItem(
                id = chatId,
                role = "ai",
                kind = "checkpoint",
                source = decision.source,
                label = Loc.tr("待你选择"),
                text = offerHeadline,
                headline = offerHeadline,
                say = offerSay,
                latencyMs = decision.latencyMs,
                reason = offerReason,
                checkpointLabel = checkpointLabel,
                zone = "aerobic",
                execLines = optionLines,
                atMillis = ui.atMillis,
            )
            val offer = AerobicOffer(
                chatId = chatId,
                checkpoint = checkpoint,
                phaseIndex = phaseIndex,
                epoch = epoch,
                planRev = planRev,
                source = decision.source,
                recommendExtend = recommendExtend,
                extendSec = extendSec,
                addTargetSec = addTargetSec,
                oldTargetSec = s.aiTargetSeconds,
                newTargetSec = newTarget,
                oldCapSec = s.aerobicCapSeconds,
                newCapSec = newCap,
                newTargetPct = newPct,
                templateSec = phase.durationSeconds,
                headline = offerHeadline,
                say = offerSay,
                reason = offerReason,
                latencyMs = decision.latencyMs,
                atMillis = ui.atMillis,
                effectiveSec = s.effectiveSeconds,
                capOnly = capOnly,
            )
            val updated = s.copy(
                aiThinking = false,
                aiPendingCheckpoint = null,
                aiDecision = ui,
                aiMessages = (s.aiMessages + ui).takeLast(40),
                aiChat = (s.aiChat + chatCard).takeLast(80),
                aiUnread = if (chatPanelOpen) 0 else s.aiUnread + 1,
                aiOnline = aiAnswered,
                aiOfflineReason = if (aiAnswered) null else offerReason,
                aiLatencyMs = if (aiAnswered) decision.latencyMs else 0L,
                aiAerobicOffer = offer,
            )
            _state.value = updated
            if (!s.isPaused && offerSay.isNotBlank()) app.voiceCoach.announce(offerSay)
            return
        }

        // Periodic / near-cap checkpoints: walk and keep apply immediately.
        val finalLabel = if (rejected) Loc.tr("保持") else decision.label
        val finalHeadline = when {
            !rejected -> decision.headline
            requested == "extend" && s.effectiveSeconds >= s.aiTargetSeconds ->
                Loc.tr("本地校验：目标已到，不再加时，进入冷身")
            requested == "extend" -> Loc.tr("本地校验：当前条件不满足加时，保持节奏")
            requested == "walk" -> Loc.tr("本地校验：当前不能插走步（读数不新鲜或间隔不足）")
            else -> decision.headline
        }
        val finalSay = when {
            !rejected -> decision.say
            requested == "extend" && s.effectiveSeconds >= s.aiTargetSeconds -> Loc.tr("目标到了，慢慢冷身")
            requested == "extend" -> Loc.tr("现在先保持节奏，不加时了")
            requested == "walk" -> Loc.tr("先按当前节奏继续")
            else -> decision.say
        }
        val finalReason = if (rejected) {
            listOfNotNull(decision.reason, Loc.tr("本地校验未通过（读数/区间/数据量/检查点）")).joinToString("；")
        } else {
            decision.reason
        }
        val aiAnswered = decision.source == "AI"
        val ui = AiDecisionUi(
            zone = "aerobic",
            rounds = phase.totalRounds ?: 0,
            round = phase.roundIndex ?: 0,
            label = finalLabel,
            headline = finalHeadline,
            say = finalSay,
            source = decision.source,
            latencyMs = decision.latencyMs,
            checkpointLabel = decision.checkpointLabel.ifBlank { AiAerobicCoach.checkpointLabel(checkpoint) },
            atMillis = System.currentTimeMillis(),
            reason = finalReason,
        )
        val chatCard = AiChatItem(
            id = nextChatId(),
            role = "ai",
            kind = "checkpoint",
            source = decision.source,
            label = finalLabel,
            text = finalHeadline,
            headline = finalHeadline,
            say = finalSay,
            latencyMs = decision.latencyMs,
            reason = finalReason,
            checkpointLabel = ui.checkpointLabel,
            zone = ui.zone,
            atMillis = ui.atMillis,
            execLines = if (rejected) listOf(Loc.tr("提议：{0} → 实际：保持", decision.label)) else emptyList(),
        )
        val updated = s.copy(
            aiThinking = false,
            aiPendingCheckpoint = null,
            aiDecision = ui,
            aiMessages = (s.aiMessages + ui).takeLast(40),
            aiChat = (s.aiChat + chatCard).takeLast(80),
            aiOnline = aiAnswered,
            aiOfflineReason = if (aiAnswered) null else finalReason,
            aiLatencyMs = if (aiAnswered) decision.latencyMs else 0L,
        )
        when (action) {
            "walk" -> {
                val secs = decision.addSeconds.coerceIn(AI_AEROBIC_WALK_MIN_SECONDS, AI_AEROBIC_WALK_MAX_SECONDS)
                aerobicWalksThisPhase += 1
                aerobicLastWalkAt = s.phaseElapsedSeconds
                val next = updated.copy(
                    aerobicWalkRemaining = secs,
                    aerobicWalkTotal = secs,
                    aerobicCapSeconds = s.aerobicCapSeconds + secs,
                    aiSource = decision.source,
                )
                recentAiAdjustments += Loc.tr("插入步行恢复 {0} 秒", secs)
                _state.value = next
                if (!s.isPaused && finalSay.isNotBlank()) app.voiceCoach.announce(finalSay)
            }
            else -> { // keep
                _state.value = updated
                if (finalSay.isNotBlank() && !s.isPaused) app.voiceCoach.announce(finalSay)
            }
        }
    }

    /** Apply the user's choice on the aerobic proposal: true = continue/extend, false = finish. */
    fun chooseAerobicOffer(extend: Boolean) {
        if (isSaving) return
        val s = _state.value as? WorkoutState.Active ?: return
        val offer = s.aiAerobicOffer ?: return
        if (s.isPaused) return
        if (extend && !offer.canExtend) return
        val stillValid = offer.epoch == aiEpoch && offer.planRev == planRevision &&
            offer.phaseIndex == s.currentIndex && s.current.zone == ZoneSlot.AEROBIC &&
            s.aiTargetSeconds == offer.oldTargetSec && s.aerobicCapSeconds == offer.oldCapSec
        if (!stillValid) {
            _state.value = expireAerobicOffer(s, Loc.tr("训练状态已变化，这次选择已失效"))
            return
        }
        if (extend && offer.canExtend) {
            val phase = s.current
            val capMax = phase.durationSeconds * AI_AEROBIC_MAX_TEMPLATE_PCT / 100
            val userCapMax = phase.durationSeconds * AI_AEROBIC_USER_CAP_TEMPLATE_PCT / 100
            val sessionLimit = if (offer.capOnly) AI_AEROBIC_USER_SESSION_EXTEND_CAP_SECONDS
            else AI_AEROBIC_SESSION_EXTEND_CAP_SECONDS
            val sessionLeft = (sessionLimit - aerobicSessionExtendedSeconds).coerceAtLeast(0)
            val capLimit = if (offer.capOnly) maxOf(capMax, userCapMax) else capMax
            val room = minOf(offer.extendSec, (capLimit - s.aerobicCapSeconds).coerceAtLeast(0), sessionLeft)
            val fresh = s.hrFresh && s.currentBpm != null
            val blocked = room < AI_AEROBIC_EXTEND_MIN_SECONDS ||
                (!offer.capOnly && (s.aerobicWalkRemaining > 0 || !fresh))
            if (blocked) {
                val why = when {
                    room < AI_AEROBIC_EXTEND_MIN_SECONDS -> Loc.tr("已到本场加时上限，不能再加时")
                    s.aerobicWalkRemaining > 0 -> Loc.tr("正在步行恢复，暂时不能加时")
                    else -> Loc.tr("心率读数不新鲜，暂时不能加时，请稍后再试或选择结束")
                }
                _state.value = s.copy(
                    aiAerobicOffer = offer.copy(headline = why, say = why, reason = why),
                    aiChat = updateOfferCard(s.aiChat, offer.chatId, Loc.tr("暂不能加时"), listOf(why)),
                )
                return
            }
            val addCap = room
            val addTarget = if (offer.capOnly) 0 else {
                Math.round(addCap * s.aiFollow.targetPct / 100.0).toInt().coerceAtLeast(1)
            }
            val newTarget = s.aiTargetSeconds + addTarget
            val newCap = s.aerobicCapSeconds + addCap
            aerobicSessionExtendedSeconds += addCap
            aerobicExtendCountThisPhase += 1
            recentAiAdjustments += if (offer.capOnly) {
                Loc.tr("有氧 继续练，最长延长 {0} 分钟", addCap / 60)
            } else {
                Loc.tr("有氧 加时 {0} 分钟", addCap / 60)
            }
            val say = if (offer.capOnly) {
                Loc.tr("好，最长延长到 {0}，继续练，有效还差 {1}", formatMinSec(newCap), formatMinSec((newTarget - s.effectiveSeconds).coerceAtLeast(0)))
            } else {
                Loc.tr("好，再加 {0}，有效目标到 {1}", formatMinSec(addCap), formatMinSec(newTarget))
            }
            val next = s.copy(
                aiTargetSeconds = newTarget,
                aiAdjustSeconds = newTarget - s.aiInitialSeconds,
                remainingSeconds = (newTarget - s.effectiveSeconds).coerceAtLeast(0),
                aerobicCapSeconds = newCap,
                aiSource = offer.source,
                // Reaching the new target triggers a fresh target check.
                aiCpMask = s.aiCpMask and CP_TARGET.inv(),
                aiAerobicOffer = null,
                aiChat = updateOfferCard(
                    s.aiChat,
                    offer.chatId,
                    if (offer.capOnly) Loc.tr("已同意 · 继续练（最长 {0}）", formatMinSec(newCap))
                    else Loc.tr("已同意 · 加时 {0}", formatMinSec(addCap)),
                    if (offer.capOnly) {
                        listOf(Loc.tr("有效目标保持 {0}，最长 {1} → {2}", formatMinSec(newTarget), formatMinSec(offer.oldCapSec), formatMinSec(newCap)))
                    } else {
                        listOf(Loc.tr("目标 {0} → {1}，最长 {2} → {3}", formatMinSec(offer.oldTargetSec), formatMinSec(newTarget), formatMinSec(offer.oldCapSec), formatMinSec(newCap)))
                    },
                ),
                aiDecision = s.aiDecision?.copy(label = if (offer.capOnly) Loc.tr("继续练") else Loc.tr("已加时"), say = say),
            )
            _state.value = next
            if (!s.isPaused) app.voiceCoach.announce(say)
            return
        }
        // Finish: only an explicit user tap ends the aerobic phase here.
        val met = s.effectiveSeconds >= s.aiTargetSeconds
        val atCap = s.phaseElapsedSeconds >= s.aerobicCapSeconds
        val status = when {
            met -> "COMPLETED"
            atCap -> "TIME_UP"
            else -> "EARLY_FINISH"
        }
        val done = s.copy(
            aiAerobicOffer = null,
            aiChat = updateOfferCard(
                s.aiChat,
                offer.chatId,
                Loc.tr("已选择结束"),
                listOf(Loc.tr("按当前完成度结束本段，进入冷身")),
            ),
            aiDecision = s.aiDecision?.copy(label = Loc.tr("已结束"), say = ""),
        )
        aiEpoch += 1
        _state.value = done
        finishCurrentPhase(
            done,
            status = status,
            actualSeconds = s.phaseElapsedSeconds,
            effectiveSeconds = s.effectiveSeconds,
            prefix = when (status) {
                "COMPLETED" -> Loc.tr("达标，")
                "TIME_UP" -> Loc.tr("时间到，")
                else -> Loc.tr("提前收，")
            },
        )
    }

    private fun updateOfferCard(
        cards: List<AiChatItem>,
        id: Long,
        label: String,
        lines: List<String>,
    ): List<AiChatItem> = if (cards.none { it.id == id }) cards else cards.map {
        if (it.id == id) it.copy(label = label, execLines = lines, say = "", pending = false) else it
    }

    private fun expireAerobicOffer(s: WorkoutState.Active, reason: String): WorkoutState.Active {
        val offer = s.aiAerobicOffer ?: return s
        return s.copy(
            aiAerobicOffer = null,
            aiChat = updateOfferCard(s.aiChat, offer.chatId, Loc.tr("已失效"), listOf(reason)),
        )
    }

    private fun askAiForCheckpoint(s: WorkoutState.Active, checkpoint: String, crossKey: CrossRoundKey?) {
        val phaseIndex = s.currentIndex
        val epoch = aiEpoch
        val planRev = planRevision
        val ctx = buildAiContext(s, checkpoint, crossKey)
        val prefs = app.aiSettings.settings.value
        if (!aiReady || !s.aiFollow.aiEnabled || !prefs.hasKey) {
            val reason = when {
                !s.aiFollow.aiEnabled -> Loc.tr("AI 调整已关闭")
                !prefs.hasKey -> Loc.tr("未配置 API Key")
                else -> Loc.tr("AI 未就绪")
            }
            applyAiDecision(phaseIndex, epoch, planRev, checkpoint, AiFollowCoach.localFallback(ctx).copy(reason = reason), crossKey)
            return
        }
        val messages = AiFollowCoach.buildMessages(ctx)
        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            var failure: Throwable? = null
            val result = runCatching {
                withTimeoutOrNull(AI_TIMEOUT_MS) {
                    DeepSeekClient.complete(
                        apiKey = prefs.apiKey,
                        // Checkpoints always use the fast model without thinking so the JSON answer
                        // comes back within ~3 s while the workout keeps running.
                        model = AiModels.FLASH,
                        messages = messages,
                        maxTokens = 450,
                        connectTimeoutMs = 2_000,
                        readTimeoutMs = 3_500,
                    )
                }
            }.onFailure { failure = it }.getOrNull()
            val latency = SystemClock.elapsedRealtime() - startedAt
            if (isSaving || epoch != aiEpoch || planRev != planRevision) return@launch
            val parsed = result?.let { AiFollowCoach.parseResponse(ctx, it.content, latency) }
            val decision = if (parsed != null) {
                parsed
            } else {
                val reason = when {
                    failure != null ->
                        (failure as? DeepSeekException)?.userMessage ?: Loc.tr("网络错误")
                    result == null -> Loc.tr("请求超时 {0} 秒", "%.1f".format(latency / 1000.0))
                    else -> Loc.tr("AI 回复无法解析")
                }
                AiFollowCoach.localFallback(ctx, latency).copy(reason = reason)
            }
            if (result != null && parsed != null) {
                runCatching {
                    app.aiSettings.recordUsage(result.usage.promptTokens, result.usage.completionTokens, AiModels.FLASH)
                }
            }
            applyAiDecision(phaseIndex, epoch, planRev, checkpoint, decision, crossKey)
        }
    }

    private fun buildAiContext(s: WorkoutState.Active, checkpoint: String, crossKey: CrossRoundKey?): AiFollowContext {
        val phase = s.current
        val isHard = phase.zone == ZoneSlot.HARD
        val bounds = if (!isHard) recoveryCapBounds(phase.durationSeconds, s.aiFollow) else null
        val budgetRemaining = hardBudgetRemainingFor(s)
        val allowExtend = isHard &&
            s.currentIndex != lastHardIndex &&
            s.aiExtendCount < AI_MAX_EXTENDS_PER_ROUND &&
            budgetRemaining > 0
        val snapshot = crossKey?.let {
            buildCrossRoundSnapshot(
                records = recordedRecords.toList(),
                samples = recordedSamples.toList(),
                maxHr = s.maxHr,
                plan = s.plan,
                currentIndex = s.currentIndex,
                currentPhaseElapsedSec = s.phaseElapsedSeconds,
                currentRecoveryCapSec = s.aiTargetSeconds,
                hardCaps = hardCapBySortOrder.toMap(),
                settings = s.aiFollow,
                policy = s.aiPolicy,
                originalRoundsTotal = blockRoundsOriginal,
                budgetRemainingSec = budgetRemaining,
                zones = s.zones,
            )
        }
        val fresh = s.hrFresh && s.currentBpm != null
        val bpm = if (fresh) s.currentBpm else null
        val peakDrop = if (!isHard) s.lastHardPeakBpm?.let { p -> bpm?.let { p - it } } else null
        val currentRoundEntry = if (!isHard) {
            snapshot?.previousRounds?.lastOrNull { it.round == (phase.roundIndex ?: 0) }
        } else null
        val remaining = when {
            isHard -> (s.aiTargetSeconds - s.effectiveSeconds).coerceAtLeast(0)
            else -> (s.aiTargetSeconds - s.phaseElapsedSeconds).coerceAtLeast(0)
        }
        return AiFollowContext(
            zone = if (isHard) "hard" else "recovery",
            checkpoint = checkpoint,
            round = phase.roundIndex ?: 1,
            rounds = phase.totalRounds ?: 1,
            targetSec = s.aiTargetSeconds,
            effectiveSec = if (isHard) s.effectiveSeconds else s.phaseElapsedSeconds,
            elapsedSec = s.phaseElapsedSeconds,
            currentBpm = bpm,
            peakBpm = if (isHard) s.hardPeakBpm else s.lastHardPeakBpm,
            recoveryDropBpm = peakDrop,
            // 1 Hz sampling: the last 60 points are the last ~60 seconds (was 12 points before).
            hrTrend = recordedSamples.takeLast(60).map { it.bpm },
            thresholdBpm = HrMath.bpm(s.maxHr, s.hardThresholdPct),
            zoneHighBpm = HrMath.bpm(
                s.maxHr,
                s.effectiveZones.first { it.slot == if (isHard) ZoneSlot.HARD else ZoneSlot.RECOVERY }.highPct,
            ),
            maxSec = if (isHard) s.hardCapSeconds else (bounds?.last ?: s.aiTargetSeconds),
            adjustLimitSec = if (isHard) {
                aiWorkAdjustLimit(phase.durationSeconds, s.aiFollow)
            } else {
                aiRecoveryAdjustLimit(phase.durationSeconds, s.aiFollow)
            },
            recentAdjustments = recentAiAdjustments.takeLast(6),
            totalElapsedSec = s.elapsedSeconds,
            plannedTotalSec = s.plan.sumOf { it.durationSeconds },
            allowExtend = allowExtend,
            budgetRemainingSec = budgetRemaining,
            minRecoverySec = if (isHard) 0 else aiMinRecoverySeconds(phase.durationSeconds, s.aiFollow),
            firstHardBout = isHard && recordedRecords.none { it.zoneKey == ZoneSlot.HARD.key },
            currentBpmFresh = fresh,
            checkpointElapsedSec = s.phaseElapsedSeconds,
            remainingSec = remaining,
            peakToCurrentDropBpm = peakDrop,
            recoveryStartDrop30Bpm = currentRoundEntry?.recoveryDrop30Bpm,
            recoveryStartDrop60Bpm = currentRoundEntry?.recoveryDrop60Bpm,
            previousRounds = snapshot?.previousRounds.orEmpty(),
            remainingPlan = snapshot?.remainingPlan ?: dev.bri.polarbear.ai.RemainingPlanContext(),
            canAdjustRemainingPlan = crossKey != null && snapshot != null,
        )
    }

    private fun applyAiDecision(
        phaseIndex: Int,
        epoch: Int,
        planRev: Int,
        checkpoint: String,
        decision: AiFollowDecision,
        crossKey: CrossRoundKey?,
    ) {
        if (isSaving || epoch != aiEpoch || planRev != planRevision) return
        val s = _state.value as? WorkoutState.Active ?: return
        if (s.currentIndex != phaseIndex) return
        if (s.aiPendingCheckpoint != checkpoint) return
        val phase = s.current
        val isHard = phase.zone == ZoneSlot.HARD
        if (!isHard && phase.zone != ZoneSlot.RECOVERY) {
            _state.value = s.copy(aiThinking = false, aiPendingCheckpoint = null)
            return
        }
        val liveKey = crossRoundKey(recordedRecords, s.plan, s.currentIndex)
        if (crossKey != null && liveKey == crossKey) crossRoundEvaluated += crossKey
        val allowPlanKey = crossKey != null && liveKey == crossKey
        val planRequest = decision.remainingPlan?.takeIf { decision.source == "AI" }

        val workLimit = aiWorkAdjustLimit(phase.durationSeconds, s.aiFollow)
        val hardBudgetBefore = hardBudgetRemainingFor(s)
        val freshInZone = s.hrFresh && s.currentBpm != null && s.currentBpm >= s.bpmLow
        val canExtendNow = isHard && decision.action == "extend" && s.currentIndex != lastHardIndex &&
            s.aiExtendCount < AI_MAX_EXTENDS_PER_ROUND && hardBudgetBefore > 0 && freshInZone
        val requestedExtend = if (canExtendNow) decision.addSeconds.coerceIn(5, workLimit) else 0
        val extendRoom = if (canExtendNow) {
            (minOf(s.hardCapSeconds, s.aiTargetSeconds + hardBudgetBefore) - s.aiTargetSeconds).coerceAtLeast(0)
        } else 0
        val reservedExtend = minOf(requestedExtend, extendRoom).coerceAtLeast(0)

        var planResult: CrossRoundPlanResult? = null
        var planLines: List<String> = emptyList()
        var planApplied = false
        var comboConflict = false
        if (planRequest != null) {
            val blockId = crossKey?.blockId
            when {
                !allowPlanKey || blockId == null ->
                    planLines = listOf(Loc.tr("剩余计划未执行：当前阶段已变化或不在可调整范围"))
                !(s.hrFresh && s.currentBpm != null) ->
                    planLines = listOf(Loc.tr("剩余计划未执行：当前心率读数不新鲜"))
                else -> {
                    val res = computeRemainingPlanChange(
                        plan = s.plan,
                        currentIndex = s.currentIndex,
                        blockId = blockId,
                        policy = s.aiPolicy,
                        settings = s.aiFollow,
                        originalRoundsTotal = blockRoundsOriginal,
                        budgetRemainingSec = (hardBudgetBefore - reservedExtend).coerceAtLeast(0),
                        maxHr = s.maxHr,
                        zones = s.zones,
                        adj = planRequest,
                    )
                    planResult = res
                    planLines = res.lines
                    val addConflict = planRequest.addRounds > 0 && res.requestedAddRounds > 0 &&
                        res.addedRounds < res.requestedAddRounds && reservedExtend > 0
                    if (addConflict) {
                        comboConflict = true
                        planLines = res.lines + Loc.tr("当前段加时与加轮共用预算，组合调整未执行")
                    } else {
                        planApplied = res.changed
                    }
                    if (planLines.isEmpty() && !planApplied) planLines = listOf(Loc.tr("剩余计划保持不变"))
                }
            }
        }
        val effectiveDecision = if (comboConflict) {
            decision.copy(action = if (isHard) "hold" else "wait", addSeconds = 0, remainingPlan = null)
        } else decision

        var baseState = s
        if (planApplied && planResult != null) {
            val res = planResult
            plan = res.newPlan
            lastHardIndex = plan.indexOfLast { it.zone == ZoneSlot.HARD }
            blockRoundsTotal += res.addedRounds - res.removedRounds
            aiPolicyUsed = res.policy
            baseState = s.copy(
                plan = res.newPlan,
                totalDurationSeconds = res.newPlan.sumOf { it.durationSeconds },
                segments = buildSegments(),
                aiPolicy = res.policy,
                aiChat = expirePendingCards(s.aiChat),
            )
            planRevision += 1
            aiEpoch += 1
            pendingChatActions.clear()
            if (planLines.isNotEmpty()) recentAiAdjustments.addAll(planLines)
        }

        val requestedRounds = planRequest != null && (planRequest.addRounds > 0 || planRequest.removeRounds > 0)
        val changedRounds = planApplied && ((planResult?.addedRounds ?: 0) > 0 || (planResult?.removedRounds ?: 0) > 0)
        val oldTotal = planResult?.oldBlockTotal ?: crossKey?.blockId?.let { bid ->
            s.plan.filter { it.blockId == bid }.firstOrNull()?.totalRounds
        } ?: 0
        val newTotal = if (planApplied) planResult?.newBlockTotal ?: oldTotal else oldTotal
        val planBlocked = planRequest != null && !planApplied
        val partialPlan = planApplied && planResult?.clipped == true
        val currentActionVisible = effectiveDecision.action != "hold" && effectiveDecision.action != "wait"
        val finalLabel = when {
            comboConflict -> Loc.tr("未执行")
            planBlocked && currentActionVisible -> decision.label
            planBlocked -> if (requestedRounds) Loc.tr("未改轮") else Loc.tr("剩余计划未调整")
            planApplied && !currentActionVisible -> when {
                changedRounds -> Loc.tr("轮次 {0} → {1}", oldTotal, newTotal)
                else -> Loc.tr("调整后续计划")
            }
            else -> decision.label
        }
        val finalHeadline = when {
            comboConflict -> planLines.lastOrNull() ?: Loc.tr("组合调整未执行")
            planBlocked -> planLines.firstOrNull() ?: Loc.tr("剩余计划未调整")
            partialPlan -> planResult?.lines?.firstOrNull() ?: decision.headline
            planApplied && decision.headline.isBlank() -> planLines.firstOrNull() ?: Loc.tr("已调整剩余计划")
            else -> decision.headline
        }
        val finalSay = when {
            comboConflict || planBlocked || partialPlan -> ""
            planApplied && decision.say.isBlank() -> when {
                changedRounds -> Loc.tr("后续轮次调整为 {0} 轮", newTotal)
                else -> Loc.tr("已调整后续计划")
            }
            else -> decision.say
        }
        val finalReason = if (comboConflict || planBlocked) {
            listOfNotNull(decision.reason, planLines.firstOrNull()).joinToString("；")
        } else decision.reason
        val aiAnswered = decision.source == "AI"
        val ui = AiDecisionUi(
            zone = if (isHard) "hard" else "recovery",
            rounds = phase.totalRounds ?: 0,
            round = phase.roundIndex ?: 0,
            label = finalLabel,
            headline = finalHeadline,
            say = finalSay,
            source = decision.source,
            latencyMs = decision.latencyMs,
            checkpointLabel = AiFollowCoach.checkpointLabel(checkpoint),
            atMillis = System.currentTimeMillis(),
            reason = finalReason,
        )
        val chatCard = AiChatItem(
            id = nextChatId(),
            role = "ai",
            kind = "checkpoint",
            source = decision.source,
            label = finalLabel,
            text = finalHeadline,
            headline = finalHeadline,
            say = finalSay,
            latencyMs = decision.latencyMs,
            reason = finalReason,
            checkpointLabel = ui.checkpointLabel,
            zone = ui.zone,
            round = ui.round,
            rounds = ui.rounds,
            atMillis = ui.atMillis,
            execLines = planLines,
        )
        val roundUpdate = if (requestedRounds) {
            val currentRound = phase.roundIndex ?: 0
            val oldFuture = (oldTotal - currentRound).coerceAtLeast(0)
            val newFuture = (newTotal - currentRound).coerceAtLeast(0)
            val title = if (changedRounds) Loc.tr("剩余 {0} → {1} 轮（本组 {2} → {3}）", oldFuture, newFuture, oldTotal, newTotal)
            else Loc.tr("未改轮 · 轮次保持不变")
            val localLine = planResult?.roundDetail?.takeIf { it.isNotBlank() }
                ?: planLines.firstOrNull()
                ?: Loc.tr("本地轮次或高强预算不允许本次调整")
            val explanation = if (changedRounds) {
                listOf(localLine, finalHeadline.trim()).filter { it.isNotBlank() && it != localLine }.joinToString("\n")
                    .ifBlank { localLine }
            } else localLine
            LiveRoundAdjustment(
                title,
                explanation,
                blocked = !changedRounds,
                blockId = planResult?.changedBlock ?: crossKey?.blockId,
            )
        } else baseState.roundAdjustment
        val updated = baseState.copy(
            aiThinking = false,
            aiPendingCheckpoint = null,
            aiDecision = ui,
            aiMessages = (baseState.aiMessages + ui).takeLast(40),
            aiChat = (baseState.aiChat + chatCard).takeLast(80),
            aiOnline = aiAnswered,
            aiOfflineReason = if (aiAnswered) null else finalReason,
            aiLatencyMs = if (aiAnswered) decision.latencyMs else 0L,
            roundAdjustment = roundUpdate,
        )

        if (isHard) {
            val cap = baseState.hardCapSeconds
            val workLimitNow = aiWorkAdjustLimit(phase.durationSeconds, baseState.aiFollow)
            when (effectiveDecision.action) {
                "extend" -> {
                    val budgetLeft = hardBudgetRemainingFor(baseState)
                    // Local re-validation: a fresh in-zone reading is required; stale or low HR
                    // cannot earn extra work from a model suggestion.
                    val freshInZoneNow = baseState.hrFresh && baseState.currentBpm != null &&
                        baseState.currentBpm >= baseState.bpmLow
                    val canExtend = baseState.currentIndex != lastHardIndex &&
                        baseState.aiExtendCount < AI_MAX_EXTENDS_PER_ROUND &&
                        budgetLeft > 0 && freshInZoneNow
                    val add = effectiveDecision.addSeconds.coerceIn(5, workLimitNow)
                    val newTarget = if (canExtend) {
                        (baseState.aiTargetSeconds + add).coerceAtMost(
                            minOf(cap, baseState.aiTargetSeconds + budgetLeft),
                        )
                    } else {
                        baseState.aiTargetSeconds
                    }
                    if (canExtend && newTarget > baseState.aiTargetSeconds) {
                        val applied = newTarget - baseState.aiTargetSeconds
                        val next = updated.copy(
                            aiTargetSeconds = newTarget,
                            aiAdjustSeconds = newTarget - baseState.aiInitialSeconds,
                            remainingSeconds = (newTarget - baseState.effectiveSeconds).coerceAtLeast(0),
                            aiSource = decision.source,
                            // Clear CP_TARGET so reaching the new target triggers a fresh checkpoint:
                            // the coach may extend once more (up to AI_MAX_EXTENDS_PER_ROUND), then it
                            // stops extending and the round finishes.
                            aiCpMask = baseState.aiCpMask and CP_TARGET.inv(),
                            aiExtendCount = baseState.aiExtendCount + 1,
                            aiSessionAddedSeconds = baseState.aiSessionAddedSeconds + applied,
                        )
                        recentAiAdjustments += Loc.tr("第 {0} 轮 追加 {1} 秒", phase.roundIndex ?: 1, applied)
                        _state.value = next
                        if (!baseState.isPaused && finalSay.isNotBlank()) app.voiceCoach.announce(finalSay)
                    } else {
                        val met = baseState.effectiveSeconds >= baseState.aiTargetSeconds
                        if (met) {
                            aiEpoch += 1
                            _state.value = updated
                            finishCurrentPhase(
                                updated,
                                status = "COMPLETED",
                                actualSeconds = baseState.phaseElapsedSeconds,
                                effectiveSeconds = baseState.effectiveSeconds,
                                prefix = Loc.tr("达标，"),
                            )
                        } else {
                            // The extension could not be granted (last round / extend count used up /
                            // budget gone / stale or low HR). Never cut the round short because of a
                            // rejected extension: keep the current target and let it run to its cap.
                            val why = when {
                                baseState.currentIndex == lastHardIndex -> Loc.tr("最后一轮不追加，保持当前目标")
                                baseState.aiExtendCount >= AI_MAX_EXTENDS_PER_ROUND -> Loc.tr("本轮追加次数已用完，保持当前目标")
                                budgetLeft <= 0 -> Loc.tr("本场高强时长预算已用完，保持当前目标")
                                else -> Loc.tr("心率读数不新鲜或未在有效区，本次不追加，保持当前目标")
                            }
                            val held = updated.copy(
                                aiDecision = ui.copy(label = Loc.tr("未追加"), headline = why, say = why),
                                aiMessages = (updated.aiMessages.dropLast(1) + ui.copy(label = Loc.tr("未追加"), headline = why, say = why)).takeLast(40),
                                aiChat = updated.aiChat.map {
                                    if (it.id == chatCard.id) it.copy(label = Loc.tr("未追加"), headline = why, text = why, say = why) else it
                                },
                            )
                            _state.value = held
                            if (!baseState.isPaused) app.voiceCoach.announce(why)
                        }
                    }
                }
                "shorten" -> {
                    val cut = abs(effectiveDecision.addSeconds).coerceIn(5, workLimitNow)
                    val newTarget = (baseState.aiTargetSeconds - cut).coerceAtLeast(1)
                    val next = updated.copy(
                        aiTargetSeconds = newTarget,
                        aiAdjustSeconds = newTarget - baseState.aiInitialSeconds,
                        aiSource = decision.source,
                    )
                    recentAiAdjustments += Loc.tr("第 {0} 轮 提前 {1} 秒收", phase.roundIndex ?: 1, cut)
                    aiEpoch += 1
                    _state.value = next
                    finishCurrentPhase(
                        next,
                        status = "EARLY_FINISH",
                        actualSeconds = baseState.phaseElapsedSeconds,
                        effectiveSeconds = baseState.effectiveSeconds,
                        prefix = "",
                    )
                }
                "finish" -> {
                    aiEpoch += 1
                    _state.value = updated
                    val met = baseState.effectiveSeconds >= baseState.aiTargetSeconds
                    finishCurrentPhase(
                        updated,
                        status = if (met) "COMPLETED" else "EARLY_FINISH",
                        actualSeconds = baseState.phaseElapsedSeconds,
                        effectiveSeconds = baseState.effectiveSeconds,
                        // A finish from the lagging checkpoint may come before the target is met.
                        prefix = if (met) Loc.tr("达标，") else "",
                    )
                }
                else -> { // hold
                    _state.value = updated
                    if (finalSay.isNotBlank() && !baseState.isPaused) {
                        app.voiceCoach.announce(finalSay)
                    }
                }
            }
            return
        }

        // Recovery phase: AI only moves the recovery cap (early exit stays a local realtime rule).
        val template = phase.durationSeconds
        val bounds = recoveryCapBounds(template, baseState.aiFollow)
        val recLimit = aiRecoveryAdjustLimit(template, baseState.aiFollow)
        val current = baseState.aiTargetSeconds
        when (effectiveDecision.action) {
            "extend_recovery" -> {
                val add = abs(effectiveDecision.addSeconds).coerceIn(10, recLimit)
                val newCap = (current + add).coerceAtMost(bounds.last)
                if (newCap > current) {
                    val next = updated.copy(
                        aiTargetSeconds = newCap,
                        aiAdjustSeconds = newCap - template,
                        remainingSeconds = (newCap - baseState.phaseElapsedSeconds).coerceAtLeast(0),
                        aiSource = decision.source,
                    )
                    recentAiAdjustments += Loc.tr("第 {0} 轮后 恢复上限 +{1} 秒", phase.roundIndex ?: 1, newCap - current)
                    _state.value = next
                    if (!baseState.isPaused && finalSay.isNotBlank()) app.voiceCoach.announce(finalSay)
                } else {
                    _state.value = updated
                }
            }
            "shorten_recovery" -> {
                val cut = abs(effectiveDecision.addSeconds).coerceIn(10, recLimit)
                val newCap = (current - cut).coerceAtLeast(bounds.first)
                // Shortening only moves the planned time limit; it must never finish the phase
                // from the AI callback and can never be used as proof that recovery was reached.
                // The local tick keeps requiring a fresh reading + the drop/stable rule for early
                // exit, and the new cap only takes effect if it is still in the future.
                if (newCap < current && newCap > baseState.phaseElapsedSeconds) {
                    val next = updated.copy(
                        aiTargetSeconds = newCap,
                        aiAdjustSeconds = newCap - template,
                        remainingSeconds = (newCap - baseState.phaseElapsedSeconds).coerceAtLeast(0),
                        aiSource = decision.source,
                    )
                    recentAiAdjustments += Loc.tr("第 {0} 轮后 恢复上限 −{1} 秒", phase.roundIndex ?: 1, current - newCap)
                    _state.value = next
                    if (!baseState.isPaused && finalSay.isNotBlank()) app.voiceCoach.announce(finalSay)
                } else {
                    _state.value = updated
                }
            }
            else -> { // wait
                _state.value = updated
                if (planApplied && finalSay.isNotBlank() && !baseState.isPaused) {
                    app.voiceCoach.announce(finalSay)
                }
            }
        }
    }

    /** Local heart-rate callout every 30 s / 45 s in AI follow mode (standard / detailed voice). */
    private fun maybeSpeakHeartRate(s: WorkoutState.Active, actual: Int) {
        if (s.isPaused || s.current.zone == ZoneSlot.EASY) return
        val interval = when (s.aiFollow.voiceLevel) {
            AiVoiceLevel.QUIET -> 0
            AiVoiceLevel.STANDARD -> 45
            AiVoiceLevel.DETAILED -> 30
        }
        if (interval <= 0 || actual <= 0 || actual % interval != 0) return
        val bpm = s.currentBpm ?: return
        val now = SystemClock.elapsedRealtime()
        if (now - lastHrVoiceAt < 20_000L) return
        val detailed = s.aiFollow.voiceLevel == AiVoiceLevel.DETAILED
        val cue = when (s.current.zone) {
            ZoneSlot.HARD -> {
                val lo = s.bpmLow
                val hi = s.bpmHigh
                when {
                    s.timedShortInterval -> Loc.tr("心率 {0}", bpm)
                    bpm < lo -> Loc.tr("心率 {0}，还差 {1} 拍到有效区", bpm, lo - bpm)
                    bpm > hi -> Loc.tr("心率 {0}，偏高，放慢一点", bpm)
                    detailed -> Loc.tr("心率 {0}，在有效区，已累计 {1}，还差 ", bpm, spokenDuration(s.effectiveSeconds)) +
                        spokenDuration((s.aiTargetSeconds - s.effectiveSeconds).coerceAtLeast(0))
                    else -> Loc.tr("心率 {0}，在有效区", bpm)
                }
            }
            ZoneSlot.AEROBIC -> if (detailed) Loc.tr("心率 {0}，已在区 {1}", bpm, spokenDuration(s.effectiveSeconds)) else null
            ZoneSlot.RECOVERY -> {
                val drop = s.lastHardPeakBpm?.let { it - bpm }
                if (detailed) {
                    val dropText = if (drop != null) Loc.tr("回落 {0} 拍，", drop) else ""
                    Loc.tr("心率 {0}，{1}已恢复 {2}", bpm, dropText, spokenDuration(s.phaseElapsedSeconds))
                } else if (drop != null) {
                    Loc.tr("心率 {0}，回落 {1} 拍", bpm, drop)
                } else {
                    Loc.tr("心率 {0}", bpm)
                }
            }
            else -> null
        }
        if (cue != null) {
            app.voiceCoach.announce(cue)
            lastHrVoiceAt = now
        }
    }

    // -----------------------------------------------------------------------
    // AI coach chat (text / voice-to-text) + bounded in-session plan changes
    // -----------------------------------------------------------------------

    /** UI tells the view model when the chat panel is visible (unread badge, silent replies). */
    fun onChatPanelOpen() {
        chatPanelOpen = true
        val s = _state.value as? WorkoutState.Active ?: return
        if (s.aiUnread != 0) _state.value = s.copy(aiUnread = 0)
    }

    fun onChatPanelClose() {
        chatPanelOpen = false
    }

    /** The user sent a chat message (typed, quick chip or confirmed voice-to-text). */
    fun sendChatMessage(raw: String) {
        if (isSaving) return
        val text = raw.trim().replace(Regex("\\s+"), " ").take(200)
        if (text.isEmpty()) return
        val s = _state.value as? WorkoutState.Active ?: return
        if (!s.isAi || s.aiChatBusy) return
        val now = System.currentTimeMillis()
        val item = AiChatItem(id = nextChatId(), role = "user", text = text, atMillis = now, kind = "user")
        val marked = s.copy(aiChat = (s.aiChat + item).takeLast(80), aiChatBusy = true, aiUnread = 0)
        _state.value = marked
        chatHistory += "user" to text
        while (chatHistory.size > 12) chatHistory.removeAt(0)
        launchChatRequest(marked, userText = text, proactiveReason = null, phaseIndex = marked.currentIndex)
    }

    /** User tapped [就按这个改] on a coach proposal. */
    fun confirmAiAction(id: Long) {
        if (isSaving) return
        val s = _state.value as? WorkoutState.Active ?: return
        val item = s.aiChat.firstOrNull { it.id == id && it.pending } ?: return
        val pending = pendingChatActions.remove(id) ?: return
        // A card only applies to the exact session state it was proposed for. If the phase,
        // plan/policy or request epoch moved on, the card is expired instead of being applied
        // to the wrong phase or based on stale numbers.
        val stillValid = pending.epoch == aiEpoch &&
            pending.planRevision == planRevision &&
            pending.phaseIndex == s.currentIndex
        if (!stillValid) {
            val replaced = s.aiChat.map {
                if (it.id == id) it.copy(
                    pending = false,
                    label = Loc.tr("已失效"),
                    execLines = listOf(Loc.tr("训练状态已变化，请重新让教练调整")),
                    say = "",
                ) else it
            }
            _state.value = s.copy(aiChat = replaced)
            return
        }
        val outcome = applyChatAdjustment(pending.adjustment, pending.phaseIndex, item.text)
        val cur = _state.value as? WorkoutState.Active ?: return
        val say = pending.say.ifBlank { outcome.say }
        val ok = outcome.appliedCount > 0
        val replaced = cur.aiChat.map {
            if (it.id == id) it.copy(
                pending = false,
                label = if (ok) Loc.tr("已执行 · {0} 项", outcome.appliedCount) else Loc.tr("未执行"),
                execLines = if (outcome.lines.isEmpty()) listOf(Loc.tr("没有可执行的改动，计划不变")) else outcome.lines,
                say = if (ok) say else "",
            ) else it
        }
        _state.value = cur.copy(
            aiChat = replaced,
            aiEndOffer = cur.aiEndOffer || outcome.endOffer,
            aiUnread = 0,
        )
        if (ok) {
            chatHistory += "ai" to (Loc.tr("（已确认）") + item.text)
            while (chatHistory.size > 12) chatHistory.removeAt(0)
            if (!cur.isPaused && say.isNotBlank()) app.voiceCoach.announce(say)
        }
    }

    /** User tapped [不用，继续] on a coach proposal. */
    fun declineAiAction(id: Long) {
        val s = _state.value as? WorkoutState.Active ?: return
        if (s.aiChat.none { it.id == id && it.pending }) return
        pendingChatActions.remove(id)
        val replaced = s.aiChat.map {
            if (it.id == id) it.copy(pending = false, label = Loc.tr("已取消"), execLines = listOf(Loc.tr("已取消，计划不变")), say = "") else it
        }
        _state.value = s.copy(aiChat = replaced)
    }

    private fun nextChatId(): Long = ++chatSeq

    private fun zoneKey(s: WorkoutState.Active): String = when (s.current.zone) {
        ZoneSlot.HARD -> "hard"
        ZoneSlot.AEROBIC -> "aerobic"
        ZoneSlot.RECOVERY -> "recovery"
        else -> "easy"
    }

    private fun launchChatRequest(
        s: WorkoutState.Active,
        userText: String?,
        proactiveReason: String?,
        phaseIndex: Int,
    ) {
        val prefs = app.aiSettings.settings.value
        if (!aiReady || !s.aiFollow.aiEnabled || !prefs.hasKey) {
            val reason = when {
                !s.aiFollow.aiEnabled -> Loc.tr("AI 调整已关闭")
                !prefs.hasKey -> Loc.tr("未配置 API Key")
                else -> Loc.tr("AI 未就绪")
            }
            if (proactiveReason != null) {
                val cur = _state.value as? WorkoutState.Active
                if (cur != null) _state.value = cur.copy(aiChatBusy = false)
            } else {
                appendChatReply(s, AiCoachChat.localFailure(reason), proactiveReason = null, phaseIndex = phaseIndex)
            }
            return
        }
        val ctx = buildChatContext(s, userText, proactiveReason)
        val messages = AiCoachChat.buildMessages(ctx)
        val model = AiModels.FLASH
        val epoch = aiEpoch
        val planRev = planRevision
        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            var failure: Throwable? = null
            val result = runCatching {
                withTimeoutOrNull(AI_CHAT_TIMEOUT_MS) {
                    DeepSeekClient.complete(
                        apiKey = prefs.apiKey,
                        model = model,
                        messages = messages,
                        maxTokens = 300,
                        connectTimeoutMs = 2_500,
                        readTimeoutMs = 8_000,
                    )
                }
            }.onFailure { failure = it }.getOrNull()
            val latency = SystemClock.elapsedRealtime() - startedAt
            if (isSaving || epoch != aiEpoch || planRev != planRevision) {
                val cur = _state.value as? WorkoutState.Active
                if (cur != null && cur.aiChatBusy) _state.value = cur.copy(aiChatBusy = false)
                return@launch
            }
            val cur = _state.value as? WorkoutState.Active ?: return@launch
            if (proactiveReason != null && cur.currentIndex != phaseIndex) {
                _state.value = cur.copy(aiChatBusy = false)
                return@launch
            }
            val parsed = result?.let { AiCoachChat.parseResponse(ctx, it.content, latency) }
            val reason = when {
                failure != null -> (failure as? DeepSeekException)?.userMessage ?: Loc.tr("网络错误")
                result == null -> Loc.tr("请求超时 {0} 秒", "%.1f".format(latency / 1000.0))
                else -> Loc.tr("AI 回复无法解析")
            }
            val reply = when {
                parsed != null -> parsed
                proactiveReason != null -> AiCoachChat.localProactive(ctx, latency)
                else -> AiCoachChat.localFailure(reason, latency)
            }
            if (result != null && parsed != null) {
                runCatching {
                    app.aiSettings.recordUsage(result.usage.promptTokens, result.usage.completionTokens, model)
                }
            }
            appendChatReply(cur, reply, proactiveReason = proactiveReason, phaseIndex = phaseIndex)
        }
    }

    private fun appendChatReply(
        s: WorkoutState.Active,
        reply: AiChatReply,
        proactiveReason: String?,
        phaseIndex: Int,
    ) {
        val now = System.currentTimeMillis()
        val cur0 = _state.value as? WorkoutState.Active ?: return
        val cur = cur0.copy(aiChatBusy = false)
        val isProactive = proactiveReason != null
        val online = if (isProactive) cur.aiOnline else (reply.source == "AI")
        val offlineReason = if (isProactive) cur.aiOfflineReason else reply.reason
        val latency = if (isProactive) cur.aiLatencyMs else if (reply.source == "AI") reply.latencyMs else 0L
        val round = cur.current.roundIndex ?: 0
        val rounds = cur.current.totalRounds ?: 0

        // Proposal waiting for a tap: preview what would change, apply only after confirmation.
        if (reply.adjustment != null && reply.confirm) {
            val preview = previewAdjustment(cur, reply.adjustment, phaseIndex)
            if (preview.isNotEmpty()) {
                val id = nextChatId()
                pendingChatActions[id] = PendingChatAction(
                    adjustment = reply.adjustment,
                    say = reply.say,
                    phaseIndex = phaseIndex,
                    epoch = aiEpoch,
                    planRevision = planRevision,
                )
                val item = AiChatItem(
                    id = id,
                    role = "ai",
                    kind = if (isProactive) "proactive" else "chat",
                    source = reply.source,
                    label = if (isProactive) Loc.tr("主动提醒 · 等你确认") else Loc.tr("建议 · 等你确认"),
                    text = reply.text,
                    atMillis = now,
                    say = reply.say,
                    latencyMs = reply.latencyMs,
                    reason = reply.reason,
                    execLines = preview,
                    pending = true,
                    endOffer = reply.endWorkout,
                    zone = zoneKey(cur),
                    round = round,
                    rounds = rounds,
                )
                _state.value = cur.copy(
                    aiChat = (cur.aiChat + item).takeLast(80),
                    aiUnread = if (chatPanelOpen) 0 else cur.aiUnread + 1,
                    aiEndOffer = cur.aiEndOffer || reply.endWorkout,
                    aiOnline = online,
                    aiOfflineReason = offlineReason,
                    aiLatencyMs = latency,
                )
                chatHistory += "ai" to reply.text
                while (chatHistory.size > 12) chatHistory.removeAt(0)
                if (!cur.isPaused && reply.say.isNotBlank()) app.voiceCoach.announce(reply.say)
                return
            }
        }

        // Clear instruction: apply right away against the latest state.
        if (reply.adjustment != null && !reply.confirm) {
            val outcome = applyChatAdjustment(reply.adjustment, phaseIndex, reply.text)
            val cur2 = _state.value as? WorkoutState.Active ?: return
            val say = reply.say.ifBlank { if (outcome.appliedCount > 0) Loc.tr("已按你说的调整好了") else "" }
            val ok = outcome.appliedCount > 0
            val label = when {
                ok -> Loc.tr("已执行 · {0} 项", outcome.appliedCount)
                reply.source == "LOCAL" -> Loc.tr("未执行")
                else -> reply.title.ifBlank { Loc.tr("未改动") }
            }
            val item = AiChatItem(
                id = nextChatId(),
                role = "ai",
                kind = "chat",
                source = reply.source,
                label = label,
                text = reply.text,
                atMillis = now,
                say = say,
                latencyMs = reply.latencyMs,
                reason = reply.reason,
                execLines = if (ok && outcome.lines.isEmpty()) emptyList() else outcome.lines,
                endOffer = outcome.endOffer,
                zone = zoneKey(cur2),
                round = cur2.current.roundIndex ?: 0,
                rounds = cur2.current.totalRounds ?: 0,
            )
            _state.value = cur2.copy(
                aiChat = (cur2.aiChat + item).takeLast(80),
                aiChatBusy = false,
                aiUnread = if (chatPanelOpen) 0 else cur2.aiUnread + 1,
                aiEndOffer = cur2.aiEndOffer || outcome.endOffer,
                aiOnline = online,
                aiOfflineReason = offlineReason,
                aiLatencyMs = latency,
            )
            chatHistory += "ai" to reply.text
            while (chatHistory.size > 12) chatHistory.removeAt(0)
            if (!cur2.isPaused && say.isNotBlank()) app.voiceCoach.announce(say)
            return
        }

        // Plain reply / failure / end offer.
        val label = when {
            reply.endWorkout -> Loc.tr("建议停止")
            reply.source == "LOCAL" -> Loc.tr("未执行")
            else -> reply.title.ifBlank { Loc.tr("回复") }
        }
        val item = AiChatItem(
            id = nextChatId(),
            role = "ai",
            kind = if (isProactive) "proactive" else "chat",
            source = reply.source,
            label = label,
            text = reply.text,
            atMillis = now,
            say = reply.say,
            latencyMs = reply.latencyMs,
            reason = reply.reason,
            endOffer = reply.endWorkout,
            zone = zoneKey(cur),
            round = round,
            rounds = rounds,
        )
        _state.value = cur.copy(
            aiChat = (cur.aiChat + item).takeLast(80),
            aiUnread = if (chatPanelOpen) 0 else cur.aiUnread + 1,
            aiEndOffer = cur.aiEndOffer || reply.endWorkout,
            aiOnline = online,
            aiOfflineReason = offlineReason,
            aiLatencyMs = latency,
        )
        chatHistory += "ai" to reply.text
        while (chatHistory.size > 12) chatHistory.removeAt(0)
        if (!cur.isPaused && reply.say.isNotBlank()) app.voiceCoach.announce(reply.say)
    }

    /** Local heart-rate trigger: coach starts the conversation once per round (2 min cooldown). */
    private fun maybeTriggerProactive(s: WorkoutState.Active, reason: String): Boolean {
        if (!s.isAi || isSaving || s.aiChatBusy || s.aiThinking || s.aiPendingCheckpoint != null ||
            s.aiAerobicOffer != null
        ) return false
        if (s.aiChat.any { it.pending }) return false
        if (lastProactivePhaseIndex == s.currentIndex) return false
        if (SystemClock.elapsedRealtime() - lastProactiveAt < AI_PROACTIVE_COOLDOWN_MS) return false
        lastProactivePhaseIndex = s.currentIndex
        lastProactiveAt = SystemClock.elapsedRealtime()
        val marked = s.copy(aiChatBusy = true)
        _state.value = marked
        launchChatRequest(marked, userText = null, proactiveReason = reason, phaseIndex = marked.currentIndex)
        return true
    }

    private fun buildChatContext(
        s: WorkoutState.Active,
        userText: String?,
        proactiveReason: String?,
    ): AiChatContext {
        val phase = s.current
        val isHard = phase.zone == ZoneSlot.HARD
        val isRec = phase.zone == ZoneSlot.RECOVERY
        val isAero = phase.zone == ZoneSlot.AEROBIC
        val aeroZone = s.effectiveZones.first { it.slot == ZoneSlot.AEROBIC }
        val userHigh = s.zones.first { it.slot == ZoneSlot.HARD }.highPct
        val effHigh = if (isAero) aeroZone.highPct else (s.aiPolicy.hrHighPct ?: userHigh)
        val baseLow = s.aiFollow.effectivePct(s.zones)
        val effLowHard = minOf(baseLow, s.aiPolicy.hrLowPct ?: 100)
        val effLow = if (isHard) s.hardThresholdPct else if (isAero) aeroZone.lowPct else effLowHard
        val upcoming = s.plan.drop(s.currentIndex)
        val blockId = phase.blockId ?: upcoming.firstOrNull { it.blockId != null }?.blockId
        val blockPhases = if (blockId != null) s.plan.filter { it.blockId == blockId } else emptyList()
        val totalRounds = blockPhases.firstOrNull()?.totalRounds ?: 0
        val curRound = if (phase.blockId != null && phase.blockId == blockId) (phase.roundIndex ?: 0) else 0
        val unstarted = (totalRounds - curRound).coerceAtLeast(0)
        val proto = blockPhases.filter { it.roundIndex == 1 }
        val roundHardSec = proto.filter { it.zone == ZoneSlot.HARD }.sumOf { it.durationSeconds }
        val roundRecSec = proto.filter { it.zone == ZoneSlot.RECOVERY }.sumOf { it.durationSeconds }
        val maxByPct = (blockRoundsOriginal * AI_MAX_ADDED_ROUNDS_PCT / 100).coerceAtLeast(0)
        val maxByPolicy = (maxByPct - s.aiPolicy.addedRounds).coerceAtLeast(0)
        val budget = hardBudgetRemainingFor(s)
        val maxByBudget = if (roundHardSec > 0) budget / roundHardSec else 0
        val maxAddNow = minOf(5, maxByPolicy, maxByBudget).coerceAtLeast(0)
        val recTemplate = if (isRec) {
            phase.durationSeconds
        } else {
            upcoming.firstOrNull { it.zone == ZoneSlot.RECOVERY }?.durationSeconds ?: 0
        }
        val recBounds = if (recTemplate > 0) recoveryCapBounds(recTemplate, s.aiFollow) else 0..0
        val workTemplate = if (isHard) phase.durationSeconds else (upcoming.firstOrNull { it.zone == ZoneSlot.HARD }?.durationSeconds ?: 240)
        val limits = ChatLimits(
            workAdjustLimitSec = aiWorkAdjustLimit(workTemplate, s.aiFollow),
            recoveryAdjustLimitSec = aiRecoveryAdjustLimit(recTemplate.takeIf { it > 0 } ?: 120, s.aiFollow),
            hrLowPct = effLow,
            hrHighPct = effHigh,
            hrLowFloorPct = AI_HR_LOW_FLOOR_PCT,
            hrHighFloorPct = maxOf(AI_HR_HIGH_FLOOR_PCT, userHigh - AI_HR_MAX_STEP_PCT),
            hrMaxStepPct = AI_HR_MAX_STEP_PCT,
            recoveryLo = recBounds.first,
            recoveryHi = recBounds.last,
            unstartedRounds = unstarted,
            maxAddRoundsNow = maxAddNow,
            hardBudgetRemainingSec = budget,
            hasRoundBlock = blockId != null,
            roundHardSec = roundHardSec,
            roundRecoverySec = roundRecSec,
        )
        val drop = s.lastHardPeakBpm?.let { p -> s.currentBpm?.let { p - it } }
        // What kind of session this plan is, so the coach prompt never mixes HIIT and aerobic rules.
        val hasHard = s.plan.any { it.zone == ZoneSlot.HARD }
        val hasAerobic = s.plan.any { it.zone == ZoneSlot.AEROBIC }
        val sessionKind = when {
            hasHard && hasAerobic -> "mixed"
            hasHard -> "hiit"
            hasAerobic -> "aerobic"
            else -> "easy"
        }
        val fixedAero = isAero && s.aiFollow.aerobicFixedDuration
        val aeroExtendRoom = if (isAero && !fixedAero) {
            val capMax = phase.durationSeconds * AI_AEROBIC_MAX_TEMPLATE_PCT / 100
            val sessionLeft = (AI_AEROBIC_SESSION_EXTEND_CAP_SECONDS - aerobicSessionExtendedSeconds).coerceAtLeast(0)
            minOf((capMax - s.aerobicCapSeconds).coerceAtLeast(0), sessionLeft)
        } else 0
        return AiChatContext(
            templateName = s.templateName,
            zone = zoneKey(s),
            round = if (phase.totalRounds != null) (phase.roundIndex ?: 0) else curRound,
            rounds = phase.totalRounds ?: totalRounds,
            targetSec = s.aiTargetSeconds,
            effectiveSec = if (isHard || isAero) s.effectiveSeconds else s.phaseElapsedSeconds,
            elapsedSec = s.phaseElapsedSeconds,
            currentBpm = s.currentBpm,
            peakBpm = if (isHard) s.hardPeakBpm else s.lastHardPeakBpm,
            recoveryDropBpm = if (isRec) drop else null,
            hrTrend = recordedSamples.takeLast(60).map { it.bpm },
            thresholdBpm = HrMath.bpm(s.maxHr, limits.hrLowPct),
            ceilingBpm = HrMath.bpm(s.maxHr, limits.hrHighPct),
            hardCapSec = when {
                isHard -> s.hardCapSeconds
                isAero -> s.aerobicCapNow
                else -> aiHardCapSeconds(phase.durationSeconds, s.aiFollow)
            },
            totalElapsedSec = s.elapsedSeconds,
            plannedTotalSec = s.totalDurationSeconds,
            policy = s.aiPolicy,
            limits = limits,
            recentAdjustments = recentAiAdjustments.toList(),
            history = chatHistory.toList(),
            userMessage = userText,
            proactiveReason = proactiveReason,
            sessionKind = sessionKind,
            aerobicFixedDuration = fixedAero,
            aerobicExtendRoomSec = aeroExtendRoom,
            aerobicWalkRemainingSec = if (isAero) s.aerobicWalkRemaining else 0,
        )
    }

    /**
     * Validate and clamp the plan-level part of a coach adjustment against the latest state,
     * without touching it. Shared by the confirmation preview and the real apply.
     */
    private fun computePlanChange(s: WorkoutState.Active, adj: AiAdjustment): PlanChangePlan {
        var policy = s.aiPolicy
        val lines = mutableListOf<String>()
        var applied = 0
        val maxHr = s.maxHr

        // Intensity band: freely adjustable between the safety floor and the user's own setting.
        val userHigh = s.zones.first { it.slot == ZoneSlot.HARD }.highPct
        val baseLow = s.aiFollow.effectivePct(s.zones)
        val curLow = minOf(baseLow, policy.hrLowPct ?: 100)
        val curHigh = policy.hrHighPct ?: userHigh
        val floorHigh = maxOf(AI_HR_HIGH_FLOOR_PCT, userHigh - AI_HR_MAX_STEP_PCT)
        var newLow = curLow
        var newHigh = curHigh
        if (adj.hrLowPct != null) newLow = adj.hrLowPct.coerceIn(AI_HR_LOW_FLOOR_PCT, baseLow)
        if (adj.hrHighPct != null) newHigh = adj.hrHighPct.coerceIn(floorHigh, userHigh)
        if (newLow >= newHigh) newLow = (newHigh - 1).coerceAtLeast(AI_HR_LOW_FLOOR_PCT)
        if (newLow != curLow || newHigh != curHigh) {
            policy = policy.copy(
                hrLowPct = if (newLow < baseLow) newLow else null,
                hrHighPct = if (newHigh < userHigh) newHigh else null,
            )
            lines += Loc.tr("强度带 {0}–{1}% → {2}–{3}%（{4}–{5} bpm）", curLow, curHigh, newLow, newHigh, HrMath.bpm(maxHr, newLow), HrMath.bpm(maxHr, newHigh))
            applied++
        } else {
            val wantChange = (adj.hrLowPct != null && adj.hrLowPct != curLow) ||
                (adj.hrHighPct != null && adj.hrHighPct != curHigh)
            if (wantChange) {
                lines += Loc.tr("强度带已在允许范围边界（有效 {0}%–{1}%、上限 {2}%–{3}%）", AI_HR_LOW_FLOOR_PCT, baseLow, floorHigh, userHigh)
            }
        }

        // Later hard-phase targets.
        if (adj.targetScalePct != null) {
            val cur = policy.targetScalePct
            val new = adj.targetScalePct.coerceIn(AI_MIN_TARGET_SCALE_PCT, AI_MAX_TARGET_SCALE_PCT)
            if (new != cur) {
                val sample = s.plan.drop(s.currentIndex + 1).firstOrNull { it.zone == ZoneSlot.HARD }
                policy = policy.copy(targetScalePct = new)
                if (sample != null) {
                    val firstPending = recordedRecords.none { it.zoneKey == ZoneSlot.HARD.key } && s.current.zone != ZoneSlot.HARD
                    val baseTarget = aiInitialTarget(sample.durationSeconds, s.aiFollow, firstPending)
                    lines += Loc.tr("后续高强度目标 {0} → {1}（{2}%）", formatMinSec(aiScaledTarget(baseTarget, cur)), formatMinSec(aiScaledTarget(baseTarget, new)), new)
                } else {
                    lines += Loc.tr("后续高强度目标按 {0}%", new)
                }
                applied++
            } else if (adj.targetScalePct != new) {
                lines += Loc.tr("后续目标比例边界 {0}–{1}%", AI_MIN_TARGET_SCALE_PCT, AI_MAX_TARGET_SCALE_PCT)
            }
        }

        // Later recovery caps.
        if (adj.recoveryPct != null) {
            val cur = policy.recoveryPct
            val new = adj.recoveryPct.coerceIn(AI_RECOVERY_SCALE_MIN_PCT, AI_RECOVERY_SCALE_MAX_PCT)
            if (new != cur) {
                policy = policy.copy(recoveryPct = new)
                val sample = s.plan.drop(s.currentIndex + 1).firstOrNull { it.zone == ZoneSlot.RECOVERY }
                    ?: s.plan.drop(s.currentIndex).firstOrNull { it.zone == ZoneSlot.RECOVERY }
                if (sample != null) {
                    lines += Loc.tr("后续恢复上限 {0} → {1}", formatMinSec(aiRecoveryCapFor(sample.durationSeconds, 0, s.aiFollow, cur)), formatMinSec(aiRecoveryCapFor(sample.durationSeconds, 0, s.aiFollow, new)))
                } else {
                    lines += Loc.tr("后续恢复上限按 {0}%", new)
                }
                applied++
            }
        }

        // Rounds: remove unstarted rounds first, then (if nothing was removed) add new ones.
        var newPlan = s.plan
        var addCount = 0
        var removeCount = 0
        var roundsAfter = blockRoundsTotal
        val phase = s.current
        val roundLineStart = lines.size
        var changedBlock: Long? = null
        var oldBlockTotal = 0
        val wantsRounds = adj.addRounds > 0 || adj.removeRounds > 0 || adj.skipToCooldown
        if (wantsRounds) {
            // During warm-up / cool-down the round block can still be the next upcoming one.
            val inBlock = phase.blockId != null && phase.roundIndex != null
            val fallbackBlock = if (inBlock) null else s.plan.drop(s.currentIndex).firstOrNull { it.blockId != null }?.blockId
            val blockId = if (inBlock) phase.blockId else fallbackBlock
            val curRound = if (inBlock) (phase.roundIndex ?: 0) else 0
            if (blockId == null) {
                lines += Loc.tr("这个模板没有循环轮次，不能加减轮")
            } else {
                val blockPhases = newPlan.filter { it.blockId == blockId }
                val total = blockPhases.firstOrNull()?.totalRounds ?: curRound
                changedBlock = blockId
                oldBlockTotal = total
                val proto = blockPhases.filter { it.roundIndex == 1 }
                val roundHard = proto.filter { it.zone == ZoneSlot.HARD }.sumOf { it.durationSeconds }
                val roundRec = proto.filter { it.zone == ZoneSlot.RECOVERY }.sumOf { it.durationSeconds }
                val future = (total - curRound).coerceAtLeast(0)
                val wantRemove = if (adj.skipToCooldown) future else adj.removeRounds.coerceAtLeast(0)
                val tail = unstartedTailRounds(total, curRound, wantRemove)
                removeCount = if (tail.isEmpty()) 0 else tail.last - tail.first + 1
                if (removeCount > 0) {
                    applied++
                    val from = tail.first
                    val to = tail.last
                    val rangeText = if (to > from) Loc.tr("第 {0}–{1} 轮", from, to) else Loc.tr("第 {0} 轮", from)
                    lines += if (adj.skipToCooldown) {
                        Loc.tr("剩余轮次 {0} → 0（跳过{1}，本轮结束后直接进冷身）", future, rangeText)
                    } else {
                        Loc.tr("跳过剩余 {0} 轮（{1}）· 总轮数 {2} → {3}", removeCount, rangeText, total, total - removeCount)
                    }
                } else if (wantRemove > 0 && future == 0) {
                    lines += Loc.tr("这已经是最后一轮，后面没有可减的轮次")
                }
                if (!adj.skipToCooldown && adj.addRounds > 0 && removeCount == 0) {
                    val maxByPct = (blockRoundsOriginal * AI_MAX_ADDED_ROUNDS_PCT / 100).coerceAtLeast(0)
                    val budget = hardBudgetRemainingFor(s)
                    addCount = boundedRoundAddition(adj.addRounds, maxByPct, policy.addedRounds, budget, roundHard)
                    if (addCount > 0) {
                        applied++
                        val finalTotal = total + addCount
                        val hardText = formatMinSec(roundHard) + if (roundRec > 0) Loc.tr("+恢复 {0}", formatMinSec(roundRec)) else ""
                        lines += Loc.tr("本场加 {0} 轮：{1} → {2} 轮（第 {3}{4} 轮 {5}，冷身前）", addCount, total, finalTotal, total + 1, if (addCount > 1) "–${total + addCount}" else "", hardText)
                    } else {
                        lines += Loc.tr("不能再加轮（本场最多 +{0} 轮 / 高强总时长已达上限 {1}）", maxByPct, formatMinSec(hardTimeCapTotal()))
                    }
                }
                if (removeCount > 0 || addCount > 0) {
                    val finalTotal = total - removeCount + addCount
                    val keepUntil = total - removeCount
                    var work = newPlan.map { p -> if (p.blockId == blockId) p.copy(totalRounds = total - removeCount) else p }
                    if (removeCount > 0) work = work.filter { p -> p.blockId != blockId || (p.roundIndex ?: 0) <= keepUntil }
                    if (addCount > 0) {
                        val lastBlockIdx = work.indexOfLast { it.blockId == blockId }
                        val copies = mutableListOf<PlanPhase>()
                        for (k in 1..addCount) {
                            val ridx = total - removeCount + k
                            proto.forEach { p ->
                                copies += p.copy(
                                    roundIndex = ridx,
                                    totalRounds = finalTotal,
                                    aiTargetOverrideSec = null,
                                    aiRecoveryCapOverrideSec = null,
                                    aiHrLowPct = null,
                                    aiHrHighPct = null,
                                )
                            }
                        }
                        work = work.toMutableList().also { it.addAll(lastBlockIdx + 1, copies) }
                    }
                    newPlan = work.map { p -> if (p.blockId == blockId) p.copy(totalRounds = finalTotal) else p }
                    roundsAfter = blockRoundsTotal + addCount - removeCount
                    policy = policy.copy(
                        addedRounds = policy.addedRounds + addCount,
                        removedRounds = policy.removedRounds + removeCount,
                    )
                }
            }
        }
        // Chat-level policy changes are session-wide; clear the corresponding scoped overrides on
        // future phases so the user's/coach's explicit plan change keeps its original meaning.
        val targetPolicyChanged = s.aiPolicy.targetScalePct != policy.targetScalePct
        val recoveryPolicyChanged = s.aiPolicy.recoveryPct != policy.recoveryPct
        val lowPolicyChanged = s.aiPolicy.hrLowPct != policy.hrLowPct
        val highPolicyChanged = s.aiPolicy.hrHighPct != policy.hrHighPct
        if (targetPolicyChanged || recoveryPolicyChanged || lowPolicyChanged || highPolicyChanged) {
            newPlan = newPlan.mapIndexed { idx, p ->
                if (idx <= s.currentIndex) p else p.copy(
                    aiTargetOverrideSec = if (targetPolicyChanged) null else p.aiTargetOverrideSec,
                    aiRecoveryCapOverrideSec = if (recoveryPolicyChanged) null else p.aiRecoveryCapOverrideSec,
                    aiHrLowPct = if (lowPolicyChanged) null else p.aiHrLowPct,
                    aiHrHighPct = if (highPolicyChanged) null else p.aiHrHighPct,
                )
            }
        }
        val roundDetail = lines.drop(roundLineStart).joinToString("\n")
        // Aerobic ceiling: only ever lowered (2–AI_AEROBIC_CEILING_STEP_MAX points, floor = low + 3),
        // session-wide. Handled here as a policy change so planRevision / saved zone snapshots
        // pick it up like the other session-wide adjustments.
        if (adj.aerobicCeilingDrop > 0 && s.current.zone == ZoneSlot.AEROBIC) {
            val aero = s.effectiveZones.first { it.slot == ZoneSlot.AEROBIC }
            val cur = aero.highPct
            val floor = aero.lowPct + 3
            val new = (cur - adj.aerobicCeilingDrop).coerceAtLeast(floor)
            if (new < cur) {
                policy = policy.copy(aerobicHighPct = new)
                lines += Loc.tr("有氧上限 {0}% → {1}%（本场有效）", cur, new)
                applied++
            } else {
                lines += Loc.tr("有氧上限已到下限（不低于 {0}%）", floor)
            }
        }
        if (newPlan != s.plan) {
            val hardAfter = newPlan.filter { it.zone == ZoneSlot.HARD }.sumOf { it.durationSeconds }
            lines += Loc.tr("计划总时长 {0} → {1} · 高强总时长 {2}（上限 {3}）", formatMinSec(s.totalDurationSeconds), formatMinSec(newPlan.sumOf { it.durationSeconds }), formatMinSec(hardAfter + s.aiSessionAddedSeconds), formatMinSec(hardTimeCapTotal()))
        }
        return PlanChangePlan(policy, newPlan, roundsAfter, lines, applied, addCount, removeCount, changedBlock, oldBlockTotal, roundDetail)
    }

    /** What a proposal would change, for the confirmation card; empty when nothing can be applied. */
    private fun previewAdjustment(s: WorkoutState.Active, adj: AiAdjustment, phaseIndex: Int): List<String> {
        val lines = computePlanChange(s, adj).lines.toMutableList()
        val samePhase = s.currentIndex == phaseIndex
        if (samePhase) {
            val phase = s.current
            if (phase.zone == ZoneSlot.HARD) {
                val workLimit = aiWorkAdjustLimit(phase.durationSeconds, s.aiFollow)
                val cut = adj.shortenCurrentSec.coerceIn(0, workLimit)
                if (cut > 0) {
                    lines += Loc.tr("本轮提前收：本轮终点 {0} → {1}（提前 {2} 秒）", formatMinSec(s.aiTargetSeconds), formatMinSec((s.aiTargetSeconds - cut).coerceAtLeast(1)), cut)
                } else if (adj.finishCurrent) {
                    lines += Loc.tr("本轮收下，立即进入恢复")
                }
                if (adj.extendCurrentSec > 0 && s.timedShortInterval) {
                    lines += Loc.tr("短间歇按模板计时，不追加高强时间")
                } else if (adj.extendCurrentSec > 0) {
                    val add = adj.extendCurrentSec.coerceIn(5, workLimit)
                    val cap = s.hardCapSeconds
                    val budget = hardBudgetRemainingFor(s)
                    val canExtend = s.currentIndex != lastHardIndex && s.aiExtendCount < AI_MAX_EXTENDS_PER_ROUND && budget > 0
                    val room = (minOf(cap, s.aiTargetSeconds + budget) - s.aiTargetSeconds).coerceAtLeast(0)
                    val got = if (canExtend) minOf(add, room) else 0
                    if (got > 0) {
                        lines += Loc.tr("本轮再加 {0}：目标 {1} → {2}", formatMinSec(got), formatMinSec(s.aiTargetSeconds), formatMinSec(s.aiTargetSeconds + got))
                    } else {
                        lines += Loc.tr("本轮不能再加时（已达上限）")
                    }
                }
                if (adj.extendRecoverySec > 0) {
                    val add = adj.extendRecoverySec.coerceIn(10, 120)
                    lines += Loc.tr("下一轮恢复多给 {0}", formatMinSec(add))
                }
            } else if (phase.zone == ZoneSlot.RECOVERY && adj.extendRecoverySec > 0) {
                val bounds = recoveryCapBounds(phase.durationSeconds, s.aiFollow)
                val recLimit = aiRecoveryAdjustLimit(phase.durationSeconds, s.aiFollow)
                val add = adj.extendRecoverySec.coerceIn(10, recLimit)
                val newCap = (s.aiTargetSeconds + add).coerceAtMost(bounds.last)
                if (newCap > s.aiTargetSeconds) {
                    lines += Loc.tr("本轮恢复上限 {0} → {1}", formatMinSec(s.aiTargetSeconds), formatMinSec(newCap))
                } else {
                    lines += Loc.tr("恢复上限已到最长 {0}，不再延长", formatMinSec(bounds.last))
                }
            } else if (phase.zone == ZoneSlot.AEROBIC) {
                val fixed = s.fixedAerobic
                if (adj.aerobicTargetPct != null) {
                    if (fixed) {
                        lines += Loc.tr("固定时长模式不改有效目标")
                    } else {
                        val pct = adj.aerobicTargetPct.coerceIn(50, 99)
                        val oldTarget = s.aiTargetSeconds
                        val newTarget = Math.round(oldTarget * pct / 100.0).toInt().coerceAtLeast(s.effectiveSeconds + 1)
                        if (newTarget < oldTarget) {
                            lines += Loc.tr("有氧有效目标 {0} → {1}（{2}%）", formatMinSec(oldTarget), formatMinSec(newTarget), pct)
                        } else {
                            lines += Loc.tr("有氧有效目标保持不变（{0}）", formatMinSec(oldTarget))
                        }
                    }
                }
                if (adj.aerobicExtendSec > 0) {
                    if (fixed) {
                        lines += Loc.tr("固定时长模式不追加用时")
                    } else {
                        val add = adj.aerobicExtendSec.coerceIn(AI_AEROBIC_EXTEND_MIN_SECONDS, AI_AEROBIC_EXTEND_MAX_SECONDS)
                        val capMax = phase.durationSeconds * AI_AEROBIC_MAX_TEMPLATE_PCT / 100
                        val sessionLeft = (AI_AEROBIC_SESSION_EXTEND_CAP_SECONDS - aerobicSessionExtendedSeconds).coerceAtLeast(0)
                        val addCap = minOf(add, (capMax - s.aerobicCapSeconds).coerceAtLeast(0), sessionLeft)
                        if (addCap >= AI_AEROBIC_EXTEND_MIN_SECONDS) {
                            val addTarget = Math.round(addCap * s.aiFollow.targetPct / 100.0).toInt().coerceAtLeast(1)
                            lines += Loc.tr("有氧加时 {0}：上限 {1} → {2}，目标 {3} → {4}", formatMinSec(addCap), formatMinSec(s.aerobicCapSeconds), formatMinSec(s.aerobicCapSeconds + addCap), formatMinSec(s.aiTargetSeconds), formatMinSec(s.aiTargetSeconds + addTarget))
                        } else {
                            lines += Loc.tr("有氧不能再加时（已达本场 125% / 加时上限）")
                        }
                    }
                }
                if (adj.aerobicWalkSec > 0) {
                    if (fixed) {
                        lines += Loc.tr("固定时长模式不能插走步")
                    } else {
                        val secs = adj.aerobicWalkSec.coerceIn(AI_AEROBIC_WALK_MIN_SECONDS, AI_AEROBIC_WALK_MAX_SECONDS)
                        val canWalk = aerobicWalksThisPhase < AI_AEROBIC_WALKS_PER_PHASE &&
                            (s.phaseElapsedSeconds - aerobicLastWalkAt) >= AI_AEROBIC_WALK_GAP_SECONDS &&
                            s.aerobicWalkRemaining == 0
                        if (canWalk) {
                            lines += Loc.tr("插入步行恢复 {0}", formatMinSec(secs))
                        } else {
                            lines += Loc.tr("现在不能插走步（本阶段已走 2 次 / 间隔不足 5 分钟）")
                        }
                    }
                }
                if (adj.finishCurrent || adj.shortenCurrentSec > 0) {
                    lines += if (fixed) {
                        Loc.tr("固定时长模式不改时长，按模板时间结束，不会提前收")
                    } else {
                        Loc.tr("建议现在结束本段，将显示选择卡片由你决定结束还是继续")
                    }
                }
            }
        }
        if (adj.endWorkout) lines += Loc.tr("建议结束本次训练（会再让你确认一次）")
        return lines
    }

    /** Apply a coach adjustment to the latest state; every field is clamped and logged. */
    private fun applyChatAdjustment(adj: AiAdjustment, phaseIndex: Int, coachText: String): ChatApplyOutcome {
        val s0 = _state.value as? WorkoutState.Active ?: return ChatApplyOutcome(emptyList(), 0, "", false)
        if (isSaving) return ChatApplyOutcome(emptyList(), 0, "", false)
        val planChange = computePlanChange(s0, adj)
        val lines = planChange.lines.toMutableList()
        var applied = planChange.appliedCount
        val endOffer = adj.endWorkout
        val planChanged = planChange.newPlan != s0.plan
        val policyChanged = planChange.policy != s0.aiPolicy
        val structuralChange = planChanged || policyChanged
        if (planChanged) {
            plan = planChange.newPlan
            lastHardIndex = plan.indexOfLast { it.zone == ZoneSlot.HARD }
            blockRoundsTotal = planChange.blockRoundsTotalAfter
        }
        aiPolicyUsed = planChange.policy
        val newAeroHigh = planChange.policy.aerobicHighPct
        if (newAeroHigh != null && newAeroHigh != s0.aiPolicy.aerobicHighPct) {
            val before = s0.effectiveZones.first { it.slot == ZoneSlot.AEROBIC }.highPct
            if (newAeroHigh < before) recentAiAdjustments += Loc.tr("有氧上限 −{0} 点", before - newAeroHigh)
        }
        if (structuralChange) {
            // A structural plan/policy change invalidates any other pending confirmation card
            // and any in-flight checkpoint request built against the old plan.
            planRevision += 1
            aiEpoch += 1
            pendingChatActions.clear()
        }
        val requestedRounds = adj.addRounds > 0 || adj.removeRounds > 0 || adj.skipToCooldown
        val changedRounds = planChange.addCount > 0 || planChange.removeCount > 0
        val roundUpdate = if (requestedRounds) {
            val oldTotal = planChange.oldBlockTotal
            val newTotal = oldTotal + planChange.addCount - planChange.removeCount
            val title = if (changedRounds) Loc.tr("本组轮次 {0} → {1}（只改未开始轮次）", oldTotal, newTotal)
                else Loc.tr("未改轮 · 轮次保持不变")
            val localLine = planChange.roundDetail
            val explanation = if (changedRounds) listOf(localLine, coachText.trim()).filter { it.isNotBlank() }.joinToString("\n")
                else localLine.ifBlank { Loc.tr("本地轮次或高强预算不允许本次调整") }
            LiveRoundAdjustment(title, explanation, blocked = !changedRounds, blockId = planChange.changedBlock)
        } else s0.roundAdjustment
        var st = s0.copy(
            roundAdjustment = roundUpdate,
            aiPolicy = planChange.policy,
            plan = planChange.newPlan,
            totalDurationSeconds = planChange.newPlan.sumOf { it.durationSeconds },
            segments = if (planChanged) buildSegments() else s0.segments,
            aiEndOffer = s0.aiEndOffer || endOffer,
            aiThinking = if (structuralChange) false else s0.aiThinking,
            aiPendingCheckpoint = if (structuralChange) null else s0.aiPendingCheckpoint,
            aiChat = if (structuralChange) expirePendingCards(s0.aiChat) else s0.aiChat,
        )
        var phaseEnded = false
        var createdOffer = false
        val samePhase = st.currentIndex == phaseIndex
        val zone = st.current.zone
        if (samePhase && zone == ZoneSlot.HARD) {
            if (adj.extendRecoverySec > 0) {
                val bonus = adj.extendRecoverySec.coerceIn(10, 120)
                pendingRecoveryBonus = maxOf(pendingRecoveryBonus, bonus)
                lines += Loc.tr("下一轮恢复多给 {0}", formatMinSec(bonus))
                applied++
            }
            val phase = st.current
            val oldTarget = st.aiTargetSeconds
            val workLimit = aiWorkAdjustLimit(phase.durationSeconds, st.aiFollow)
            val cut = adj.shortenCurrentSec.coerceIn(0, workLimit)
            val wantsEnd = adj.finishCurrent || cut > 0
            if (st.timedShortInterval && !wantsEnd && adj.extendCurrentSec > 0) {
                lines += Loc.tr("短间歇按模板计时，不追加高强时间")
            } else if (wantsEnd) {
                val newTarget = (oldTarget - cut).coerceAtLeast(1)
                val done = st.copy(
                    aiTargetSeconds = newTarget,
                    aiAdjustSeconds = newTarget - st.aiInitialSeconds,
                    aiSource = "AI",
                )
                val met = adj.finishCurrent && cut == 0 && st.effectiveSeconds >= oldTarget
                val prefix = if (met) Loc.tr("达标，") else ""
                aiEpoch += 1
                phaseEnded = true
                finishCurrentPhase(
                    done,
                    status = if (met) "COMPLETED" else "EARLY_FINISH",
                    actualSeconds = st.phaseElapsedSeconds,
                    effectiveSeconds = st.effectiveSeconds,
                    prefix = prefix,
                )
                if (cut > 0) {
                    lines += Loc.tr("本轮提前收：本轮终点 {0} → {1}", formatMinSec(oldTarget), formatMinSec(newTarget))
                    recentAiAdjustments += Loc.tr("第 {0} 轮 提前 {1} 秒收", phase.roundIndex ?: 1, cut)
                } else {
                    lines += Loc.tr("本轮收下，进入恢复")
                    recentAiAdjustments += Loc.tr("第 {0} 轮 收下进恢复", phase.roundIndex ?: 1)
                }
                applied++
            } else if (adj.extendCurrentSec > 0) {
                val cap = st.hardCapSeconds
                val budget = hardBudgetRemainingFor(st)
                val canExtend = st.currentIndex != lastHardIndex &&
                    st.aiExtendCount < AI_MAX_EXTENDS_PER_ROUND && budget > 0
                val add = adj.extendCurrentSec.coerceIn(5, workLimit)
                val room = (minOf(cap, oldTarget + budget) - oldTarget).coerceAtLeast(0)
                val got = if (canExtend) minOf(add, room) else 0
                if (got > 0) {
                    val newTarget = oldTarget + got
                    st = st.copy(
                        aiTargetSeconds = newTarget,
                        aiAdjustSeconds = newTarget - st.aiInitialSeconds,
                        remainingSeconds = (newTarget - st.effectiveSeconds).coerceAtLeast(0),
                        aiExtendCount = st.aiExtendCount + 1,
                        aiSessionAddedSeconds = st.aiSessionAddedSeconds + got,
                        aiSource = "AI",
                    )
                    lines += Loc.tr("本轮再加 {0}：目标 {1} → {2}", formatMinSec(got), formatMinSec(oldTarget), formatMinSec(newTarget))
                    recentAiAdjustments += Loc.tr("第 {0} 轮 追加 {1} 秒", phase.roundIndex ?: 1, got)
                    applied++
                } else {
                    lines += Loc.tr("本轮不能再加时（最后一轮 / 次数用完 / 已达单段最长或预算上限）")
                }
            }
        } else if (samePhase && zone == ZoneSlot.RECOVERY && adj.extendRecoverySec > 0) {
            val phase = st.current
            val oldCap = st.aiTargetSeconds
            val bounds = recoveryCapBounds(phase.durationSeconds, st.aiFollow)
            val recLimit = aiRecoveryAdjustLimit(phase.durationSeconds, st.aiFollow)
            val add = adj.extendRecoverySec.coerceIn(10, recLimit)
            val newCap = (oldCap + add).coerceAtMost(bounds.last)
            if (newCap > oldCap) {
                st = st.copy(
                    aiTargetSeconds = newCap,
                    aiAdjustSeconds = newCap - phase.durationSeconds,
                    remainingSeconds = (newCap - st.phaseElapsedSeconds).coerceAtLeast(0),
                    aiSource = "AI",
                )
                lines += Loc.tr("本轮恢复上限 {0} → {1}", formatMinSec(oldCap), formatMinSec(newCap))
                recentAiAdjustments += Loc.tr("第 {0} 轮后 恢复上限 +{1} 秒", phase.roundIndex ?: 1, newCap - oldCap)
                applied++
            } else {
                lines += Loc.tr("恢复上限已到最长 {0}，不再延长", formatMinSec(bounds.last))
            }
        } else if (samePhase && zone == ZoneSlot.AEROBIC) {
            val phase = st.current
            if (st.fixedAerobic && (adj.aerobicTargetPct != null || adj.aerobicExtendSec > 0 || adj.aerobicWalkSec > 0)) {
                lines += Loc.tr("固定时长模式不改目标、不追加用时；可以直接放慢或步行")
            }
            if (adj.aerobicTargetPct != null && !st.fixedAerobic) {
                val pct = adj.aerobicTargetPct.coerceIn(50, 99)
                val oldTarget = st.aiTargetSeconds
                val newTarget = Math.round(oldTarget * pct / 100.0).toInt().coerceAtLeast(st.effectiveSeconds + 1)
                if (newTarget < oldTarget) {
                    st = st.copy(
                        aiTargetSeconds = newTarget,
                        aiAdjustSeconds = newTarget - st.aiInitialSeconds,
                        remainingSeconds = (newTarget - st.effectiveSeconds).coerceAtLeast(0),
                        aiSource = "AI",
                    )
                    lines += Loc.tr("有氧有效目标 {0} → {1}（{2}%）", formatMinSec(oldTarget), formatMinSec(newTarget), pct)
                    recentAiAdjustments += Loc.tr("有氧目标降到 {0}%", pct)
                    applied++
                }
            }
            if (adj.aerobicExtendSec > 0 && !st.fixedAerobic) {
                val add = adj.aerobicExtendSec.coerceIn(AI_AEROBIC_EXTEND_MIN_SECONDS, AI_AEROBIC_EXTEND_MAX_SECONDS)
                val capMax = phase.durationSeconds * AI_AEROBIC_MAX_TEMPLATE_PCT / 100
                val sessionLeft = (AI_AEROBIC_SESSION_EXTEND_CAP_SECONDS - aerobicSessionExtendedSeconds).coerceAtLeast(0)
                val capRoom = (capMax - st.aerobicCapSeconds).coerceAtLeast(0)
                val addCap = minOf(add, capRoom, sessionLeft)
                if (addCap >= AI_AEROBIC_EXTEND_MIN_SECONDS) {
                    val addTarget = Math.round(addCap * st.aiFollow.targetPct / 100.0).toInt().coerceAtLeast(1)
                    val oldTarget = st.aiTargetSeconds
                    val newTarget = oldTarget + addTarget
                    st = st.copy(
                        aiTargetSeconds = newTarget,
                        aiAdjustSeconds = newTarget - st.aiInitialSeconds,
                        remainingSeconds = (newTarget - st.effectiveSeconds).coerceAtLeast(0),
                        aerobicCapSeconds = st.aerobicCapSeconds + addCap,
                        aiSource = "AI",
                    )
                    aerobicSessionExtendedSeconds += addCap
                    lines += Loc.tr("有氧加时 {0}：上限 {1} → {2}，目标 {3} → {4}", formatMinSec(addCap), formatMinSec(st.aerobicCapSeconds - addCap), formatMinSec(st.aerobicCapSeconds), formatMinSec(oldTarget), formatMinSec(newTarget))
                    recentAiAdjustments += Loc.tr("有氧 加时 {0} 分钟", addCap / 60)
                    applied++
                } else {
                    lines += Loc.tr("有氧不能再加时（已达本场 125% / 加时上限）")
                }
            }
            if (adj.aerobicWalkSec > 0 && !st.fixedAerobic) {
                val secs = adj.aerobicWalkSec.coerceIn(AI_AEROBIC_WALK_MIN_SECONDS, AI_AEROBIC_WALK_MAX_SECONDS)
                val canWalk = aerobicWalksThisPhase < AI_AEROBIC_WALKS_PER_PHASE &&
                    (st.phaseElapsedSeconds - aerobicLastWalkAt) >= AI_AEROBIC_WALK_GAP_SECONDS &&
                    st.aerobicWalkRemaining == 0
                if (canWalk) {
                    aerobicWalksThisPhase += 1
                    aerobicLastWalkAt = st.phaseElapsedSeconds
                    st = st.copy(
                        aerobicWalkRemaining = secs,
                        aerobicWalkTotal = secs,
                        aerobicCapSeconds = st.aerobicCapSeconds + secs,
                        aiSource = "AI",
                    )
                    lines += Loc.tr("插入步行恢复 {0}", formatMinSec(secs))
                    recentAiAdjustments += Loc.tr("插入步行恢复 {0} 秒", secs)
                    applied++
                } else {
                    lines += Loc.tr("现在不能插走步（本阶段已走 2 次 / 间隔不足 5 分钟）")
                }
            }
            val wantsFinish = adj.finishCurrent || adj.shortenCurrentSec > 0
            if (wantsFinish) {
                // Ending a steady-state aerobic phase is always the user's call: turn the coach's
                // suggestion into an offer instead of finishing the phase directly.
                if (st.fixedAerobic) {
                    lines += Loc.tr("固定时长模式不改时长，按模板时间结束，不会提前收")
                } else if (st.aiAerobicOffer == null) {
                    val phase = st.current
                    val target = st.aiTargetSeconds
                    val effective = st.effectiveSeconds
                    val cap = st.aerobicCapSeconds
                    val targetMet = effective >= target
                    val capMax = phase.durationSeconds * AI_AEROBIC_MAX_TEMPLATE_PCT / 100
                    val userCapMax = phase.durationSeconds * AI_AEROBIC_USER_CAP_TEMPLATE_PCT / 100
                    val capLimit = if (targetMet) maxOf(capMax, userCapMax) else userCapMax
                    val sessionLimit = if (targetMet) AI_AEROBIC_SESSION_EXTEND_CAP_SECONDS
                    else AI_AEROBIC_USER_SESSION_EXTEND_CAP_SECONDS
                    val sessionLeft = (sessionLimit - aerobicSessionExtendedSeconds).coerceAtLeast(0)
                    val room = minOf((capLimit - cap).coerceAtLeast(0), sessionLeft)
                    val wantedSec = if (targetMet) 180 else aerobicCapExtendNeeded((target - effective).coerceAtLeast(0), st.aiFollow.targetPct)
                    val extendSec = minOf(wantedSec, room).coerceAtLeast(0)
                    val canExtend = extendSec >= AI_AEROBIC_EXTEND_MIN_SECONDS
                    val targetPct = st.aiFollow.targetPct.coerceIn(60, 100)
                    val addTargetSec = if (canExtend && targetMet) {
                        Math.round(extendSec * targetPct / 100.0).toInt().coerceAtLeast(1)
                    } else 0
                    val newTarget = target + addTargetSec
                    val newCap = cap + extendSec
                    val newPct = Math.round(newTarget * 100.0 / phase.durationSeconds.coerceAtLeast(1)).toInt()
                    val headline = if (targetMet) Loc.tr("AI 建议现在结束本段")
                    else Loc.tr("AI 建议现在结束本段（有效还差 {0}）", formatMinSec((target - effective).coerceAtLeast(0)))
                    val say = if (canExtend) Loc.tr("要现在结束本段，还是继续练？") else Loc.tr("要现在结束本段吗？")
                    val atMillis = System.currentTimeMillis()
                    val ui = AiDecisionUi(
                        zone = "aerobic",
                        rounds = phase.totalRounds ?: 0,
                        round = phase.roundIndex ?: 0,
                        label = Loc.tr("待你选择"),
                        headline = headline,
                        say = say,
                        source = "AI",
                        latencyMs = 0L,
                        checkpointLabel = Loc.tr("聊天建议"),
                        atMillis = atMillis,
                    )
                    val secondaryText = if (canExtend) Loc.tr("继续练（最长延到 {0}）", formatMinSec(newCap)) else null
                    val optionLines = listOfNotNull(
                        Loc.tr("建议：{0}", Loc.tr("结束本段")),
                        Loc.tr("选项 1：{0}", Loc.tr("结束本段")),
                        secondaryText?.let { Loc.tr("选项 2：{0}", it) },
                    )
                    val chatId = nextChatId()
                    val card = AiChatItem(
                        id = chatId,
                        role = "ai",
                        kind = "checkpoint",
                        source = "AI",
                        label = Loc.tr("待你选择"),
                        text = headline,
                        headline = headline,
                        say = say,
                        latencyMs = 0L,
                        checkpointLabel = Loc.tr("聊天建议"),
                        zone = "aerobic",
                        execLines = optionLines,
                        atMillis = atMillis,
                    )
                    val offer = AerobicOffer(
                        chatId = chatId,
                        checkpoint = if (targetMet) "aerobic_target" else "aerobic_cap",
                        phaseIndex = phaseIndex,
                        epoch = aiEpoch,
                        planRev = planRevision,
                        source = "AI",
                        recommendExtend = false,
                        extendSec = extendSec,
                        addTargetSec = addTargetSec,
                        oldTargetSec = target,
                        newTargetSec = newTarget,
                        oldCapSec = cap,
                        newCapSec = newCap,
                        newTargetPct = newPct,
                        templateSec = phase.durationSeconds,
                        headline = headline,
                        say = say,
                        reason = null,
                        latencyMs = 0L,
                        atMillis = atMillis,
                        effectiveSec = effective,
                        capOnly = !targetMet,
                    )
                    st = st.copy(
                        aiDecision = ui,
                        aiMessages = (st.aiMessages + ui).takeLast(40),
                        aiChat = (st.aiChat + card).takeLast(80),
                        aiAerobicOffer = offer,
                        aiUnread = if (chatPanelOpen) 0 else st.aiUnread + 1,
                    )
                    createdOffer = true
                    applied++
                    lines += Loc.tr("建议现在结束本段，已显示选择卡片，由你决定结束还是继续")
                } else {
                    lines += Loc.tr("已有待选择卡片，请先在卡片上选择")
                }
            }
        } else if (!samePhase) {
            val hadCurrent = adj.shortenCurrentSec > 0 || adj.extendCurrentSec > 0 || adj.finishCurrent ||
                adj.extendRecoverySec > 0 || adj.aerobicWalkSec > 0 || adj.aerobicExtendSec > 0
            if (hadCurrent) lines += Loc.tr("刚才那一轮已经结束，本轮相关的调整没有执行")
        }
        if (!createdOffer && st.aiAerobicOffer != null && (structuralChange || st.currentIndex != phaseIndex ||
            st.aiTargetSeconds != s0.aiTargetSeconds || st.aerobicCapSeconds != s0.aerobicCapSeconds)) {
            st = expireAerobicOffer(st, Loc.tr("训练状态已变化，这次选择已失效"))
        }
        if (!phaseEnded) {
            _state.value = st
        }
        return ChatApplyOutcome(lines, applied, "", endOffer)
    }

    private fun finishCurrentPhase(
        s: WorkoutState.Active,
        status: String,
        actualSeconds: Int,
        effectiveSeconds: Int = s.effectiveSeconds,
        prefix: String = "",
    ) {
        if (isSaving) return
        if (s.isAi && s.current.zone == ZoneSlot.HARD) {
            hardCapBySortOrder[recordedRecords.size] = s.hardCapSeconds
        }
        recordedRecords += newRecord(
            phase = s.current,
            status = status,
            actualSeconds = actualSeconds,
            effectiveSeconds = effectiveSeconds,
            aiTarget = s.recordedAiTarget,
            aiAdjust = if (s.isAi) s.aiAdjustSeconds else 0,
            aiSource = if (s.isAi) s.aiSource else null,
            peak = if (s.isAi) {
                (if (s.current.zone == ZoneSlot.HARD) s.hardPeakBpm else s.lastHardPeakBpm)
            } else {
                null
            },
            zoneLowPct = s.effectiveThresholdPct,
            zoneHighPct = s.currentZoneRange.highPct,
        )
        triggerTransitionFeedback()

        val nextIndex = s.currentIndex + 1
        if (nextIndex >= s.plan.size) {
            // Never save and leave on its own: every mode asks 结束 / 继续锻炼 first.
            offerPlanEnded(s)
            return
        }
        enterPhase(s, nextIndex, prefix)
    }

    /**
     * The planned workout has finished. Stop the clock and let the user choose: 结束并保存 or
     * 继续锻炼 (append one more round / segment). Applies to standard, smart and AI modes alike.
     */
    private fun offerPlanEnded(s: WorkoutState.Active) {
        aiEpoch += 1
        pendingChatActions.clear()
        val total = recordedRecords.sumOf { it.actualDurationSeconds }
        val ended = s.copy(
            planEnded = true,
            planEndContinueText = continuationLabel(s),
            elapsedSeconds = total,
            aiThinking = false,
            aiPendingCheckpoint = null,
            aiChatBusy = false,
            aiChat = if (s.aiAerobicOffer != null) {
                updateOfferCard(
                    s.aiChat,
                    s.aiAerobicOffer.chatId,
                    Loc.tr("已结束"),
                    listOf(Loc.tr("本段已结束，计划已完成")),
                )
            } else {
                expirePendingCards(s.aiChat)
            },
            aiAerobicOffer = null,
        )
        _state.value = ended
        // No draft write here: the current phase is already recorded, and writing again would
        // add a phantom INTERRUPTED record to the crash-recovery draft.
        app.voiceCoach.announce(Loc.tr("计划已完成，要结束本次训练，还是继续练？"))
    }

    /** User chose 结束并保存 on the "计划已完成" prompt. */
    fun finishPlanEnded() {
        if (isSaving) return
        val s = _state.value as? WorkoutState.Active ?: return
        if (!s.planEnded) return
        completeSession(earlyExit = false)
    }

    /** User chose 继续锻炼 on the "计划已完成" prompt: append one more round / segment. */
    fun continueAfterPlanEnded() {
        if (isSaving) return
        val s = _state.value as? WorkoutState.Active ?: return
        if (!s.planEnded) return
        val extra = continuationPhases(s)
        if (extra.isEmpty()) {
            finishPlanEnded()
            return
        }
        val oldSize = s.plan.size
        val newPlan = s.plan + extra
        plan = newPlan
        lastHardIndex = plan.indexOfLast { it.zone == ZoneSlot.HARD }
        planRevision += 1
        aiEpoch += 1
        pendingChatActions.clear()
        val resumed = s.copy(
            plan = newPlan,
            totalDurationSeconds = newPlan.sumOf { it.durationSeconds },
            planEnded = false,
            planEndContinueText = "",
            isPaused = false,
            segments = buildSegments(),
        )
        _state.value = resumed
        enterPhase(resumed, oldSize, prefix = Loc.tr("继续，"))
    }

    /** What 继续锻炼 appends: one more HIIT round, 5 min aerobic, or 5 min of the last phase. */
    private fun continuationPhases(s: WorkoutState.Active): List<PlanPhase> {
        val lastHardIdx = s.plan.indexOfLast { it.zone == ZoneSlot.HARD }
        if (lastHardIdx >= 0) {
            val hard = s.plan[lastHardIdx]
            val rec = s.plan.drop(lastHardIdx + 1).firstOrNull { it.zone == ZoneSlot.RECOVERY }
            val out = mutableListOf(PlanPhase(name = hard.name, zone = ZoneSlot.HARD, durationSeconds = hard.durationSeconds))
            if (rec != null) out += PlanPhase(name = rec.name, zone = ZoneSlot.RECOVERY, durationSeconds = rec.durationSeconds)
            return out
        }
        val aero = s.plan.lastOrNull { it.zone == ZoneSlot.AEROBIC }
        if (aero != null) {
            return listOf(PlanPhase(name = aero.name, zone = ZoneSlot.AEROBIC, durationSeconds = CONTINUE_AEROBIC_SECONDS))
        }
        val last = s.plan.lastOrNull() ?: return emptyList()
        return listOf(PlanPhase(name = last.name, zone = last.zone, durationSeconds = CONTINUE_EASY_SECONDS))
    }

    private fun continuationLabel(s: WorkoutState.Active): String {
        val extra = continuationPhases(s)
        if (extra.isEmpty()) return Loc.tr("继续锻炼")
        return if (extra.size >= 2) {
            Loc.tr("继续锻炼（再来一轮：{0} + 恢复 {1}）", formatMinSec(extra[0].durationSeconds), formatMinSec(extra[1].durationSeconds))
        } else {
            Loc.tr("继续锻炼（再练 {0} {1}）", formatMinSec(extra[0].durationSeconds), Loc.tr(extra[0].name))
        }
    }

    /** Moves the running workout into [nextIndex] of the current plan. */
    private fun enterPhase(s: WorkoutState.Active, nextIndex: Int, prefix: String = "") {
        val next = s.plan[nextIndex]
        // AI follow: a fresh initial target for the next hard phase (70% for the first hard bout
        // of the session, 80% later, 75% for short bouts); a recovery phase may carry a +15 s
        // safety bonus after a locally cut round.
        val nextIsFirstHard = recordedRecords.none { it.zoneKey == ZoneSlot.HARD.key }
        val recoveryBonusGiven = pendingRecoveryBonus.coerceAtLeast(0)
        val nextAiTarget = when {
            s.isAi && isTimedShortInterval(next) -> next.durationSeconds
            s.isAi && next.zone == ZoneSlot.HARD -> next.aiTargetOverrideSec ?: aiScaledTarget(
                aiInitialTarget(next.durationSeconds, s.aiFollow, nextIsFirstHard),
                s.aiPolicy.targetScalePct,
            )
            s.isAi && next.zone == ZoneSlot.AEROBIC ->
                if (s.aiFollow.aerobicFixedDuration) next.durationSeconds else aerobicAiTarget(next.durationSeconds, s.aiFollow.targetPct)
            s.isAi && next.zone == ZoneSlot.RECOVERY -> {
                val base = next.durationSeconds
                val bounds = recoveryCapBounds(base, s.aiFollow)
                val bonus = pendingRecoveryBonus.coerceIn(0, (bounds.last - base).coerceAtLeast(0))
                pendingRecoveryBonus = 0
                next.aiRecoveryCapOverrideSec?.let { (it + bonus).coerceIn(bounds.first, bounds.last) }
                    ?: aiRecoveryCapFor(base, bonus, s.aiFollow, s.aiPolicy.recoveryPct)
            }
            s.isAi -> next.durationSeconds
            else -> 0
        }
        val nextRemaining = when {
            s.isAi -> nextAiTarget
            s.isSmart && next.zone == ZoneSlot.HARD -> smartTargetSeconds(next.durationSeconds, s.smart.targetPct)
            s.isSmart && next.zone == ZoneSlot.AEROBIC -> smartTargetSeconds(next.durationSeconds, s.smart.targetPct)
            else -> next.durationSeconds
        }
        // Aerobic AI bookkeeping resets for the new phase.
        if (next.zone == ZoneSlot.AEROBIC) {
            aerobicNextPeriodicAt = AEROBIC_FIRST_CHECK_SECONDS
            aerobicWalksThisPhase = 0
            aerobicLastWalkAt = -100_000
            aerobicExtendCountThisPhase = 0
        }
        val nextThresholdPct = when {
            s.isAi && next.zone == ZoneSlot.HARD -> {
                val base = aiEffectiveThresholdPct(next.durationSeconds, s.aiFollow, s.zones)
                val low = next.aiHrLowPct ?: s.aiPolicy.hrLowPct
                if (low != null) minOf(base, low) else base
            }
            s.isSmart && next.zone == ZoneSlot.HARD -> s.smart.effectivePct(s.zones)
            else -> s.zones.first { it.slot == next.zone }.lowPct
        }
        val nextHardHigh = if (next.zone == ZoneSlot.HARD) next.aiHrHighPct ?: s.aiPolicy.hrHighPct else null
        val nextAeroHigh = s.aiPolicy.aerobicHighPct
        val nextZones = s.zones.map { z ->
            when {
                z.slot == ZoneSlot.HARD && nextHardHigh != null -> z.copy(highPct = minOf(z.highPct, nextHardHigh))
                z.slot == ZoneSlot.AEROBIC && nextAeroHigh != null -> z.copy(highPct = minOf(z.highPct, nextAeroHigh))
                else -> z
            }
        }
        val nextStatus = if (s.isAdaptive) {
            adaptiveCompliance(s.currentBpm, next.zone, s.maxHr, nextZones, nextThresholdPct)
        } else {
            compliance(s.currentBpm, next.zone, maxHrUsed, zonesUsed)
        }
        val nextLastPeak = if (next.zone == ZoneSlot.RECOVERY) s.lastHardPeakBpm else null
        val nextRecoveryAdj = if (s.isAi && next.zone == ZoneSlot.RECOVERY) nextAiTarget - next.durationSeconds else 0
        val nextRecoverySource = when {
            nextRecoveryAdj == 0 -> null
            recoveryBonusGiven > 0 && s.aiPolicy.recoveryPct == 100 -> "LOCAL"
            else -> "AI"
        }
        aiEpoch += 1
        val nextState = s.copy(
            currentIndex = nextIndex,
            remainingSeconds = nextRemaining,
            phaseElapsedSeconds = 0,
            elapsedSeconds = completedActualSeconds(),
            segments = buildSegments(),
            zoneStatus = nextStatus,
            outOfZoneSignaled = false,
            effectiveSeconds = 0,
            hardPeakBpm = null,
            lastHardPeakBpm = nextLastPeak,
            recoveryStableSeconds = 0,
            recoveryMet = false,
            aiTargetSeconds = nextAiTarget,
            aiInitialSeconds = nextAiTarget,
            aiAdjustSeconds = nextRecoveryAdj,
            aiSource = nextRecoverySource,
            aiThinking = false,
            aiPendingCheckpoint = null,
            aiCpMask = 0,
            aiExtendCount = 0,
            aiPeakHighSeconds = 0,
            aiSafetyTriggered = false,
            aerobicCapSeconds = if (s.isAi && next.zone == ZoneSlot.AEROBIC) {
                next.durationSeconds + if (s.aiFollow.aerobicFixedDuration) 0 else AEROBIC_AI_BASE_EXTRA_SECONDS
            } else 0,
            aerobicGuidance = null,
            recoveryBaselineApplied = false,
            aerobicWalkRemaining = 0,
            aerobicWalkTotal = 0,
            aiAerobicOffer = null,
            aiChat = if (s.aiAerobicOffer != null) {
                updateOfferCard(
                    s.aiChat,
                    s.aiAerobicOffer.chatId,
                    Loc.tr("已失效"),
                    listOf(Loc.tr("本段已结束，选择已失效")),
                )
            } else s.aiChat,
        )
        _state.value = nextState
        persistDraft(nextState)
        val zr = nextZones.first { it.slot == next.zone }
        val notifLow = HrMath.bpm(s.maxHr, nextThresholdPct)
        val notifHigh = HrMath.bpm(s.maxHr, zr.highPct)
        val nextAfter = s.plan.getOrNull(nextIndex + 1)
        WorkoutNotifier.phaseChanged(
            context = app,
            phaseName = Loc.tr(next.name),
            durationSeconds = nextRemaining,
            lowBpm = notifLow,
            highBpm = notifHigh,
            nextName = nextAfter?.name?.let { Loc.tr(it) },
        )
        val cueTarget = if (s.isAdaptive && !(s.isAi && isTimedShortInterval(next)) &&
            (next.zone == ZoneSlot.HARD || next.zone == ZoneSlot.AEROBIC)) nextRemaining else null
        app.voiceCoach.announce(
            phaseCue(
                next,
                isFirst = false,
                previous = s.current,
                targetSecondsOverride = cueTarget,
                prefix = prefix,
            )
        )
    }

    private fun newRecord(
        phase: PlanPhase,
        status: String,
        actualSeconds: Int,
        effectiveSeconds: Int = 0,
        aiTarget: Int = 0,
        aiAdjust: Int = 0,
        aiSource: String? = null,
        peak: Int? = null,
        zoneLowPct: Int = 0,
        zoneHighPct: Int = 0,
    ) = SessionPhaseRecord(
        sessionId = 0,
        sortOrder = recordedRecords.size,
        phaseName = phase.name,
        plannedDurationSeconds = phase.durationSeconds,
        actualDurationSeconds = actualSeconds,
        completionStatus = status,
        blockId = phase.blockId,
        blockRepIndex = phase.roundIndex,
        blockTotalReps = phase.totalRounds,
        zoneKey = phase.zone.key,
        effectiveSeconds = effectiveSeconds,
        targetEffectiveSeconds = aiTarget,
        aiAdjustSeconds = aiAdjust,
        aiSource = aiSource,
        peakBpm = peak,
        zoneLowPct = zoneLowPct,
        zoneHighPct = zoneHighPct,
    )

    private fun completeSession(earlyExit: Boolean) {
        if (isSaving) return
        isSaving = true
        timerJob?.cancel()
        timerJob = null
        viewModelScope.launch {
            persistOrShowDraft(earlyExit)
        }
    }

    /** Retry saving the in-memory draft after a failed attempt (atomic, so no duplicates). */
    fun retrySave() {
        val failed = _state.value as? WorkoutState.SaveFailed ?: return
        if (isSaving) return
        isSaving = true
        viewModelScope.launch {
            persistOrShowDraft(failed.earlyExit)
        }
    }

    /** Explicitly give up on the unsaved draft; the user chose to discard the record. */
    fun discardDraft() {
        if (_state.value !is WorkoutState.SaveFailed) return
        isSaving = true
        WorkoutForegroundService.stop(app)
        WorkoutNotifier.cancelAll(app)
        WorkoutDraftStore.clear(app)
        app.workoutActive = false
        _state.value = WorkoutState.Finished(-1L)
        app.voiceCoach.announce(Loc.tr("已放弃本次未保存的记录"))
    }

    private suspend fun persistOrShowDraft(earlyExit: Boolean) {
        val result = runCatching {
            withContext(Dispatchers.IO) { saveSession(earlyExit) }
        }
        val id = result.getOrNull()
        if (id == null || id <= 0L) {
            val reason = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
            val message = if (reason != null) {
                Loc.tr("保存失败：{0}", reason)
            } else {
                Loc.tr("保存失败，记录还在本机内存里")
            }
            isSaving = false
            _state.value = WorkoutState.SaveFailed(earlyExit, message)
            app.voiceCoach.announce(Loc.tr("保存失败，请重试或放弃本次记录"))
            return
        }
        WorkoutForegroundService.stop(app)
        WorkoutNotifier.cancelAll(app)
        WorkoutDraftStore.clear(app)
        app.workoutActive = false
        _state.value = WorkoutState.Finished(id)
        val elapsed = recordedRecords.sumOf { it.actualDurationSeconds }
        val text = when {
            earlyExit -> Loc.tr("训练已结束，记录已保存")
            else -> Loc.tr("训练完成，用时 {0}", spokenDuration(elapsed))
        }
        app.voiceCoach.announce(text)
    }

    private fun aiAdjustedSummary(base: String): String {
        val p = aiPolicyUsed
        val notes = mutableListOf<String>()
        if (p.addedRounds > 0) notes += Loc.tr("+{0} 轮", p.addedRounds)
        if (p.removedRounds > 0) notes += Loc.tr("−{0} 轮", p.removedRounds)
        if (p.targetScalePct != 100) notes += Loc.tr("后续目标 {0}%", p.targetScalePct)
        if (p.hrLowPct != null || p.hrHighPct != null) {
            val low = p.hrLowPct
            val high = p.hrHighPct
            notes += when {
                low != null && high != null -> Loc.tr("强度带 {0}–{1}%", low, high)
                low != null -> Loc.tr("有效阈值 {0}%", low)
                else -> Loc.tr("强度上限 {0}%", high)
            }
        }
        if (p.recoveryPct != 100) notes += Loc.tr("后续恢复 {0}%", p.recoveryPct)
        return if (notes.isEmpty()) base else Loc.tr("{0}（AI 调整：{1}）", base, notes.joinToString("、"))
    }

    private suspend fun saveSession(earlyExit: Boolean): Long {
        val samples = recordedSamples.toList()
        val records = recordedRecords.toList()
        val duration = records.sumOf { it.actualDurationSeconds }
        val avg = if (samples.isNotEmpty()) {
            Math.round(samples.map { it.bpm }.average()).toInt()
        } else null
        val max = samples.maxOfOrNull { it.bpm }
        val completedRounds = countCompletedRounds(plan, records)
        val isSmart = modeUsed == WorkoutMode.SMART
        val isAdaptive = isSmart || modeUsed == WorkoutMode.AI
        val highInZone = if (isAdaptive) {
            records.filter { it.zoneKey == ZoneSlot.HARD.key && !(modeUsed == WorkoutMode.AI && it.isTimedAiWork()) }.sumOf { it.effectiveSeconds }
        } else {
            highInZoneSeconds(samples, records, maxHrUsed, zonesUsed)
        }
        // AI follow: planned = sum over ALL planned hard phases of their final target (recorded)
        // or the target they would have started with (unexecuted phases included in denominator).
        val plannedHigh = if (modeUsed == WorkoutMode.AI) {
            var seenHard = false
            plan.mapIndexed { idx, p ->
                if (p.zone != ZoneSlot.HARD) {
                    0
                } else {
                    val firstHard = !seenHard
                    seenHard = true
                    val rec = records.getOrNull(idx)
                    if (isTimedShortInterval(p)) {
                        0
                    } else if (rec != null && rec.zoneKey == ZoneSlot.HARD.key && rec.targetEffectiveSeconds > 0) {
                        rec.targetEffectiveSeconds
                    } else {
                        aiScaledTarget(
                            aiInitialTarget(p.durationSeconds, aiFollowUsed, firstHard),
                            aiPolicyUsed.targetScalePct,
                        )
                    }
                }
            }.sum()
        } else {
            highPlannedSeconds
        }
        val adaptiveTargetPct = if (modeUsed == WorkoutMode.AI) aiFollowUsed.targetPct else smartUsed.targetPct
        val adaptiveThresholdPct = if (modeUsed == WorkoutMode.AI) {
            aiFollowUsed.effectivePct(zonesUsed)
        } else {
            smartUsed.effectivePct(zonesUsed)
        }
        val session = WorkoutSession(
            templateName = templateName,
            startedAt = sessionStartedAt,
            endedAt = System.currentTimeMillis(),
            endReason = if (earlyExit) "EARLY_EXIT" else "COMPLETED",
            totalPhasesPlanned = plan.size,
            totalPhasesCompleted = countFinishedPhases(records),
            durationSeconds = duration,
            avgHr = avg,
            maxHr = max,
            maxHrUsed = maxHrUsed,
            completedRounds = completedRounds,
            totalRounds = blockRoundsTotal,
            highPlannedSeconds = plannedHigh,
            highInZoneSeconds = highInZone,
            templateSummary = if (modeUsed == WorkoutMode.AI) aiAdjustedSummary(templateSummary) else templateSummary,
            mode = modeUsed.name,
            smartTargetPct = if (isAdaptive) adaptiveTargetPct else 0,
            smartThresholdPct = if (isAdaptive) adaptiveThresholdPct else 0,
        )
        // Session-wide effective zones: include any ceiling lowered by the AI coach so old
        // records keep the thresholds that were actually in force.
        val policyHrHigh = aiPolicyUsed.hrHighPct
        val policyAerobicHigh = aiPolicyUsed.aerobicHighPct
        val snapZones = zonesUsed.map { z ->
            when {
                z.slot == ZoneSlot.HARD && policyHrHigh != null ->
                    z.copy(highPct = minOf(z.highPct, policyHrHigh))
                z.slot == ZoneSlot.AEROBIC && policyAerobicHigh != null ->
                    z.copy(highPct = minOf(z.highPct, policyAerobicHigh))
                else -> z
            }
        }
        val snapshots = snapZones.mapIndexed { index, z ->
            ZoneSnapshot(
                sessionId = 0,
                name = z.slot.key,
                colorArgb = z.slot.bandColor.toArgb(),
                bpmMin = HrMath.bpm(maxHrUsed, z.lowPct),
                bpmMax = HrMath.bpm(maxHrUsed, z.highPct),
                sortOrder = index,
                lowPct = z.lowPct,
                highPct = z.highPct,
            )
        }
        return sessionRepo.save(
            session = session,
            zoneSnapshots = snapshots,
            hrSamples = samples.map { HrSample(sessionId = 0, elapsedMs = it.elapsedSec * 1000L, bpm = it.bpm) },
            phaseRecords = records,
        )
    }

    private fun completedActualSeconds(): Int =
        recordedRecords.sumOf { it.actualDurationSeconds }

    /** Timeline of the plan; finished phases use their actual duration so skips line up. */
    private fun buildSegments(): List<PlanSegment> {
        var t = 0
        return plan.mapIndexed { i, phase ->
            val dur = if (i < recordedRecords.size) {
                recordedRecords[i].actualDurationSeconds
            } else {
                phase.durationSeconds
            }
            val zr = zonesUsed.first { it.slot == phase.zone }
            val lowPct = if (phase.zone == ZoneSlot.HARD) phase.aiHrLowPct ?: zr.lowPct else zr.lowPct
            val highPct = if (phase.zone == ZoneSlot.HARD) phase.aiHrHighPct ?: zr.highPct else zr.highPct
            PlanSegment(
                startSec = t,
                endSec = t + dur,
                lowBpm = HrMath.bpm(maxHrUsed, lowPct),
                highBpm = HrMath.bpm(maxHrUsed, highPct),
                color = phase.zone.bandColor,
            ).also { t += dur }
        }
    }

    private fun compliance(bpm: Int?, slot: ZoneSlot, maxHr: Int, zones: List<ZoneRange>): ZoneStatus {
        if (bpm == null) return ZoneStatus.UNKNOWN
        val zr = zones.first { it.slot == slot }
        val lo = HrMath.bpm(maxHr, zr.lowPct)
        val hi = HrMath.bpm(maxHr, zr.highPct)
        return when {
            bpm < lo -> ZoneStatus.TOO_LOW
            bpm > hi -> ZoneStatus.TOO_HIGH
            else -> ZoneStatus.IN_ZONE
        }
    }

    /** Smart compliance: hard phases use the effective threshold, other phases use their zone. */
    private fun smartCompliance(
        bpm: Int?,
        slot: ZoneSlot,
        maxHr: Int,
        zones: List<ZoneRange>,
        smart: SmartSettings,
    ): ZoneStatus {
        if (bpm == null) return ZoneStatus.UNKNOWN
        val zr = zones.first { it.slot == slot }
        val lowPct = if (slot == ZoneSlot.HARD) smart.effectivePct(zones) else zr.lowPct
        val lo = HrMath.bpm(maxHr, lowPct)
        val hi = HrMath.bpm(maxHr, zr.highPct)
        return when {
            bpm < lo -> ZoneStatus.TOO_LOW
            bpm > hi -> ZoneStatus.TOO_HIGH
            else -> ZoneStatus.IN_ZONE
        }
    }

    /** Safety ceiling %HRmax: 97 %, or the user's own red-zone ceiling when they set it higher. */
    private fun safetyPeakPct(zones: List<ZoneRange>): Int =
        maxOf(AI_SAFETY_PEAK_PCT, zones.first { it.slot == ZoneSlot.HARD }.highPct)

    private fun isSafetyHigh(bpm: Int?, maxHr: Int, peakPct: Int): Boolean =
        bpm != null && bpm * 100 >= maxHr * peakPct

    private fun recoveryConditionMet(
        bpm: Int?,
        peak: Int?,
        dropBpm: Int,
        maxHr: Int,
        zones: List<ZoneRange>,
    ): Boolean {
        if (bpm == null) return false
        val recHigh = HrMath.bpm(maxHr, zones.first { it.slot == ZoneSlot.RECOVERY }.highPct)
        return (peak != null && peak - bpm >= dropBpm) || bpm <= recHigh
    }

    /** Smart / AI compliance: hard phases use an effective threshold, other phases their zone. */
    private fun adaptiveCompliance(
        bpm: Int?,
        slot: ZoneSlot,
        maxHr: Int,
        zones: List<ZoneRange>,
        hardLowPct: Int,
    ): ZoneStatus {
        if (bpm == null) return ZoneStatus.UNKNOWN
        val zr = zones.first { it.slot == slot }
        val lowPct = if (slot == ZoneSlot.HARD) hardLowPct else zr.lowPct
        val lo = HrMath.bpm(maxHr, lowPct)
        val hi = HrMath.bpm(maxHr, zr.highPct)
        return when {
            bpm < lo -> ZoneStatus.TOO_LOW
            bpm > hi -> ZoneStatus.TOO_HIGH
            else -> ZoneStatus.IN_ZONE
        }
    }

    /** Seconds inside the red (hard) zone while a HARD-zone phase was running (standard mode). */
    private fun highInZoneSeconds(
        samples: List<HrPoint>,
        records: List<SessionPhaseRecord>,
        maxHr: Int,
        zones: List<ZoneRange>,
    ): Int {
        if (samples.isEmpty()) return 0
        val zr = zones.first { it.slot == ZoneSlot.HARD }
        val lo = HrMath.bpm(maxHr, zr.lowPct)
        val hi = HrMath.bpm(maxHr, zr.highPct)
        var t = 0
        val ranges = mutableListOf<IntRange>()
        records.forEach { r ->
            val dur = r.actualDurationSeconds
            if (r.zoneKey == ZoneSlot.HARD.key && dur > 0) {
                ranges += t until (t + dur)
            }
            t += dur
        }
        if (ranges.isEmpty()) return 0
        return samples.count { p -> p.bpm in lo..hi && ranges.any { p.elapsedSec in it } }
    }

    private fun triggerTransitionFeedback() {
        vibrate(longArrayOf(0, 350))
        try {
            val toneGen = ToneGenerator(AudioManager.STREAM_ALARM, 80)
            toneGen.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 300)
            Handler(Looper.getMainLooper()).postDelayed({ toneGen.release() }, 600)
        } catch (_: Exception) {
        }
    }

    private fun triggerOutOfZoneFeedback() {
        vibrate(longArrayOf(0, 150, 100, 150))
        try {
            val toneGen = ToneGenerator(AudioManager.STREAM_ALARM, 70)
            toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 200)
            Handler(Looper.getMainLooper()).postDelayed({ toneGen.release() }, 400)
        } catch (_: Exception) {
        }
    }

    private fun vibrate(pattern: LongArray) {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getApplication<Application>()
                .getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getApplication<Application>().getSystemService(Vibrator::class.java)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(pattern, -1)
        }
    }

    /**
     * Spoken line for a phase start, e.g. "开始热身，8 分钟" / "第 3 轮，进入高强度，1 分钟" /
     * "最后一轮，进入高强度，1 分钟" / "进入恢复，2 分钟" / "开始冷身，5 分钟".
     * In smart / AI modes a hard phase reads its effective target, e.g. "累计 48 秒".
     */
    private fun phaseCue(
        phase: PlanPhase,
        isFirst: Boolean,
        previous: PlanPhase?,
        targetSecondsOverride: Int? = null,
        prefix: String = "",
    ): String {
        val round = phase.roundIndex
        val total = phase.totalRounds
        val roundPrefix = if (round != null && total != null && round != previous?.roundIndex) {
            if (round == total) Loc.tr("最后一轮，") else Loc.tr("第 {0} 轮，", round)
        } else {
            ""
        }
        val verb = if (isFirst || phase.zone == ZoneSlot.EASY) Loc.tr("开始") else Loc.tr("进入")
        val spoken = if (targetSecondsOverride != null && phase.zone == ZoneSlot.HARD) {
            Loc.tr("累计 {0}", spokenDuration(targetSecondsOverride))
        } else {
            spokenDuration(phase.durationSeconds)
        }
        return Loc.tr("{0}{1}{2}{3}，{4}", prefix, roundPrefix, verb, Loc.tr(phase.name), spoken)
    }

    /**
     * Heart-rate reminder rule for the current phase, or null when this phase / direction
     * should stay quiet:
     *  - 高强度（红区）：偏低、偏高都提醒，宽限 15 秒；
     *  - 热身（高强度之前的绿区）：偏低宽限 45 秒（身体还没热开），偏高宽限 15 秒；
     *  - 恢复（蓝区）：标准模式只在偏高时提醒，宽限 45 秒；智能模式的提前结束自己会播报；
     *  - 冷身（最后一个高强度之后的绿区）：只在偏高时提醒，偏低是正常降下来了。
     */
    private fun zoneRule(
        plan: List<PlanPhase>,
        index: Int,
        status: ZoneStatus,
        isSmart: Boolean = false,
        smart: SmartSettings = SmartSettings.DEFAULT,
        isAdaptiveMode: Boolean = false,
    ): ZoneRule? {
        val phase = plan.getOrNull(index) ?: return null
        return when (phaseRole(plan, index, phase)) {
            PhaseRole.HARD -> when (status) {
                ZoneStatus.TOO_LOW -> ZoneRule(GRACE_SECONDS, Loc.tr("心率偏低，再加把劲"))
                ZoneStatus.TOO_HIGH -> ZoneRule(GRACE_SECONDS, Loc.tr("心率偏高，放慢一点"))
                else -> null
            }
            PhaseRole.WARMUP -> when (status) {
                ZoneStatus.TOO_LOW -> ZoneRule(LONG_GRACE_SECONDS, Loc.tr("心率偏低，再活动开一点"))
                ZoneStatus.TOO_HIGH -> ZoneRule(GRACE_SECONDS, Loc.tr("心率偏高，放慢一点"))
                else -> null
            }
            PhaseRole.AEROBIC -> when (status) {
                ZoneStatus.TOO_LOW -> ZoneRule(AI_AEROBIC_LOW_GRACE_SECONDS, Loc.tr("心率偏慢，加快一点"))
                ZoneStatus.TOO_HIGH -> ZoneRule(AI_AEROBIC_HIGH_GRACE_SECONDS, Loc.tr("心率偏高，放慢一点"))
                else -> null
            }
            PhaseRole.RECOVERY -> {
                // Smart mode with early exit on, and AI follow mode, stay quiet in recovery: the
                // early-exit cue / AI coach already speaks there.
                if (isSmart) {
                    if (smart.recoveryEarlyExitEnabled) return null
                } else if (isAdaptiveMode) {
                    return null
                }
                if (status == ZoneStatus.TOO_HIGH) ZoneRule(LONG_GRACE_SECONDS, Loc.tr("心率偏高，深呼吸")) else null
            }
            PhaseRole.COOLDOWN ->
                if (status == ZoneStatus.TOO_HIGH) ZoneRule(GRACE_SECONDS, Loc.tr("心率偏高，放慢一点")) else null
        }
    }

    /** 绿区阶段在高强度之前算热身，否则算冷身。 */
    private fun phaseRole(plan: List<PlanPhase>, index: Int, phase: PlanPhase): PhaseRole = when (phase.zone) {
        ZoneSlot.HARD -> PhaseRole.HARD
        ZoneSlot.AEROBIC -> PhaseRole.AEROBIC
        ZoneSlot.RECOVERY -> PhaseRole.RECOVERY
        ZoneSlot.EASY -> if (index + 1 < plan.size && plan.subList(index + 1, plan.size).any { it.zone == ZoneSlot.HARD }) {
            PhaseRole.WARMUP
        } else {
            PhaseRole.COOLDOWN
        }
    }

    /** 45 -> "45 秒", 60 -> "1 分钟", 150 -> "2 分 30 秒". */
    private fun spokenDuration(totalSeconds: Int): String {
        val s = totalSeconds.coerceAtLeast(0)
        if (s < 60) return Loc.tr("{0} 秒", s)
        val minutes = s / 60
        val seconds = s % 60
        return if (seconds == 0) Loc.tr("{0} 分钟", minutes) else Loc.tr("{0} 分 {1} 秒", minutes, seconds)
    }

    override fun onCleared() {
        super.onCleared()
        app.workoutActive = false
        timerJob?.cancel()
        notificationJob?.cancel()
        bleJob?.cancel()
        if (_state.value !is WorkoutState.Finished && _state.value !is WorkoutState.SaveFailed) {
            WorkoutForegroundService.stop(getApplication())
            // Left the workout midway: cut the current line. A finished workout keeps talking
            // on the app-scoped coach while the finish screen opens.
            app.voiceCoach.stop()
        }
    }

    companion object {
        /** HR packets older than this are stale even if the GATT link is still connected. */
        private const val HR_FRESH_WINDOW_MS = 3_000L
        /** Live chart keeps only a rolling window; full samples stay in recordedSamples for save. */
        private const val MAX_LIVE_SAMPLES = 1800
        /** Ramp-up grace before a heart-rate reminder may sound. */
        private const val GRACE_SECONDS = 15
        /** Longer grace where the body needs time to adapt: warm-up lows, recovery highs. */
        private const val LONG_GRACE_SECONDS = 45
        /** Minimum pause between two spoken heart-rate reminders. */
        private const val ZONE_VOICE_COOLDOWN_MS = 30_000L
        /** Max seconds to wait for an AI decision; after this the local rule takes over. */
        private const val AI_TIMEOUT_MS = 3_000L
        /** Chat replies may take longer than checkpoints; on timeout nothing is changed. */
        private const val AI_CHAT_TIMEOUT_MS = 10_000L
        /** Minimum gap between two proactive coach check-ins. */
        private const val AI_PROACTIVE_COOLDOWN_MS = 120_000L
        /** How many times AI may extend one hard round after reaching the target. */
        private const val MAX_AI_EXTENDS = 2
    }
}

private data class PendingChatAction(
    val adjustment: AiAdjustment,
    val say: String,
    val phaseIndex: Int,
    /** Epoch / plan revision / phase the card was proposed for. */
    val epoch: Int,
    val planRevision: Int,
)

private data class PlanChangePlan(
    val policy: AiPolicy,
    val newPlan: List<PlanPhase>,
    val blockRoundsTotalAfter: Int,
    val lines: List<String>,
    val appliedCount: Int,
    val addCount: Int,
    val removeCount: Int,
    val changedBlock: Long?,
    val oldBlockTotal: Int,
    val roundDetail: String,
)

private data class ChatApplyOutcome(
    val lines: List<String>,
    val appliedCount: Int,
    val say: String,
    val endOffer: Boolean,
)
