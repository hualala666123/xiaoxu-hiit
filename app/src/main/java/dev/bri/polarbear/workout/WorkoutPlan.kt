package dev.bri.polarbear.workout

import androidx.compose.ui.graphics.Color
import dev.bri.polarbear.ui.theme.ZoneBlue
import dev.bri.polarbear.ui.theme.ZoneBlueBg
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneBlueText
import dev.bri.polarbear.ui.theme.ZoneGray
import dev.bri.polarbear.ui.theme.ZoneGreen
import dev.bri.polarbear.ui.theme.ZoneGreenBg
import dev.bri.polarbear.ui.theme.ZoneGreenDark
import dev.bri.polarbear.ui.theme.ZoneGreenText
import dev.bri.polarbear.ui.theme.ZoneRed
import dev.bri.polarbear.ui.theme.ZoneRedBg
import dev.bri.polarbear.ui.theme.ZoneRedDeep
import dev.bri.polarbear.ui.theme.ZoneRedDeepText
import dev.bri.polarbear.ui.theme.ZoneRedText
import dev.bri.polarbear.ui.theme.ZoneTeal
import dev.bri.polarbear.ui.theme.ZoneTealBg
import dev.bri.polarbear.ui.theme.ZoneTealDark
import dev.bri.polarbear.ui.theme.ZoneTealText
import dev.bri.polarbear.util.HrMath
import dev.bri.polarbear.util.Loc
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.util.formatMinutesLabel

/**
 * The three target heart-rate zones. Each has a default percentage range (editable by the user),
 * a fixed colour role and a default meaning.
 */
enum class ZoneSlot(
    val key: String,
    val defaultLowPct: Int,
    val defaultHighPct: Int,
    val bandColor: Color,
    val lightBg: Color,
    val mainText: Color,
    val labelText: Color,
) {
    EASY("easy", 50, 60, ZoneGreen, ZoneGreenBg, ZoneGreenText, ZoneGreenDark),
    /** Steady-state aerobic zone: independent of the three HIIT zones (may overlap RECOVERY). */
    AEROBIC("aerobic", 60, 75, ZoneTeal, ZoneTealBg, ZoneTealText, ZoneTealDark),
    RECOVERY("recovery", 60, 70, ZoneBlue, ZoneBlueBg, ZoneBlueText, ZoneBlueDark),
    HARD("hard", 80, 95, ZoneRed, ZoneRedBg, ZoneRedDeepText, ZoneRedText);

    /** What this zone is usually used for. */
    val hint: String
        get() = when (this) {
            EASY -> Loc.tr("热身 / 冷身")
            AEROBIC -> Loc.tr("有氧 / 稳态")
            RECOVERY -> Loc.tr("恢复")
            HARD -> Loc.tr("高强度 / 冲刺")
        }

    companion object {
        fun fromKey(key: String?): ZoneSlot? = entries.firstOrNull { it.key == key }

        /** Old records stored only the phase name; map the built-in names back to a zone. */
        fun fromLegacyName(name: String): ZoneSlot? = when (name) {
            "热身", "冷身" -> EASY
            "有氧", "慢跑", "快走" -> AEROBIC
            "恢复" -> RECOVERY
            "高强度" -> HARD
            else -> null
        }
    }
}

/** Current percentage range of one zone (global setting, shared by all templates). */
data class ZoneRange(
    val slot: ZoneSlot,
    val lowPct: Int,
    val highPct: Int,
) {
    fun pctLabel(): String = "$lowPct–${highPct}%"
    fun pctHrmax(): String = "$lowPct–${highPct}% HRmax"
    fun bpmRange(maxHr: Int): String = HrMath.bpmRange(maxHr, lowPct, highPct)
}

const val ZONE_MIN_PCT = 30
/** Aerobic zone can be set independently of the HIIT zones: 40–90 %. */
const val AEROBIC_ZONE_MIN_PCT = 40
const val AEROBIC_ZONE_MAX_PCT = 90

/** AI / smart aerobic phase: effective target as a percentage of the template duration. */
const val AEROBIC_TARGET_PCT = 80
/** AI aerobic follow limits (seconds / counts). */
const val AI_AEROBIC_EXTEND_MIN_SECONDS = 60
const val AI_AEROBIC_EXTEND_MAX_SECONDS = 300
const val AI_AEROBIC_MAX_TEMPLATE_PCT = 125
const val AI_AEROBIC_SESSION_EXTEND_CAP_SECONDS = 900
/** User-approved "keep going" at the aerobic cap may extend beyond the AI limits (safety bound). */
const val AI_AEROBIC_USER_CAP_TEMPLATE_PCT = 200
const val AI_AEROBIC_USER_SESSION_EXTEND_CAP_SECONDS = 1800

/**
 * Wall-clock seconds to add to the aerobic cap so the remaining effective target can still be
 * accumulated at the configured [targetPct] (rounded up to whole minutes, with a small buffer).
 */
fun aerobicCapExtendNeeded(remainingEffectiveSec: Int, targetPct: Int): Int {
    val remaining = remainingEffectiveSec.coerceAtLeast(0)
    if (remaining == 0) return 0
    val pct = targetPct.coerceIn(50, 100)
    val raw = remaining * 100.0 / pct + 30.0
    return (Math.ceil(raw / 60.0).toInt() * 60).coerceAtLeast(AI_AEROBIC_EXTEND_MIN_SECONDS)
}
const val AI_AEROBIC_WALK_MIN_SECONDS = 30
const val AI_AEROBIC_WALK_MAX_SECONDS = 120
const val AI_AEROBIC_WALKS_PER_PHASE = 2
const val AI_AEROBIC_WALK_GAP_SECONDS = 300
const val AI_AEROBIC_HIGH_GRACE_SECONDS = 20
const val AI_AEROBIC_LOW_GRACE_SECONDS = 20
const val AI_AEROBIC_CEILING_STEP_MAX = 8

/** Execution mode chosen on the home screen. */
enum class WorkoutMode(val key: String) {
    STANDARD("standard"),
    SMART("smart"),
    /** AI follow mode: checkpoints ask DeepSeek to adjust the current round live. */
    AI("ai");

    companion object {
        fun fromKey(key: String?): WorkoutMode = entries.firstOrNull { it.key == key } ?: STANDARD
    }
}

/** How chatty the AI-follow voice coach is during a workout. */
enum class AiVoiceLevel(val key: String, val label: String) {
    QUIET("quiet", "安静"),
    STANDARD("standard", "标准"),
    DETAILED("detailed", "详细");

    companion object {
        fun fromKey(key: String?): AiVoiceLevel = entries.firstOrNull { it.key == key } ?: STANDARD
    }
}

/**
 * Global settings for AI follow mode. AI is called at checkpoints during a workout and may only
 * adjust the current hard-phase target / recovery cap within the limits configured here; every
 * request falls back to local rules when it times out or there is no API key.
 */
data class AiFollowSettings(
    /** Initial hard-phase target as a percentage of the template phase duration. */
    val targetPct: Int = 80,
    /** Only readings at or above this % of HRmax count as effective high-intensity seconds. */
    val thresholdPct: Int = 85,
    /** Hard phase cap = template duration + min(this, 25% of template); the most AI can extend to. */
    val maxExtendSeconds: Int = 60,
    /** Upper bound for AI's single hard-phase adjustment; the real limit is 25% of the phase. */
    val workAdjustSeconds: Int = 60,
    /** Upper bound for AI's single recovery adjustment; the real limit is 35% of the recovery. */
    val recoveryAdjustSeconds: Int = 60,
    /** Absolute floor for early recovery exit; the real minimum is max(this, half the template). */
    val minRecoverySeconds: Int = 30,
    val voiceLevel: AiVoiceLevel = AiVoiceLevel.STANDARD,
    /** When false (or without an API key) the checkpoints use local rules instead of AI. */
    val aiEnabled: Boolean = true,
    /** Keep the template duration; time in zone is recorded for review, not for ending the phase. */
    val aerobicFixedDuration: Boolean = false,
    /** Optional opening warm-up, with a bounded local time extension. */
    val dynamicWarmup: Boolean = false,
) {
    /** Effective threshold actually used, clamped into the current red zone. */
    fun effectivePct(zones: List<ZoneRange>): Int = thresholdPct.coerceIn(effectiveThresholdBounds(zones))

    fun normalized(zones: List<ZoneRange>): AiFollowSettings = copy(
        targetPct = targetPct.coerceIn(60, 100),
        thresholdPct = effectivePct(zones),
        maxExtendSeconds = maxExtendSeconds.coerceIn(15, 120),
        workAdjustSeconds = workAdjustSeconds.coerceIn(10, 90),
        recoveryAdjustSeconds = recoveryAdjustSeconds.coerceIn(15, 90),
        minRecoverySeconds = minRecoverySeconds.coerceIn(0, 60),
    )

    companion object {
        val DEFAULT = AiFollowSettings()
    }
}

/**
 * AI-follow rule constants, tuned against the interval-training evidence:
 *  - HR lags 60–90 s, so the first hard bout of a session may be cut short by the coach;
 *  - after a hard effort a 25 bpm drop is only "good", not recovered, so early exit needs 30 bpm
 *    and at least half of the template recovery;
 *  - AI additions are capped per session so a template cannot silently balloon.
 *
 * User-configured thresholds and targets are always honored as set (clamped only into the
 * user's own red zone); the app never silently substitutes a lower threshold or target.
 */
const val AI_RECOVERY_DROP_BPM = 30
const val AI_RECOVERY_STABLE_SECONDS = 15
/** Hard safety guard: at/above this % of HRmax for this many seconds, the round is cut locally. */
const val AI_SAFETY_PEAK_PCT = 97
const val AI_SAFETY_PEAK_SECONDS = 5

/** Total extra work AI may add across one whole session (kept for the per-phase budget check). */
const val AI_SESSION_EXTEND_BUDGET_SECONDS = 60
/** How many times AI may extend the same hard phase (checkpoints + chat). */
const val AI_MAX_EXTENDS_PER_ROUND = 4

/**
 * Session-wide coach permissions (see AiPolicy). The AI is given wide latitude to run today's
 * session; only the hard safety floors below are enforced locally.
 */
const val AI_TOTAL_HARD_WORK_PCT = 200
const val AI_MAX_ADDED_ROUNDS_PCT = 100
const val AI_MIN_TARGET_SCALE_PCT = 40
const val AI_MAX_TARGET_SCALE_PCT = 120
const val AI_RECOVERY_SCALE_MIN_PCT = 50
const val AI_RECOVERY_SCALE_MAX_PCT = 300
const val AI_RECOVERY_EXTRA_CAP_SECONDS = 300
const val AI_HR_LOW_FLOOR_PCT = 65
const val AI_HR_HIGH_FLOOR_PCT = 80
const val AI_HR_MAX_STEP_PCT = 20

private fun roundTo5(seconds: Int): Int = ((seconds + 2) / 5) * 5

/** Effective target for one hard phase, e.g. 60 s at 80% -> 48 s. */
fun aiInitialTarget(durationSeconds: Int, targetPct: Int): Int =
    smartTargetSeconds(durationSeconds, targetPct)

/**
 * Threshold actually used for a hard phase: exactly the user's configured threshold (clamped
 * only into the user's own red zone). Short intervals no longer get a hidden 80 % override.
 */
fun aiEffectiveThresholdPct(
    @Suppress("UNUSED_PARAMETER") templateSeconds: Int,
    settings: AiFollowSettings,
    zones: List<ZoneRange>,
): Int = settings.effectivePct(zones)

/** Target percentage for a hard phase: always the user's configured 初始目标. */
fun aiTargetPctFor(
    @Suppress("UNUSED_PARAMETER") templateSeconds: Int,
    settings: AiFollowSettings,
    @Suppress("UNUSED_PARAMETER") isFirstHard: Boolean,
): Int = settings.targetPct.coerceIn(60, 100)

/** Initial effective-time target for a hard phase (before any AI adjustment). */
fun aiInitialTarget(templateSeconds: Int, settings: AiFollowSettings, isFirstHard: Boolean): Int =
    smartTargetSeconds(templateSeconds, aiTargetPctFor(templateSeconds, settings, isFirstHard))

/**
 * Initial target for an AI aerobic phase. Fixed-duration mode uses the template duration;
 * otherwise it uses the same "初始目标" percentage as hard phases (default 80%).
 */
fun aiAerobicInitialTarget(templateSeconds: Int, settings: AiFollowSettings): Int =
    if (settings.aerobicFixedDuration) templateSeconds
    else Math.round(templateSeconds.coerceAtLeast(1) * settings.targetPct.coerceIn(60, 100) / 100.0)
        .toInt().coerceAtLeast(1)

/** Largest single hard-phase adjustment AI may make: 25% of the phase, clamped 5–setting seconds. */
fun aiWorkAdjustLimit(templateSeconds: Int, settings: AiFollowSettings): Int =
    minOf(settings.workAdjustSeconds, roundTo5(templateSeconds * 25 / 100).coerceAtLeast(5)).coerceAtLeast(5)

/** Hard phase may run past the template by at most 25% (15 s–setting cap, capped by the setting). */
fun aiHardCapExtension(templateSeconds: Int, settings: AiFollowSettings): Int =
    minOf(settings.maxExtendSeconds, roundTo5(templateSeconds * 25 / 100).coerceAtLeast(15)).coerceAtLeast(15)

fun aiHardCapSeconds(templateSeconds: Int, settings: AiFollowSettings): Int =
    templateSeconds + aiHardCapExtension(templateSeconds, settings)

/** Largest single recovery adjustment: 35% of the recovery, clamped 10–60 / setting seconds. */
fun aiRecoveryAdjustLimit(templateSeconds: Int, settings: AiFollowSettings): Int =
    minOf(settings.recoveryAdjustSeconds, roundTo5(templateSeconds * 35 / 100).coerceIn(10, 60))
        .coerceAtLeast(10)

/** Earliest a recovery may end early: half the template, at least the configured floor. */
fun aiMinRecoverySeconds(templateSeconds: Int, settings: AiFollowSettings): Int {
    val base = templateSeconds.coerceAtLeast(10)
    return maxOf(settings.minRecoverySeconds, roundTo5(base / 2)).coerceAtMost(base)
}

/** Recovery cap bounds: 0.5× template up to min(3× template, template + 300 s). */
fun recoveryCapBounds(templateSeconds: Int, settings: AiFollowSettings): IntRange {
    val base = templateSeconds.coerceAtLeast(10)
    val lo = maxOf(base / 2, aiMinRecoverySeconds(templateSeconds, settings))
    val hi = minOf(base * 3, base + AI_RECOVERY_EXTRA_CAP_SECONDS)
    return lo..maxOf(lo, hi)
}

/**
 * Session-level adjustments agreed with the AI coach. Intensity dials can only go down; the
 * volume ceiling (plan hard time + AI added seconds + added rounds ≤ 200 % of the original)
 * is enforced by the engine, not by the model. The AI may add or remove unstarted rounds
 * through chat (up to +100 % of the original rounds and within the hard-work budget).
 */
data class AiPolicy(
    /** Scale (%) applied to the target of hard phases that have not started yet: 40–120. */
    val targetScalePct: Int = 100,
    /** Effective HR threshold override (%HRmax) for hard phases (within the allowed floor..setting). */
    val hrLowPct: Int? = null,
    /** Hard-zone ceiling override (%HRmax) (within the allowed floor..user zone high). */
    val hrHighPct: Int? = null,
    /** Scale (%) applied to the cap of recoveries that have not started yet: 50–300. */
    val recoveryPct: Int = 100,
    val addedRounds: Int = 0,
    val removedRounds: Int = 0,
    /** Aerobic ceiling override (%HRmax): only ever lowered (2–8 points, floor = aerobic low + 3). */
    val aerobicHighPct: Int? = null,
) {
    val isActive: Boolean
        get() = targetScalePct != 100 || hrLowPct != null || hrHighPct != null ||
            recoveryPct != 100 || addedRounds > 0 || removedRounds > 0 || aerobicHighPct != null
}

/** Scale a hard-phase effective target for later rounds, e.g. 3:12 at 78 % → 2:30. */
fun aiScaledTarget(baseTargetSeconds: Int, scalePct: Int): Int =
    Math.round(baseTargetSeconds.coerceAtLeast(1) * scalePct.coerceIn(AI_MIN_TARGET_SCALE_PCT, AI_MAX_TARGET_SCALE_PCT) / 100.0)
        .toInt().coerceAtLeast(5)

/** Recovery cap for a later recovery: base (+ safety bonus) scaled by the policy, clamped into bounds. */
fun aiRecoveryCapFor(templateSeconds: Int, bonusSeconds: Int, settings: AiFollowSettings, recoveryPct: Int): Int {
    val base = templateSeconds.coerceAtLeast(10)
    val scaled = Math.round(base * recoveryPct.coerceIn(AI_RECOVERY_SCALE_MIN_PCT, AI_RECOVERY_SCALE_MAX_PCT) / 100.0).toInt()
    val withBonus = scaled + bonusSeconds.coerceAtLeast(0)
    val bounds = recoveryCapBounds(base, settings)
    return withBonus.coerceIn(bounds.first, bounds.last)
}

/**
 * Editable parameters of the smart (heart-rate gated) mode. All fields are global and stored in
 * UserSettings; a normalized snapshot is taken when a workout starts.
 */
data class SmartSettings(
    /** Only readings at or above this % of HRmax count as effective high-intensity seconds. */
    val thresholdPct: Int = 85,
    /** Target effective time as a percentage of the template phase duration. */
    val targetPct: Int = 80,
    /** A hard phase may run at most this many seconds past its template duration. */
    val maxExtendSeconds: Int = 60,
    /** Whether a recovery phase may end early once heart rate has dropped enough. */
    val recoveryEarlyExitEnabled: Boolean = true,
    /** Earliest a recovery phase may end early. */
    val minRecoverySeconds: Int = 30,
    /** Required drop from the preceding hard phase's peak, in bpm. */
    val recoveryDropBpm: Int = 25,
    /** The drop condition must hold for this many consecutive seconds. */
    val recoveryStableSeconds: Int = 15,
) {
    /** Effective threshold actually used, clamped into the current red zone. */
    fun effectivePct(zones: List<ZoneRange>): Int = thresholdPct.coerceIn(effectiveThresholdBounds(zones))

    fun normalized(zones: List<ZoneRange>): SmartSettings = copy(
        thresholdPct = effectivePct(zones),
        targetPct = targetPct.coerceIn(60, 100),
        maxExtendSeconds = maxExtendSeconds.coerceIn(0, 120),
        minRecoverySeconds = minRecoverySeconds.coerceIn(0, 60),
        recoveryDropBpm = recoveryDropBpm.coerceIn(15, 40),
        recoveryStableSeconds = recoveryStableSeconds.coerceIn(5, 30),
    )

    companion object {
        val DEFAULT = SmartSettings()
    }
}

/** Allowed range for the effective threshold: the user's current red (hard) zone, nothing hidden. */
fun effectiveThresholdBounds(zones: List<ZoneRange>): IntRange {
    val hard = normalizeZones(zones).first { it.slot == ZoneSlot.HARD }
    return hard.lowPct..hard.highPct
}

/** A qualifying but already counted reading preserves the streak without adding time. */
internal fun advanceHeartRateStreak(previous: Int, conditionMet: Boolean, hasNewPacket: Boolean): Int = when {
    !conditionMet -> 0
    hasNewPacket -> previous + 1
    else -> previous
}

/** Effective target for one hard phase, e.g. 60 s at 80% -> 48 s. */
fun smartTargetSeconds(phaseDurationSeconds: Int, targetPct: Int): Int =
    Math.round(phaseDurationSeconds.coerceAtLeast(1) * targetPct.coerceIn(1, 100) / 100.0)
        .toInt().coerceAtLeast(1)

fun defaultZoneRanges(): List<ZoneRange> =
    ZoneSlot.entries.map { ZoneRange(it, it.defaultLowPct, it.defaultHighPct) }

/** Safe accessor for one zone's range (normalises defaults when missing). */
fun zoneRangeOf(zones: List<ZoneRange>, slot: ZoneSlot): ZoneRange =
    zones.firstOrNull { it.slot == slot } ?: ZoneRange(slot, slot.defaultLowPct, slot.defaultHighPct)

/**
 * Clamp loaded ranges into a valid order: EASY → RECOVERY → HARD stay non-overlapping
 * (green → blue → red); AEROBIC is independent and may overlap RECOVERY (40–90 %).
 */
fun normalizeZones(input: List<ZoneRange>): List<ZoneRange> {
    val by = input.associateBy { it.slot }
    val easyIn = by[ZoneSlot.EASY] ?: ZoneRange(ZoneSlot.EASY, 50, 60)
    val aeroIn = by[ZoneSlot.AEROBIC] ?: ZoneRange(ZoneSlot.AEROBIC, 60, 75)
    val recIn = by[ZoneSlot.RECOVERY] ?: ZoneRange(ZoneSlot.RECOVERY, 60, 70)
    val hardIn = by[ZoneSlot.HARD] ?: ZoneRange(ZoneSlot.HARD, 80, 95)

    val easyHigh = easyIn.highPct.coerceIn(ZONE_MIN_PCT + 1, 98)
    val easyLow = easyIn.lowPct.coerceIn(ZONE_MIN_PCT, easyHigh - 1)
    val easy = ZoneRange(ZoneSlot.EASY, easyLow, easyHigh)

    val recLow = recIn.lowPct.coerceIn(easy.highPct, 98)
    val recHigh = recIn.highPct.coerceIn(recLow + 1, 99)
    val rec = ZoneRange(ZoneSlot.RECOVERY, recLow, recHigh)

    val hardLow = hardIn.lowPct.coerceIn(rec.highPct, 99)
    val hardHigh = hardIn.highPct.coerceIn(hardLow + 1, 100)
    val hard = ZoneRange(ZoneSlot.HARD, hardLow, hardHigh)

    val aeroLow = aeroIn.lowPct.coerceIn(AEROBIC_ZONE_MIN_PCT, AEROBIC_ZONE_MAX_PCT - 1)
    val aeroHigh = aeroIn.highPct.coerceIn(aeroLow + 1, AEROBIC_ZONE_MAX_PCT)
    val aerobic = ZoneRange(ZoneSlot.AEROBIC, aeroLow, aeroHigh)
    return ZoneSlot.entries.map { slot -> when (slot) {
        ZoneSlot.EASY -> easy
        ZoneSlot.AEROBIC -> aerobic
        ZoneSlot.RECOVERY -> rec
        ZoneSlot.HARD -> hard
    } }
}

/**
 * Apply a new [lowPct]/[highPct] to one zone and clamp everything so the three zones stay ordered:
 * EASY.high ≤ RECOVERY.low < RECOVERY.high ≤ HARD.low < HARD.high ≤ 100, EASY.low ≥ 30.
 */
fun adjustZoneRange(
    zones: List<ZoneRange>,
    slot: ZoneSlot,
    lowPct: Int,
    highPct: Int,
): List<ZoneRange> {
    val z = normalizeZones(zones)
    val easy = zoneRangeOf(z, ZoneSlot.EASY)
    val rec = zoneRangeOf(z, ZoneSlot.RECOVERY)
    val hard = zoneRangeOf(z, ZoneSlot.HARD)
    val updated = when (slot) {
        ZoneSlot.AEROBIC -> {
            val lo = lowPct.coerceIn(AEROBIC_ZONE_MIN_PCT, AEROBIC_ZONE_MAX_PCT - 1)
            val hi = highPct.coerceIn(lo + 1, AEROBIC_ZONE_MAX_PCT)
            ZoneRange(slot, lo, hi)
        }
        ZoneSlot.EASY -> {
            val hi = highPct.coerceIn(ZONE_MIN_PCT + 1, rec.lowPct)
            val lo = lowPct.coerceIn(ZONE_MIN_PCT, hi - 1)
            ZoneRange(slot, lo, hi)
        }
        ZoneSlot.RECOVERY -> {
            val hi = highPct.coerceIn(easy.highPct + 1, hard.lowPct)
            val lo = lowPct.coerceIn(easy.highPct, hi - 1)
            ZoneRange(slot, lo, hi)
        }
        ZoneSlot.HARD -> {
            val hi = highPct.coerceIn(rec.highPct + 1, 100)
            val lo = lowPct.coerceIn(rec.highPct, hi - 1)
            ZoneRange(slot, lo, hi)
        }
    }
    return normalizeZones(z.map { if (it.slot == slot) updated else it })
}

/** Reset one zone to its built-in default, clamped to its neighbours. */
fun resetZoneRange(zones: List<ZoneRange>, slot: ZoneSlot): List<ZoneRange> =
    if (slot == ZoneSlot.AEROBIC) {
        adjustZoneRange(normalizeZones(zones), slot, slot.defaultLowPct, slot.defaultHighPct)
    } else {
        adjustZoneRange(zones, slot, slot.defaultLowPct, slot.defaultHighPct)
    }

// ---------------------------------------------------------------------------
// Templates
// ---------------------------------------------------------------------------

const val TEMPLATE_PHASE_MIN_SECONDS = 5
const val TEMPLATE_PHASE_MAX_SECONDS = 7200
val TEMPLATE_PHASE_DURATION_RANGE = TEMPLATE_PHASE_MIN_SECONDS..TEMPLATE_PHASE_MAX_SECONDS

data class TemplatePhase(
    val name: String,
    val durationSeconds: Int,
    val zone: ZoneSlot,
)

sealed class TemplateItem {
    data class PhaseItem(val phase: TemplatePhase) : TemplateItem()
    data class BlockItem(val repeatCount: Int, val phases: List<TemplatePhase>) : TemplateItem()
}

data class WorkoutTemplate(
    val id: Long,
    val name: String,
    val isDefault: Boolean = false,
    val items: List<TemplateItem>,
    /**
     * Built-in max-heart-rate field test: always runs with fixed timing (never smart gating)
     * and suppresses out-of-zone "slow down / speed up" prompts.
     */
    val isMaxHrTest: Boolean = false,
)

/** Built-in beginner template: 8:00 warm-up → 8 × (1:00 high + 2:00 recovery) → 5:00 cool-down. */
object DefaultTemplate {
    const val NAME = "入门 · 8×1 间歇"

    /** Name used by 1.0–1.2 installs; renamed automatically on upgrade. */
    const val LEGACY_NAME = "默认模板"
    const val ROUNDS = 8

    fun items(): List<TemplateItem> = listOf(
        TemplateItem.PhaseItem(TemplatePhase("热身", 8 * 60, ZoneSlot.EASY)),
        TemplateItem.BlockItem(
            repeatCount = ROUNDS,
            phases = listOf(
                TemplatePhase("高强度", 60, ZoneSlot.HARD),
                TemplatePhase("恢复", 2 * 60, ZoneSlot.RECOVERY),
            ),
        ),
        TemplateItem.PhaseItem(TemplatePhase("冷身", 5 * 60, ZoneSlot.EASY)),
    )

    /** Default pair used when the user adds a new repeat block. */
    fun newBlock(): TemplateItem.BlockItem = TemplateItem.BlockItem(
        repeatCount = 4,
        phases = listOf(
            TemplatePhase("高强度", 60, ZoneSlot.HARD),
            TemplatePhase("恢复", 2 * 60, ZoneSlot.RECOVERY),
        ),
    )
}

/** A built-in preset supplied by [PresetTemplates]. */
data class PresetTemplate(
    val name: String,
    val items: List<TemplateItem>,
    val isMaxHrTest: Boolean = false,
)

/** Extra built-in templates seeded once (editable and deletable like a user-created one). */
object PresetTemplates {
    const val FAT_LOSS_4X4 = "减脂 · 4×4 经典"
    const val ADVANCED_10X1 = "进阶 · 10×1 分钟"
    const val CONTINUOUS_AEROBIC = "内脏脂肪 · 持续高强有氧"
    const val MAX_HR_TEST = "最大心率测试 · 5 分钟"
    const val AEROBIC_STEADY_30 = "有氧 · 30 分钟稳态"
    const val AEROBIC_ENDURANCE_45 = "有氧 · 45 分钟耐力"

    /** 1.5.0 seeded a 30-minute three-bout version; replaced once by the short test. */
    const val LEGACY_MAX_HR_TEST = "最大心率测试 · 3×3 渐进"

    fun all(): List<PresetTemplate> = listOf(
        // 8:00 warm-up → 4 × (4:00 high @85–95% + 3:00 recovery) → 5:00 cool-down = 41:00.
        PresetTemplate(
            FAT_LOSS_4X4,
            listOf(
                TemplateItem.PhaseItem(TemplatePhase("热身", 8 * 60, ZoneSlot.EASY)),
                TemplateItem.BlockItem(
                    repeatCount = 4,
                    phases = listOf(
                        TemplatePhase("高强度", 4 * 60, ZoneSlot.HARD),
                        TemplatePhase("恢复", 3 * 60, ZoneSlot.RECOVERY),
                    ),
                ),
                TemplateItem.PhaseItem(TemplatePhase("冷身", 5 * 60, ZoneSlot.EASY)),
            ),
        ),
        // 8:00 warm-up → 10 × (1:00 high + 1:00 recovery) → 5:00 cool-down = 33:00.
        PresetTemplate(
            ADVANCED_10X1,
            listOf(
                TemplateItem.PhaseItem(TemplatePhase("热身", 8 * 60, ZoneSlot.EASY)),
                TemplateItem.BlockItem(
                    repeatCount = 10,
                    phases = listOf(
                        TemplatePhase("高强度", 60, ZoneSlot.HARD),
                        TemplatePhase("恢复", 60, ZoneSlot.RECOVERY),
                    ),
                ),
                TemplateItem.PhaseItem(TemplatePhase("冷身", 5 * 60, ZoneSlot.EASY)),
            ),
        ),
        // Sustained vigorous aerobic: 8:00 warm-up → 25:00 continuous high → 5:00 recovery → 7:00 cool-down = 45:00.
        PresetTemplate(
            CONTINUOUS_AEROBIC,
            listOf(
                TemplateItem.PhaseItem(TemplatePhase("热身", 8 * 60, ZoneSlot.EASY)),
                TemplateItem.PhaseItem(TemplatePhase("高强度持续有氧", 25 * 60, ZoneSlot.HARD)),
                TemplateItem.PhaseItem(TemplatePhase("恢复", 5 * 60, ZoneSlot.RECOVERY)),
                TemplateItem.PhaseItem(TemplatePhase("冷身", 7 * 60, ZoneSlot.EASY)),
            ),
        ),
        // Steady-state aerobic: 5:00 easy warm-up → 30:00 aerobic (60–75 %) → 5:00 cool-down = 40:00.
        PresetTemplate(
            AEROBIC_STEADY_30,
            listOf(
                TemplateItem.PhaseItem(TemplatePhase("热身", 5 * 60, ZoneSlot.EASY)),
                TemplateItem.PhaseItem(TemplatePhase("有氧", 30 * 60, ZoneSlot.AEROBIC)),
                TemplateItem.PhaseItem(TemplatePhase("冷身", 5 * 60, ZoneSlot.EASY)),
            ),
        ),
        // Longer steady aerobic: 5:00 warm-up → 35:00 aerobic → 5:00 cool-down = 45:00.
        PresetTemplate(
            AEROBIC_ENDURANCE_45,
            listOf(
                TemplateItem.PhaseItem(TemplatePhase("热身", 5 * 60, ZoneSlot.EASY)),
                TemplateItem.PhaseItem(TemplatePhase("有氧", 35 * 60, ZoneSlot.AEROBIC)),
                TemplateItem.PhaseItem(TemplatePhase("冷身", 5 * 60, ZoneSlot.EASY)),
            ),
        ),
        // Short max-HR test: 2:00 easy warm-up → 3:00 all-out → done (5:00 total).
        // Keep the highest heart rate from the all-out bout; stop early any time and the best
        // reading so far is still saved. Running or uphill gives a higher value than cycling.
        PresetTemplate(
            MAX_HR_TEST,
            listOf(
                TemplateItem.PhaseItem(TemplatePhase("热身", 2 * 60, ZoneSlot.EASY)),
                TemplateItem.PhaseItem(TemplatePhase("全力", 3 * 60, ZoneSlot.HARD)),
            ),
            isMaxHrTest = true,
        ),
    )

    /** Old 30-minute layout seeded by 1.5.0; matched once so untouched copies can be replaced. */
    fun legacyLongTestItems(): List<TemplateItem> = listOf(
        TemplateItem.PhaseItem(TemplatePhase("热身", 10 * 60, ZoneSlot.EASY)),
        TemplateItem.BlockItem(
            repeatCount = 3,
            phases = listOf(
                TemplatePhase("快跑", 3 * 60, ZoneSlot.HARD),
                TemplatePhase("慢走恢复", 2 * 60, ZoneSlot.RECOVERY),
            ),
        ),
        TemplateItem.PhaseItem(TemplatePhase("冷身", 5 * 60, ZoneSlot.EASY)),
    )

    /** Short usage hint shown under a built-in template card (by name; gone if renamed). */
    fun tip(name: String): String? = when (name) {
        DefaultTemplate.NAME -> Loc.tr("新手前 4 周用，每周 2–3 次")
        FAT_LOSS_4X4 -> Loc.tr("建议每周 3 次 · 隔天 · 优先跑步或爬坡")
        ADVANCED_10X1 -> Loc.tr("能轻松做完 4×4 再上 · 每周 1–2 次")
        CONTINUOUS_AEROBIC -> Loc.tr("每周 3 次 · 隔天 · 单次 30–45 分钟")
        MAX_HR_TEST -> Loc.tr("热身 2:00 → 全力 3:00；中途可随时结束")
        AEROBIC_STEADY_30 -> Loc.tr("稳态有氧 · 心率 60–75%，能说整句话；每周 2–3 次")
        AEROBIC_ENDURANCE_45 -> Loc.tr("有氧耐力 · 35 分钟连续，先练熟 30 分钟版再上")
        else -> null
    }
}

fun countTemplatePhases(items: List<TemplateItem>): Int = items.sumOf { item ->
    when (item) {
        is TemplateItem.PhaseItem -> 1
        is TemplateItem.BlockItem -> if (item.repeatCount > 0) item.phases.size else 0
    }
}

fun templateTotalSeconds(items: List<TemplateItem>): Int = items.sumOf { item ->
    when (item) {
        is TemplateItem.PhaseItem -> item.phase.durationSeconds.coerceAtLeast(0)
        is TemplateItem.BlockItem -> item.repeatCount.coerceAtLeast(0) *
            item.phases.sumOf { it.durationSeconds.coerceAtLeast(0) }
    }
}

/** Sum of repeat counts of all blocks (0 when the template has no repeat block). */
fun templateTotalRounds(items: List<TemplateItem>): Int =
    items.filterIsInstance<TemplateItem.BlockItem>().sumOf { it.repeatCount.coerceAtLeast(0) }

private fun blockShort(item: TemplateItem.BlockItem): String {
    if (item.phases.isEmpty()) return Loc.tr("×{0} 轮", item.repeatCount)
    val allWholeMinutes = item.phases.all { it.durationSeconds >= 60 && it.durationSeconds % 60 == 0 }
    return if (allWholeMinutes) {
        val parts = item.phases.joinToString(" + ") { (it.durationSeconds / 60).toString() }
        Loc.tr("{0} 分钟 × {1} 轮", parts, item.repeatCount)
    } else {
        val parts = item.phases.joinToString(" + ") { formatMinSec(it.durationSeconds) }
        Loc.tr("{0} × {1} 轮", parts, item.repeatCount)
    }
}

/** e.g. "共 37 分钟 · 1 + 2 分钟 × 8 轮". */
fun templateSummaryLine(items: List<TemplateItem>): String {
    val parts = mutableListOf(Loc.tr("共 {0}", formatMinutesLabel(templateTotalSeconds(items))))
    items.filterIsInstance<TemplateItem.BlockItem>().forEach { parts += blockShort(it) }
    return parts.joinToString(" · ")
}

/** e.g. "热身 8:00 · ×8 轮（高强度 1:00 / 恢复 2:00）· 冷身 5:00". */
fun templateStructureLine(items: List<TemplateItem>): String {
    if (items.isEmpty()) return Loc.tr("还没有阶段")
    return items.joinToString(" · ") { item ->
        when (item) {
            is TemplateItem.PhaseItem ->
                Loc.tr("{0} {1}", Loc.tr(item.phase.name), formatMinSec(item.phase.durationSeconds))
            is TemplateItem.BlockItem ->
                if (item.phases.isEmpty()) Loc.tr("×{0} 轮", item.repeatCount)
                else Loc.tr("×{0} 轮（{1}）", item.repeatCount,
                    item.phases.joinToString(" / ") { Loc.tr("{0} {1}", Loc.tr(it.name), formatMinSec(it.durationSeconds)) })
        }
    }
}

// ---------------------------------------------------------------------------
// Execution plan
// ---------------------------------------------------------------------------

/** One phase of a flattened execution plan. */
data class PlanPhase(
    val name: String,
    val zone: ZoneSlot,
    val durationSeconds: Int,
    val roundIndex: Int? = null,
    val totalRounds: Int? = null,
    val blockId: Long? = null,
    /** AI remaining-plan overrides scoped to this unstarted phase only. */
    val aiTargetOverrideSec: Int? = null,
    val aiRecoveryCapOverrideSec: Int? = null,
    val aiHrLowPct: Int? = null,
    val aiHrHighPct: Int? = null,
)

/** Flatten template items into the linear list of phases executed during a workout. */
fun flattenTemplate(items: List<TemplateItem>): List<PlanPhase> {
    val out = mutableListOf<PlanPhase>()
    var blockSeq = 0L
    items.forEach { item ->
        when (item) {
            is TemplateItem.PhaseItem -> out += PlanPhase(
                name = item.phase.name,
                zone = item.phase.zone,
                durationSeconds = item.phase.durationSeconds.coerceAtLeast(0),
            )
            is TemplateItem.BlockItem -> {
                blockSeq += 1
                val bid = blockSeq
                val reps = item.repeatCount.coerceAtLeast(0)
                repeat(reps) { r ->
                    item.phases.forEach { p ->
                        out += PlanPhase(
                            name = p.name,
                            zone = p.zone,
                            durationSeconds = p.durationSeconds.coerceAtLeast(0),
                            roundIndex = r + 1,
                            totalRounds = reps,
                            blockId = bid,
                        )
                    }
                }
            }
        }
    }
    return out
}

/** A stretch of the workout timeline with its planned bpm range and colour. */
data class PlanSegment(
    val startSec: Int,
    val endSec: Int,
    val lowBpm: Int,
    val highBpm: Int,
    val color: Color,
)

/** One live heart-rate sample. */
data class HrPoint(
    val elapsedSec: Int,
    val bpm: Int,
)

// ---------------------------------------------------------------------------
// Heart-rate bands (gauge, stats)
// ---------------------------------------------------------------------------

/**
 * A band shown on the gauge and in the "各区间停留时间" stats.
 * [slot] is set for the three main zones, null for the gap / top bands.
 */
data class ZoneBand(
    val lowPct: Int,
    val highPct: Int,
    val bpmMin: Int,
    val bpmMax: Int,
    val color: Color,
    val slot: ZoneSlot?,
) {
    val label: String get() = "$lowPct–$highPct%"
}

/**
 * Bands derived from the three ordered zones, covering EASY.low → 100%:
 * green (EASY), optional grey gap, blue (RECOVERY), optional grey gap, red (HARD), dark-red top.
 */
fun buildBands(zones: List<ZoneRange>, maxHr: Int): List<ZoneBand> {
    val z = normalizeZones(zones)
    val easy = zoneRangeOf(z, ZoneSlot.EASY)
    val rec = zoneRangeOf(z, ZoneSlot.RECOVERY)
    val hard = zoneRangeOf(z, ZoneSlot.HARD)
    fun band(low: Int, high: Int, color: Color, slot: ZoneSlot?) = ZoneBand(
        lowPct = low,
        highPct = high,
        bpmMin = HrMath.bpm(maxHr, low),
        bpmMax = HrMath.bpm(maxHr, high),
        color = color,
        slot = slot,
    )
    return buildList {
        add(band(easy.lowPct, easy.highPct, ZoneGreen, ZoneSlot.EASY))
        if (rec.lowPct > easy.highPct) add(band(easy.highPct, rec.lowPct, ZoneGray, null))
        add(band(rec.lowPct, rec.highPct, ZoneBlue, ZoneSlot.RECOVERY))
        if (hard.lowPct > rec.highPct) add(band(rec.highPct, hard.lowPct, ZoneGray, null))
        add(band(hard.lowPct, hard.highPct, ZoneRed, ZoneSlot.HARD))
        if (hard.highPct < 100) add(band(hard.highPct, 100, ZoneRedDeep, null))
    }
}

/**
 * Gauge bands for an aerobic phase: green easy → teal aerobic target → red "above ceiling".
 * (The HIIT bands overlap the aerobic range, so an aerobic workout uses this simpler view.)
 */
fun buildAerobicBands(zones: List<ZoneRange>, maxHr: Int): List<ZoneBand> {
    val z = normalizeZones(zones)
    val easy = zoneRangeOf(z, ZoneSlot.EASY)
    val aero = zoneRangeOf(z, ZoneSlot.AEROBIC)
    fun band(low: Int, high: Int, color: Color, slot: ZoneSlot?) = ZoneBand(
        lowPct = low,
        highPct = high,
        bpmMin = HrMath.bpm(maxHr, low),
        bpmMax = HrMath.bpm(maxHr, high),
        color = color,
        slot = slot,
    )
    return buildList {
        add(band(easy.lowPct, easy.highPct, ZoneGreen, ZoneSlot.EASY))
        if (aero.lowPct > easy.highPct) add(band(easy.highPct, aero.lowPct, ZoneGray, null))
        else if (aero.lowPct < easy.highPct) add(band(aero.lowPct, easy.highPct, ZoneGreen, ZoneSlot.EASY))
        add(band(maxOf(aero.lowPct, easy.highPct), aero.highPct, ZoneTeal, ZoneSlot.AEROBIC))
        if (aero.highPct < 100) add(band(aero.highPct, 100, ZoneRed, null))
    }
}

/**
 * Seconds spent in each band, derived from ~1 Hz samples.
 * Anything below the first band is folded into it; anything above max HR into the last band.
 */
fun zoneStaySeconds(samples: List<HrPoint>, bands: List<ZoneBand>): List<Int> {
    val result = IntArray(bands.size)
    if (samples.isEmpty() || bands.isEmpty()) return result.toList()
    val upperBounds = bands.map { it.bpmMax }
    samples.forEachIndexed { i, p ->
        val dt = if (i + 1 < samples.size) {
            (samples[i + 1].elapsedSec - p.elapsedSec).coerceIn(0, 3)
        } else {
            1
        }
        if (dt <= 0) return@forEachIndexed
        var idx = upperBounds.indexOfFirst { p.bpm <= it }
        if (idx < 0) idx = upperBounds.lastIndex
        result[idx] += dt
    }
    return result.toList()
}
