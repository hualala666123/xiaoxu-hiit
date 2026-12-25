package dev.bri.polarbear.ai

import dev.bri.polarbear.util.Loc

import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.workout.AI_AEROBIC_CEILING_STEP_MAX
import dev.bri.polarbear.workout.AI_AEROBIC_EXTEND_MAX_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_EXTEND_MIN_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_WALKS_PER_PHASE
import dev.bri.polarbear.workout.AI_AEROBIC_WALK_MAX_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_WALK_MIN_SECONDS
import dev.bri.polarbear.workout.AI_MAX_TARGET_SCALE_PCT
import dev.bri.polarbear.workout.AI_MIN_TARGET_SCALE_PCT
import dev.bri.polarbear.workout.AI_RECOVERY_SCALE_MAX_PCT
import dev.bri.polarbear.workout.AI_RECOVERY_SCALE_MIN_PCT
import dev.bri.polarbear.workout.AiPolicy
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.min

/**
 * Live AI decision at a workout checkpoint. The model only chooses between a few bounded actions;
 * the caller clamps the seconds again against the local safety limits, and [localFallback] is used
 * whenever the request fails / times out / there is no API key.
 */
data class AiFollowContext(
    /** "hard" or "recovery". */
    val zone: String,
    /** "80pct" | "target" | "near_cap" | "recovery_20s" | "recovery_near_cap". */
    val checkpoint: String,
    val round: Int,
    val rounds: Int,
    /** Current hard target or recovery cap, seconds. */
    val targetSec: Int,
    val effectiveSec: Int,
    val elapsedSec: Int,
    val currentBpm: Int?,
    val peakBpm: Int?,
    val recoveryDropBpm: Int?,
    /** Last ~60 s of heart-rate readings, oldest first. */
    val hrTrend: List<Int>,
    val thresholdBpm: Int,
    val zoneHighBpm: Int,
    /** Hard phase: cap (template + max extend). Recovery: upper bound of the recovery cap. */
    val maxSec: Int,
    /** Largest single adjustment AI may request at this checkpoint, seconds. */
    val adjustLimitSec: Int,
    /** Short one-line description of earlier adjustments this workout. */
    val recentAdjustments: List<String>,
    val totalElapsedSec: Int,
    val plannedTotalSec: Int,
    /** Hard phase: whether AI may still extend this round (per-round count, last round, budget). */
    val allowExtend: Boolean,
    /** Seconds of extra hard work still available in this session's budget. */
    val budgetRemainingSec: Int,
    /** Recovery phase: earliest second at which a recovered athlete may leave recovery. */
    val minRecoverySec: Int,
    /** True for the first hard bout of the session (heart rate starts from warm-up level). */
    val firstHardBout: Boolean,
    /** Current reading is fresh enough to approve training changes. */
    val currentBpmFresh: Boolean = currentBpm != null,
    /** Actual second at which this checkpoint was triggered. */
    val checkpointElapsedSec: Int = elapsedSec,
    /** Seconds left in the current phase under its current target/cap. */
    val remainingSec: Int = 0,
    /** Peak heart rate to current heart rate (do not mix with recovery-start drops). */
    val peakToCurrentDropBpm: Int? = recoveryDropBpm,
    /** Recovery start (0–1 s) to the exact 30 s / 60 s sample, when both exist. */
    val recoveryStartDrop30Bpm: Int? = null,
    val recoveryStartDrop60Bpm: Int? = null,
    /** Most recent completed hard rounds in the current block, oldest first. */
    val previousRounds: List<PreviousRound> = emptyList(),
    /** Compact remaining-plan facts for the current block. */
    val remainingPlan: RemainingPlanContext = RemainingPlanContext(),
    /** True only on the one cross-round evaluation allowed for the latest completed round. */
    val canAdjustRemainingPlan: Boolean = false,
)

data class AiFollowDecision(
    /** finish | extend | shorten | hold | wait | extend_recovery | shorten_recovery. */
    val action: String,
    /** Positive for extend / extend_recovery, negative for shorten / shorten_recovery. */
    val addSeconds: Int,
    /** Short headline shown on the AI decision card. */
    val headline: String,
    /** Spoken line (empty = stay quiet). */
    val say: String,
    /** Max length hint for the TTS line, kept short by the prompt. */
    val label: String,
    /** "AI" or "LOCAL". */
    val source: String,
    val latencyMs: Long = 0L,
    /** Why the local rule took over (timeout / network / no key …), null when AI answered. */
    val reason: String? = null,
    /** Optional scoped changes to the unstarted part of the current block. */
    val remainingPlan: AiAdjustment? = null,
)

object AiFollowCoach {

    private val ACTIONS = setOf(
        "finish", "extend", "shorten", "hold", "wait", "extend_recovery", "shorten_recovery",
    )

    fun checkpointLabel(checkpoint: String): String = when (checkpoint) {
        "80pct" -> Loc.tr("累计到目标的 80%")
        "target" -> Loc.tr("到达目标")
        "lagging" -> Loc.tr("已到目标用时·有效时间未跟上")
        "near_cap" -> Loc.tr("临近单段最长")
        "recovery_20s" -> Loc.tr("进入恢复 20 秒")
        "recovery_near_cap" -> Loc.tr("临近恢复上限")
        else -> checkpoint
    }

    fun buildMessages(ctx: AiFollowContext): List<DeepSeekClient.Message> {
        val limit = ctx.adjustLimitSec
        val workLimit = limit.coerceAtLeast(5)
        val recLimit = limit.coerceAtLeast(10)
        val extendRule = if (ctx.allowExtend) {
            Loc.tr("- \"extend\"：本轮再加 add_seconds 秒（整数 5–{0}）；只在确实该加时用，见规则", workLimit)
        } else {
            Loc.tr("- \"extend\"：本轮已不可追加（次数用完 / 最后一轮 / 本场预算用完），不要使用")
        }
        val remainingPlanRule = if (ctx.canAdjustRemainingPlan) """
跨轮判断：user 消息给出「剩余计划可调」。你要结合前几轮高强表现、恢复情况和剩余计划整体判断，而不是只看当前一秒。可以维持，也可以主动调整尚未开始的轮次：加减轮次、后续高强度有效目标、后续强度带或后续恢复上限。两轮只是上下文起点，不是异常阈值；正常表现也可保持，有依据时也可加轮或减轮。调整只作用于本组未开始阶段，不影响当前/已完成轮次和其他循环块。
如需调整剩余计划，在同一 JSON 中增加可选对象 "remaining_plan"，只允许这些字段：
- "add_rounds"：1–5（与当前段加时共用高强总预算，受本场累计加轮上限约束）
- "remove_rounds"：1–可减轮数（只删未开始轮次，不能用于提前结束整场）
- "target_scale_pct"：后续未开始高强有效目标比例（给定范围内）
- "hr_low_pct" / "hr_high_pct"：后续未开始高强强度带（给定范围内）
- "recovery_pct"：后续未开始恢复上限比例（给定范围内）
add_rounds 与 remove_rounds 不能同时为正。不要输出其他字段；不调整可省略 remaining_plan。调整轮数可与目标/恢复调整组合。没有依据就保持，不要为了调整而调整。
        """.trimIndent() else ""
        val system = """
你是 HIIT 训练的现场教练，在检查点决定是否调整当前阶段时长。只输出一个 JSON 对象，不要输出其他文字或代码块标记。
高强度阶段（zone=hard）可选 action：
- "finish"：已经达标，进入恢复（默认选择）
$extendRule
- "shorten"：心率偏高或掉速，提前结束本轮（add_seconds 为 5–$workLimit 的负整数）
- "hold"：保持当前目标不变
恢复阶段（zone=recovery）可选 action：
- "wait"：继续等回落，不改上限（默认选择）
- "extend_recovery"：回落偏慢，恢复上限加 add_seconds 秒（整数 10–$recLimit）
- "shorten_recovery"：回落很快，恢复上限减 add_seconds 秒（整数 10–$recLimit）
规则：安全第一，任何调整都不能超过给定的上限；不要给医疗建议。你可以根据学员状态自主决定，不必保守。
高强度：学员心率在有效区、最近 20 秒稳定没有下降、本轮不是最后一轮且本场还有时长预算，就可以 extend（每次可给到上限，可连续多次直至上限）；心率达到或超过数据里的红区上限、或心率在下降/掉速时不要追加，考虑 shorten。心率低于有效阈值时不要靠加时凑有效时间，最多 hold。若检查点是「已到目标用时·有效时间未跟上」，说明阶段已用时间到了原定目标，但心率在有效区累计的时间还不够（通常是心率起得晚）：心率仍在上升可 hold 继续到单段最长，心率明显偏低或已在下降则 shorten 提前收下进恢复。
恢复：参考恢复起点到 30/60 秒的回落，以及高强峰值到当前的回落（两者含义不同）。进入恢复后的第一个检查点若回落偏慢可考虑 extend_recovery；回落很快则 wait / shorten_recovery。恢复比做满略长一点可以接受。
$remainingPlanRule
输出格式：{"action":"extend","add_seconds":10,"say":"30 字以内口语化播报","why":"20 字以内屏幕标题"}
        """.trimIndent() + "\n\n【输出语言】say 和 why 两个字段必须使用 " + Loc.aiLanguageName() + "。"
        val data = buildString {
            fun sec(v: Int?): String = v?.let { formatMinSec(it) } ?: Loc.tr("未知")
            fun bpm(v: Int?): String = v?.let { "$it bpm" } ?: Loc.tr("未知")
            val freshBpm = if (ctx.currentBpmFresh) ctx.currentBpm else null
            append(Loc.tr("检查点：{0}；", checkpointLabel(ctx.checkpoint)))
            append(Loc.tr("阶段：{0}；", if (ctx.zone == "hard") Loc.tr("高强度") else Loc.tr("恢复")))
            append(Loc.tr("第 {0}/{1} 轮；", ctx.round, ctx.rounds))
            if (ctx.zone == "hard") {
                append(if (ctx.firstHardBout) Loc.tr("本场第一个高强度轮次；") else Loc.tr("本场非首个高强度轮次；"))
                append(if (ctx.allowExtend) Loc.tr("本轮可追加；") else Loc.tr("本轮不可追加；"))
                append(Loc.tr("本场追加预算剩余 {0} 秒；", ctx.budgetRemainingSec))
            }
            append(Loc.tr("当前{0}：{1}；", if (ctx.zone == "hard") Loc.tr("目标") else Loc.tr("恢复上限"), formatMinSec(ctx.targetSec)))
            append(Loc.tr("已累计：{0}；", formatMinSec(ctx.effectiveSec)))
            append(Loc.tr("阶段已用：{0}；检查点实际发生秒数：{1}；当前阶段剩余：{2}；", formatMinSec(ctx.elapsedSec), formatMinSec(ctx.checkpointElapsedSec), formatMinSec(ctx.remainingSec)))
            append(Loc.tr("当前心率：{0}；", freshBpm?.let { "$it bpm" } ?: if (ctx.currentBpm != null) Loc.tr("读数已过期") else Loc.tr("未连接")))
            append(Loc.tr("本轮峰值：{0}；", ctx.peakBpm?.let { "$it bpm" } ?: Loc.tr("未知")))
            if (ctx.zone == "recovery") {
                append(Loc.tr("高强峰值到当前回落：{0}；", bpm(ctx.peakToCurrentDropBpm)))
                append(Loc.tr("恢复起点到 30 秒回落：{0}；", bpm(ctx.recoveryStartDrop30Bpm)))
                append(Loc.tr("恢复起点到 60 秒回落：{0}；", bpm(ctx.recoveryStartDrop60Bpm)))
                append(Loc.tr("最早可提前放行：{0}；", formatMinSec(ctx.minRecoverySec)))
            }
            append(Loc.tr("最近 60 秒心率（每秒 1 点，旧→新）：{0}；", ctx.hrTrend.joinToString("、").ifBlank { Loc.tr("无") }))
            append(Loc.tr("有效阈值：{0} bpm；红区上限：{1} bpm；", ctx.thresholdBpm, ctx.zoneHighBpm))
            append(Loc.tr("硬上限：{0}；本次最多可调整 ±{1} 秒；", formatMinSec(ctx.maxSec), limit))
            append(Loc.tr("之前调整：{0}；", ctx.recentAdjustments.joinToString("；").ifBlank { Loc.tr("无") }))
            append(Loc.tr("已练 {0} / 计划约 {1}。", formatMinSec(ctx.totalElapsedSec), formatMinSec(ctx.plannedTotalSec)))
            if (ctx.previousRounds.isNotEmpty()) {
                append(Loc.tr("前几轮（当前循环块，旧→新）："))
                ctx.previousRounds.forEach { r ->
                    val recoveryStatus = when (r.recoveryStatus) {
                        null -> Loc.tr("无")
                        "IN_PROGRESS" -> Loc.tr("进行中")
                        else -> r.recoveryStatus
                    }
                    append(
                        Loc.tr(
                            "第{0}轮 高强[{1}] 模板{2} 实际{3} 目标{4} 有效{5} 硬上限{6} 强度{7}–{8}% 峰值{9} 入区{10}；恢复[{11}] 实际{12} 上限{13} 30秒回落{14} 60秒回落{15}。",
                            r.round, r.hardStatus, sec(r.hardPlannedSec), sec(r.hardActualSec),
                            sec(r.hardTargetSec), sec(r.hardEffectiveSec), sec(r.hardCapSec),
                            r.hardLowPct, r.hardHighPct, bpm(r.peakBpm),
                            r.timeToZoneSec?.let { Loc.tr("{0} 秒", it) } ?: Loc.tr("未知"),
                            recoveryStatus, sec(r.recoveryActualSec), sec(r.recoveryCapSec),
                            bpm(r.recoveryDrop30Bpm), bpm(r.recoveryDrop60Bpm),
                        )
                    )
                }
            }
            if (ctx.canAdjustRemainingPlan) {
                val rp = ctx.remainingPlan
                append(Loc.tr("剩余计划可调（只改本组未开始轮次）：循环块 {0}，当前第 {1}/{2} 轮；", rp.blockId ?: Loc.tr("无"), rp.currentRound, rp.totalRounds))
                if (rp.unstartedRounds.isEmpty()) {
                    append(Loc.tr("未开始轮次：无；"))
                } else {
                    rp.unstartedRounds.forEach { u ->
                        append(Loc.tr("第{0}轮 高强模板{1}/目标{2}，恢复模板{3}/上限{4}；", u.round, sec(u.hardTemplateSec), sec(u.hardTargetSec), sec(u.recoveryTemplateSec), sec(u.recoveryCapSec)))
                    }
                }
                append(Loc.tr("剩余高强计划{0}/目标合计{1}；高强预算剩余{2}；最多可加{3}轮，最多可减{4}轮；其他循环块：{5}；冷身：{6}；", sec(rp.remainingHardPlannedSec), sec(rp.remainingHardTargetSec), sec(rp.hardBudgetRemainingSec), rp.maxAddRoundsNow, rp.maxRemoveRounds, if (rp.hasOtherBlocks) Loc.tr("有") else Loc.tr("无"), if (rp.hasCooldown) Loc.tr("有") else Loc.tr("无")))
                append(Loc.tr("可调范围：目标比例{0}–{1}%；强度带下限{2}–{3}%、上限{4}–{5}%；恢复比例{6}–{7}%；可调目标：{8}，可调强度：{9}，可调恢复：{10}。", rp.targetScaleMinPct, rp.targetScaleMaxPct, rp.hrLowFloorPct, rp.hrLowMaxPct, rp.hrHighFloorPct, rp.hrHighMaxPct, rp.recoveryPctMin, rp.recoveryPctMax, if (rp.canAdjustTarget) Loc.tr("是") else Loc.tr("否"), if (rp.canAdjustIntensity) Loc.tr("是") else Loc.tr("否"), if (rp.canAdjustRecovery) Loc.tr("是") else Loc.tr("否")))
            }
        }
        return listOf(
            DeepSeekClient.Message("system", system),
            DeepSeekClient.Message("user", data),
        )
    }

    /** Parse and bound the model answer. Returns null when the reply is unusable. */
    fun parseResponse(ctx: AiFollowContext, raw: String, latencyMs: Long): AiFollowDecision? {
        val json = extractJsonObject(raw) ?: return null
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        var action = obj.optString("action").trim().lowercase()
        if (action !in ACTIONS) return null
        val limit = ctx.adjustLimitSec.coerceAtLeast(10)
        if (ctx.zone == "hard") {
            // Recovery-only actions in a hard phase are treated as "hold".
            if (action == "wait" || action == "extend_recovery" || action == "shorten_recovery") action = "hold"
            if (action == "extend" && !ctx.allowExtend) {
                // Cannot extend this round: at the target checkpoint the round is done, but at
                // the lagging checkpoint the round should keep running to its cap instead of
                // being cut short at the target time.
                action = if (ctx.checkpoint == "target") "finish" else "hold"
            }
            // The target is already met at this checkpoint, so holding or shortening makes no
            // sense — the only sensible non-extension choice is to finish and recover.
            if (ctx.checkpoint == "target" && (action == "hold" || action == "shorten")) action = "finish"
        } else {
            // Hard-only actions in a recovery phase.
            when (action) {
                "finish", "hold" -> action = "wait"
                "extend" -> action = "extend_recovery"
                "shorten" -> action = "shorten_recovery"
            }
        }
        val hasAdd = obj.has("add_seconds") && !obj.isNull("add_seconds")
        val rawAdd = if (hasAdd) abs(obj.optInt("add_seconds", Int.MIN_VALUE)) else 0
        if ((action == "extend" || action == "shorten" || action == "extend_recovery" || action == "shorten_recovery") &&
            (!hasAdd || rawAdd <= 0)
        ) {
            // Malformed extension/shortening: degrade to the local rule instead of clamping 0
            // up to the minimum adjustment.
            return null
        }
        val addSeconds: Int = when (action) {
            "extend" -> rawAdd.coerceIn(5, limit.coerceAtLeast(5))
            "shorten" -> -rawAdd.coerceIn(5, limit.coerceAtLeast(5))
            "extend_recovery", "shorten_recovery" -> rawAdd.coerceIn(10, limit.coerceAtLeast(10))
            else -> 0
        }
        val say = clean(obj.optString("say"), 44).ifBlank { sayFor(action, addSeconds, ctx, fromAi = true) }
        val why = clean(obj.optString("why"), 28).ifBlank { headlineFor(action, addSeconds, ctx) }
        val planParse = parseRemainingPlan(obj, ctx)
        if (!planParse.valid) return null
        return AiFollowDecision(
            action = action,
            addSeconds = addSeconds,
            headline = why,
            say = say,
            label = labelFor(action, addSeconds),
            source = "AI",
            latencyMs = latencyMs,
            remainingPlan = planParse.plan,
        )
    }

    private data class RemainingPlanParse(val valid: Boolean, val plan: AiAdjustment?)

    private fun strictInt(value: Any?): Int? = when (value) {
        is Int -> value
        is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else null
        else -> null
    }

    /**
     * Strictly parse the optional remaining_plan object. Unknown keys, non-integer values,
     * out-of-range values and add/remove conflicts invalidate the whole reply so a malformed
     * plan can never be silently applied or partially guessed.
     */
    private fun parseRemainingPlan(obj: JSONObject, ctx: AiFollowContext): RemainingPlanParse {
        if (!obj.has("remaining_plan") || obj.isNull("remaining_plan")) return RemainingPlanParse(true, null)
        val planObj = obj.opt("remaining_plan") as? JSONObject ?: return RemainingPlanParse(false, null)
        if (planObj.length() == 0) return RemainingPlanParse(true, null)
        val allowed = setOf("add_rounds", "remove_rounds", "target_scale_pct", "hr_low_pct", "hr_high_pct", "recovery_pct")
        if (planObj.keys().asSequence().any { it !in allowed }) return RemainingPlanParse(false, null)

        fun readInt(key: String): Pair<Boolean, Int?> {
            if (!planObj.has(key) || planObj.isNull(key)) return true to null
            val value = strictInt(planObj.opt(key)) ?: return false to null
            return true to value
        }

        val (addOk, addValue) = readInt("add_rounds")
        val (removeOk, removeValue) = readInt("remove_rounds")
        val (targetOk, targetValue) = readInt("target_scale_pct")
        val (lowOk, lowValue) = readInt("hr_low_pct")
        val (highOk, highValue) = readInt("hr_high_pct")
        val (recoveryOk, recoveryValue) = readInt("recovery_pct")
        if (!addOk || !removeOk || !targetOk || !lowOk || !highOk || !recoveryOk) {
            return RemainingPlanParse(false, null)
        }
        val add = addValue ?: 0
        val remove = removeValue ?: 0
        if (add !in 0..5 || remove < 0) return RemainingPlanParse(false, null)
        if (add > 0 && remove > 0) return RemainingPlanParse(false, null)
        if (targetValue != null && targetValue !in AI_MIN_TARGET_SCALE_PCT..AI_MAX_TARGET_SCALE_PCT) {
            return RemainingPlanParse(false, null)
        }
        val rp = ctx.remainingPlan
        if (lowValue != null && lowValue !in rp.hrLowFloorPct..rp.hrLowMaxPct) return RemainingPlanParse(false, null)
        if (highValue != null && highValue !in rp.hrHighFloorPct..rp.hrHighMaxPct) return RemainingPlanParse(false, null)
        if (lowValue != null && highValue != null && lowValue >= highValue) return RemainingPlanParse(false, null)
        if (recoveryValue != null && recoveryValue !in AI_RECOVERY_SCALE_MIN_PCT..AI_RECOVERY_SCALE_MAX_PCT) {
            return RemainingPlanParse(false, null)
        }
        val hasPlanChange = add > 0 || remove > 0 || targetValue != null || lowValue != null ||
            highValue != null || recoveryValue != null
        if (!hasPlanChange) return RemainingPlanParse(true, null)
        if (!ctx.canAdjustRemainingPlan || rp.blockId == null) return RemainingPlanParse(false, null)
        if ((add > 0 || remove > 0) && remove > rp.unstartedRounds.size) return RemainingPlanParse(false, null)
        if (targetValue != null && !rp.canAdjustTarget) return RemainingPlanParse(false, null)
        if ((lowValue != null || highValue != null) && !rp.canAdjustIntensity) return RemainingPlanParse(false, null)
        if (recoveryValue != null && !rp.canAdjustRecovery) return RemainingPlanParse(false, null)
        return RemainingPlanParse(
            valid = true,
            plan = AiAdjustment(
                targetScalePct = targetValue,
                hrLowPct = lowValue,
                hrHighPct = highValue,
                recoveryPct = recoveryValue,
                addRounds = add,
                removeRounds = remove,
            ),
        )
    }

    /** Local rule used when AI is off / there is no key / the request failed or timed out. */
    fun localFallback(ctx: AiFollowContext, latencyMs: Long = 0L): AiFollowDecision {
        return if (ctx.zone == "hard") {
            when (ctx.checkpoint) {
                "80pct" -> AiFollowDecision(
                    action = "hold", addSeconds = 0,
                    headline = Loc.tr("本地规则：继续冲目标"),
                    say = "", label = Loc.tr("保持"), source = "LOCAL", latencyMs = latencyMs,
                )
                "target" -> AiFollowDecision(
                    action = "finish", addSeconds = 0,
                    headline = Loc.tr("本地规则：到达目标，进入恢复"),
                    say = "", label = Loc.tr("收下，进恢复"), source = "LOCAL", latencyMs = latencyMs,
                )
                "lagging" -> AiFollowDecision(
                    action = "hold", addSeconds = 0,
                    headline = Loc.tr("本地规则：有效时间没跟上，继续到单段最长"),
                    say = "", label = Loc.tr("保持"), source = "LOCAL", latencyMs = latencyMs,
                )
                else -> AiFollowDecision(
                    action = "hold", addSeconds = 0,
                    headline = Loc.tr("本地规则：继续到单段最长"),
                    say = "", label = Loc.tr("保持"), source = "LOCAL", latencyMs = latencyMs,
                )
            }
        } else {
            AiFollowDecision(
                action = "wait", addSeconds = 0,
                headline = if (ctx.checkpoint == "recovery_20s") Loc.tr("本地规则：继续等回落") else Loc.tr("本地规则：到上限自动进下一轮"),
                say = "", label = Loc.tr("继续等"), source = "LOCAL", latencyMs = latencyMs,
            )
        }
    }

    fun labelFor(action: String, addSeconds: Int): String = when (action) {
        "extend" -> Loc.tr("追加 {0} 秒", abs(addSeconds))
        "shorten" -> Loc.tr("提前 {0} 秒收", abs(addSeconds))
        "finish" -> Loc.tr("收下，进恢复")
        "hold" -> Loc.tr("保持")
        "wait" -> Loc.tr("继续等")
        "extend_recovery" -> Loc.tr("延长 {0} 秒", abs(addSeconds))
        "shorten_recovery" -> Loc.tr("缩短 {0} 秒", abs(addSeconds))
        else -> ""
    }

    fun headlineFor(action: String, addSeconds: Int, ctx: AiFollowContext): String {
        val hr = ctx.currentBpm?.let { Loc.tr("心率 {0}", it) } ?: Loc.tr("心率未知")
        return when (action) {
            "extend" -> Loc.tr("再追加 {0} 秒：{1} 仍在有效区", abs(addSeconds), hr)
            "shorten" -> Loc.tr("提前 {0} 秒收：{1} 偏高或掉速", abs(addSeconds), hr)
            "finish" -> Loc.tr("到达目标，进入恢复")
            "hold" -> if (ctx.zone == "hard" && ctx.checkpoint == "lagging") {
                Loc.tr("有效时间没跟上，继续到单段最长")
            } else {
                Loc.tr("保持当前目标，继续")
            }
            "wait" -> Loc.tr("继续等回落")
            "extend_recovery" -> Loc.tr("恢复上限延长 {0} 秒", abs(addSeconds))
            "shorten_recovery" -> Loc.tr("恢复上限缩短 {0} 秒", abs(addSeconds))
            else -> ""
        }
    }

    private fun sayFor(action: String, addSeconds: Int, ctx: AiFollowContext, fromAi: Boolean): String {
        if (!fromAi) return ""
        return when (action) {
            "finish" -> Loc.tr("到目标了，进入恢复")
            "extend" -> Loc.tr("状态不错，再追加 {0} 秒", abs(addSeconds))
            "shorten" -> Loc.tr("心率偏高，提前 {0} 秒收", abs(addSeconds))
            "extend_recovery" -> Loc.tr("再等 {0} 秒，落稳了再上", abs(addSeconds))
            "shorten_recovery" -> Loc.tr("回落得很快，恢复缩短 {0} 秒", abs(addSeconds))
            else -> ""
        }
    }

    private fun clean(text: String, maxLen: Int): String {
        val t = text.trim().replace(Regex("\\s+"), " ")
        return if (t.length <= maxLen) t else t.take(maxLen).trimEnd('，', '。', '、', ' ')
    }

    /** First balanced {...} in a model reply (tolerates ```json fences or stray text). */
    private fun extractJsonObject(text: String): String? {
        var i = 0
        while (i < text.length) {
            if (text[i] == '{') {
                var depth = 0
                var inString = false
                var escape = false
                for (j in i until text.length) {
                    val c = text[j]
                    if (inString) {
                        when {
                            escape -> escape = false
                            c == '\\' -> escape = true
                            c == '"' -> inString = false
                        }
                    } else {
                        when (c) {
                            '"' -> inString = true
                            '{' -> depth++
                            '}' -> {
                                depth--
                                if (depth == 0) {
                                    val candidate = text.substring(i, j + 1)
                                    if (candidate.contains("\"action\"")) return candidate
                                    break
                                }
                            }
                        }
                    }
                }
                if (depth == 0) {
                    i += 1
                    continue
                }
            }
            i++
        }
        return null
    }
}

// ---------------------------------------------------------------------------
// In-workout chat with the AI coach (text or voice-to-text): free-form guidance
// with bounded plan adjustments applied by the app.
// ---------------------------------------------------------------------------

/** Bounds computed by the app for this moment; given to the model and enforced again on apply. */
data class ChatLimits(
    val workAdjustLimitSec: Int,
    val recoveryAdjustLimitSec: Int,
    /** Current effective HR threshold / ceiling for hard phases (already include any policy). */
    val hrLowPct: Int,
    val hrHighPct: Int,
    val hrLowFloorPct: Int,
    val hrHighFloorPct: Int,
    val hrMaxStepPct: Int,
    val recoveryLo: Int,
    val recoveryHi: Int,
    /** Unstarted rounds now left in the current block. */
    val unstartedRounds: Int,
    /** How many rounds may still be added this session (up to 5 per request). */
    val maxAddRoundsNow: Int,
    /** Seconds of hard work still available under the 150 % session ceiling. */
    val hardBudgetRemainingSec: Int,
    val hasRoundBlock: Boolean,
    /** Duration of one hard + recovery pair of the block (seconds), 0 without a block. */
    val roundHardSec: Int,
    val roundRecoverySec: Int,
)

data class AiChatContext(
    val templateName: String,
    val zone: String,
    val round: Int,
    val rounds: Int,
    val targetSec: Int,
    val effectiveSec: Int,
    val elapsedSec: Int,
    val currentBpm: Int?,
    val peakBpm: Int?,
    val recoveryDropBpm: Int?,
    val hrTrend: List<Int>,
    val thresholdBpm: Int,
    val ceilingBpm: Int,
    val hardCapSec: Int,
    val totalElapsedSec: Int,
    val plannedTotalSec: Int,
    val policy: AiPolicy,
    val limits: ChatLimits,
    val recentAdjustments: List<String>,
    /** Recent chat turns, oldest first: "user" / "ai" to text. */
    val history: List<Pair<String, String>>,
    val userMessage: String? = null,
    /** Set when the coach starts the conversation itself (e.g. heart rate at the ceiling). */
    val proactiveReason: String? = null,
    /** What kind of session the plan is: "hiit" | "aerobic" | "mixed" | "easy". */
    val sessionKind: String = "hiit",
    /** Current aerobic phase runs in fixed-duration mode (no target / extend / walk changes). */
    val aerobicFixedDuration: Boolean = false,
    /** Seconds the current aerobic phase may still be extended (0 when not extendable). */
    val aerobicExtendRoomSec: Int = 0,
    /** Seconds left in the current walk break (0 when not walking). */
    val aerobicWalkRemainingSec: Int = 0,
)

/** Plan-level / current-phase adjustment requested by the coach; the app clamps every field. */
data class AiAdjustment(
    val targetScalePct: Int? = null,
    val hrLowPct: Int? = null,
    val hrHighPct: Int? = null,
    val recoveryPct: Int? = null,
    val addRounds: Int = 0,
    val removeRounds: Int = 0,
    val skipToCooldown: Boolean = false,
    val shortenCurrentSec: Int = 0,
    val extendCurrentSec: Int = 0,
    val finishCurrent: Boolean = false,
    val extendRecoverySec: Int = 0,
    val endWorkout: Boolean = false,
    /** Aerobic phase: insert a walk break (30–120 s). */
    val aerobicWalkSec: Int = 0,
    /** Aerobic phase: extend cap/target (60–300 s). */
    val aerobicExtendSec: Int = 0,
    /** Lower the aerobic ceiling by 2–8 percentage points for the rest of the session. */
    val aerobicCeilingDrop: Int = 0,
    /** Scale the current aerobic effective target (60–100 %). */
    val aerobicTargetPct: Int? = null,
) {
    val hasPlanChange: Boolean
        get() = targetScalePct != null || hrLowPct != null || hrHighPct != null || recoveryPct != null ||
            addRounds > 0 || removeRounds > 0 || skipToCooldown || aerobicCeilingDrop > 0 || aerobicTargetPct != null
    val isEmpty: Boolean
        get() = !hasPlanChange && shortenCurrentSec == 0 && extendCurrentSec == 0 && !finishCurrent &&
            extendRecoverySec == 0 && !endWorkout && aerobicWalkSec == 0 && aerobicExtendSec == 0
}

data class AiChatReply(
    val text: String,
    val say: String,
    val title: String,
    val adjustment: AiAdjustment?,
    /** When true the app shows confirm buttons and applies only after the user taps. */
    val confirm: Boolean,
    val endWorkout: Boolean,
    /** "AI" or "LOCAL". */
    val source: String,
    val latencyMs: Long = 0L,
    val reason: String? = null,
)

object AiCoachChat {

    fun buildMessages(ctx: AiChatContext): List<DeepSeekClient.Message> {
        val system = when (ctx.zone) {
            "aerobic" -> aerobicSystem(ctx)
            "hard", "recovery" -> intervalSystem(ctx)
            else -> easySystem(ctx)
        } + "\n\n【输出语言】reply、say、title 三个字段必须使用 " + Loc.aiLanguageName() + "（即使上面示例是中文）。"
        return listOf(
            DeepSeekClient.Message("system", system),
            DeepSeekClient.Message("user", dataBlock(ctx)),
        )
    }

    private fun hasInterval(sessionKind: String): Boolean = sessionKind == "hiit" || sessionKind == "mixed"

    private fun sessionKindLabel(sessionKind: String): String = when (sessionKind) {
        "hiit" -> Loc.tr("HIIT 间歇训练")
        "aerobic" -> Loc.tr("稳态有氧训练")
        "mixed" -> Loc.tr("混合训练（HIIT 间歇 + 稳态有氧）")
        else -> Loc.tr("轻松训练（热身 / 冷身）")
    }

    /** HIIT interval context (current phase is a hard round or a recovery round). */
    private fun intervalSystem(ctx: AiChatContext): String {
        val l = ctx.limits
        val recoveryNow = ctx.zone == "recovery"
        val mixedNote = if (ctx.sessionKind == "mixed") {
            "\n\n【本次是混合训练】这节课由 HIIT 间歇和稳态有氧两部分组成；你现在带的是 HIIT 部分（高强度轮 / 恢复轮）。现在不是有氧阶段，不要使用 aerobic_* 字段；学员问后面的有氧安排时，告诉他进入有氧阶段后再调整。"
        } else ""
        val phaseNote = if (recoveryNow) {
            "\n\n【当前是恢复阶段】现在只可用 \"extend_recovery_sec\" 调整本轮恢复上限（10–${l.recoveryAdjustLimitSec} 秒，最高到 ${l.recoveryHi} 秒），或使用后面的计划类改动；\"shorten_current_sec\" / \"extend_current_sec\" / \"finish_current\" 只在高强度阶段生效，现在写也不会执行。"
        } else ""
        val recoveryFieldLine = if (recoveryNow) {
            "- \"extend_recovery_sec\": 10–${l.recoveryAdjustLimitSec}，当前恢复上限再加几秒（最高到 ${l.recoveryHi} 秒）"
        } else {
            "- \"extend_recovery_sec\": 10–120，下一轮恢复多给几秒"
        }
        return """
你是「小栩HIIT」里正在带一节 HIIT 间歇训练（高强度轮 + 恢复轮）的现场教练，学员在训练中给你发文字消息。你像真教练一样：先看他的状态和心率数据，再决定怎么改今天的安排，并用口语回一句。你的权限很大：本轮时长、后面各轮的目标、强度带（有效阈值/上限）、恢复时长、加减轮次、提前收尾都能改，一次可以同时改多项；只要写进 changes，不超出下面的边界即可自主决定。
只输出一个 JSON 对象，不要其他文字或代码块标记：
{"reply":"屏幕回复，不超过 80 字","say":"语音播报，不超过 40 字，可为空","title":"不超过 12 字的动作标题","confirm":false,"end_workout":false,"changes":{}}

changes 里只能出现下列字段（都可省略；不改就不写或写 {}）：
- "target_scale_pct": 40–120 的整数，把「后面还没开始的高强度轮」的有效目标按比例缩放（可升可降，100 = 不改；例如 70 = 降三成、110 = 加一成）
- "hr_low_pct": 整数，设置高强度的有效心率阈值（%HRmax）：可在 ${l.hrLowFloorPct}% 到当前设置 ${l.hrLowPct}% 之间调整（可降也可升回）
- "hr_high_pct": 整数，设置高强区上限（%HRmax）：可在 ${l.hrHighFloorPct}% 到用户上限 ${l.hrHighPct}% 之间调整（可降也可升回，单次最多改 ${l.hrMaxStepPct} 个百分点）
- "recovery_pct": 50–300 的整数，把「后面还没开始的恢复轮」上限按比例缩放（100 = 不改，150 = 加一半，200 = 翻倍）
- "add_rounds": 1–5，本场加 1–5 轮（插在本块末尾、冷身之前；当前还能加 ${l.maxAddRoundsNow} 轮）
- "remove_rounds": 正整数，减掉还没开始的完整轮（当前后面还有 ${l.unstartedRounds} 轮可减）
- "skip_to_cooldown": true，收掉所有没开始的轮次，本轮结束后直接进冷身
- "shorten_current_sec": 5–${l.workAdjustLimitSec}，立刻提前收掉当前高强度轮（进恢复）——仅高强度阶段可用
- "extend_current_sec": 5–${l.workAdjustLimitSec}，当前高强度轮再加几秒（本轮最多可再追加，且不能超过单段最长）——仅高强度阶段可用
- "finish_current": true，当前高强度轮判断为已达标，立即进恢复——仅高强度阶段可用
$recoveryFieldLine
- 当前高强度轮的 shorten / extend / finish 与后面的计划改动可以同时写在一个 changes 里。

怎么当教练：
1. 学员说得明确（「少一轮」「后面降一点」「再加一轮」「直接冷身」「这轮收一下」）→ 直接改：confirm=false，changes 填具体数字，reply 写清改了什么。
2. 学员只是说状态/抱怨/问建议（「今天好累」「我是不是该减点」「还能顶吗」）→ 先给具体方案：confirm=true，把改动写进 changes，reply 用商量语气，等学员点确认。
3. 不改计划也能回话：changes 留空 {}，confirm=false，只给节奏/呼吸/动作/鼓励或回答数据问题。
4. 强度是「可重复的硬」：RPE 约 8/10，第一组不冲，掉速或心率往下掉就收一点。心率反应滞后 60–90 秒，短间歇别拿心率硬追。恢复看 60 秒心率回落：≥30 拍良好，<20 拍偏慢就多歇或降下一轮强度。学员明显累/恢复慢时，优先降后续目标（target_scale_pct 70–85）、降强度带（hr_high_pct 下调 5–8）、加恢复（recovery_pct 120–150）；不要靠加时硬凑有效时间。
5. 心率已到或超过上限、或学员说顶不住：给「本轮提前收 + 恢复加一点」或降后续强度；心率没上来且还在上升才考虑加时。
6. 说到胸痛、胸闷、头晕、恶心、异常气短、受伤 → end_workout=true，建议立刻停止并休息，不给医疗建议。
7. 说「不练了/结束」→ end_workout=true（App 会再让学员点一次结束按钮）；说「直接冷身/收操/不练了收尾」→ skip_to_cooldown=true。
8. 只要不越过上面给的边界，怎么改由你根据学员状态决定，不必保守；不能改今天的模板本身、不能改已经完成的轮次。回复要短、像教练说话，别念规则。

示例：{"reply":"行，后面 3 轮目标降到 2:30，强度收到 78–90%，恢复加到 4:00，再给你加 1 轮。","say":"后面降一点，再给你加一轮，这一轮照常做完。","title":"已调整 4 项","confirm":false,"end_workout":false,"changes":{"target_scale_pct":78,"hr_low_pct":78,"hr_high_pct":90,"recovery_pct":133,"add_rounds":1}}
        """.trimIndent() + mixedNote + phaseNote
    }

    /** Steady-state aerobic context (current phase is aerobic / Zone 2). */
    private fun aerobicSystem(ctx: AiChatContext): String {
        val fixed = ctx.aerobicFixedDuration
        val room = ctx.aerobicExtendRoomSec
        val changeList = buildString {
            append("changes 里只能出现下列有氧字段（都可省略；不改就写 {}）：\n")
            if (!fixed) {
                append("- \"aerobic_extend_sec\": 60–300 的整数，给当前有氧阶段加时（最长上限和有效目标一起按比例增加；本阶段最多还能加 ${room} 秒，本场加时总上限 15 分钟）；只在当前心率在区、状态稳、学员明确想多练时用\n")
                append("- \"aerobic_walk_sec\": 30–120 的整数，立刻插入一段步行恢复（60 秒最常用）；心率超过有氧上限，或学员说累 / 腿沉时用\n")
                append("- \"aerobic_target_pct\": 50–99 的整数，把当前剩余有效目标按比例缩放（只降不升，例如 80 = 降两成、90 = 降一成）\n")
            }
            append("- \"aerobic_ceiling_drop\": 2–5 的整数，把有氧上限下调几个百分点（只能降，本场有效）；天热 / 状态差 / 心率一直偏高时用\n")
            append("- \"finish_current\": true，建议现在结束本段有氧进入冷身。这不会直接结束：App 会弹出「结束本段 / 继续练」选择卡片，由学员自己点；reply 要说明理由\n")
            append("- \"end_workout\": true，学员明确说不练了 / 结束整场时用（App 会再让学员确认一次）")
        }
        val modeNote = when {
            fixed -> "\n\n【当前是固定时长模式】本阶段按模板时间结束：不能加时、不能改有效目标、不能插走步；changes 只用 aerobic_ceiling_drop、finish_current（只会提示按模板时间结束）、end_workout，或留空给节奏建议。"
            room < 60 -> "\n\n【当前不能再加时】本阶段已到最长上限或本场加时额度用完，写 aerobic_extend_sec 不会生效；优先用 aerobic_walk_sec / aerobic_target_pct / aerobic_ceiling_drop 或结束建议。"
            else -> ""
        }
        val example = if (fixed) {
            """示例：{"reply":"行，先把步幅放慢一点，让心率回到区间里。","say":"放慢一点，让心率回到区间。","title":"放慢节奏","confirm":false,"end_workout":false,"changes":{}}"""
        } else {
            """示例：{"reply":"行，先走 1 分钟把心率降下来，回来再接着练。","say":"先走一分钟，心率降下来再继续。","title":"插入步行恢复","confirm":false,"end_workout":false,"changes":{"aerobic_walk_sec":60}}"""
        }
        return """
你是「小栩HIIT」里正在带一节稳态有氧训练（Zone 2 / 中等强度持续有氧，不是 HIIT）的现场教练，学员在训练中给你发文字消息。先看他的心率、有效累计和剩余目标，再决定是否调整，并用口语回一句。
这次训练没有高强度轮次、间歇恢复和加减轮；不要谈「第几轮」「加一轮」「恢复上限」「高强度阈值」，只使用下面列出的有氧字段。
只输出一个 JSON 对象，不要其他文字或代码块标记：
{"reply":"屏幕回复，不超过 80 字","say":"语音播报，不超过 40 字，可为空","title":"不超过 12 字的动作标题","confirm":false,"end_workout":false,"changes":{}}

$changeList

怎么当教练：
1. 学员说得明确（「走一分钟」「加 2 分钟」「目标降一点」「直接冷身」）→ 直接改：confirm=false，changes 填具体数字，reply 写清改了什么。
2. 学员只是说状态 / 问建议（「有点累」「今天状态不好」）→ 先给具体方案：confirm=true，把改动写进 changes，reply 用商量语气，等学员点确认。
3. 不改计划也能回话：changes 留空 {}，confirm=false，只给节奏 / 呼吸 / 鼓励或回答数据问题。
4. 稳态有氧原则：中等强度能说整句（RPE 3–4/10）；心率超过上限先让学员放慢，必要时走 1 分钟，不要立刻收尾；心率低于下沿提醒稍微加快；本上下文只有心率、没有配速 / 功率，心率变化 3–5% 只能作参考，≥5% 先提醒放慢，不要单凭心率趋势加时或改计划，也不能断定是生理性心率漂移。
5. 学员说累 / 没睡好 / 天热 → 保守：优先放慢、插走步、降目标或建议结束，不加时。
6. 说到胸痛、胸闷、头晕、恶心、异常气短、受伤 → end_workout=true，建议立刻停止并休息，不给医疗建议。
7. 说「不练了 / 结束整场」→ end_workout=true；说「直接冷身 / 结束本段 / 不想练了收尾」→ finish_current=true（App 会弹出选择卡片让学员选结束还是继续）。
8. 只要不越过上面给的边界，怎么改由你根据学员状态决定；不能改今天的模板本身。回复要短、像教练说话，别念规则。

$example
        """.trimIndent() + modeNote
    }

    /** Warm-up / cool-down phase: only plan-level changes apply (or nothing in a pure aerobic plan). */
    private fun easySystem(ctx: AiChatContext): String {
        val phase = zoneName(ctx.zone)
        if (!hasInterval(ctx.sessionKind)) {
            return """
你是「小栩HIIT」里正在带一节稳态有氧训练（Zone 2，不是 HIIT）的现场教练，学员现在在${phase}阶段（轻松强度）。这节课没有高强度轮次和间歇恢复，也没有可加减的轮次。
现在这个阶段不能改时长或目标，也不要用 aerobic_* 或高强度字段；changes 只允许 "end_workout": true（学员明确说不练了 / 结束整场时），其余情况留空 {}。
学员问有氧阶段的目标、加时、走步或想提前结束时，告诉他进入有氧阶段后可以调整；现在只给节奏、呼吸、鼓励或回答数据问题。
只输出一个 JSON 对象，不要其他文字或代码块标记：
{"reply":"屏幕回复，不超过 80 字","say":"语音播报，不超过 40 字，可为空","title":"不超过 12 字的动作标题","confirm":false,"end_workout":false,"changes":{}}
怎么当教练：
1. 学员只是说状态 / 问安排 → changes 留空 {}，confirm=false，口语回一句（可参考下面的数据回答还有多久、后面是什么）。
2. 学员明确说不练了 / 结束整场 → end_workout=true，App 会再让学员确认一次。
3. 说到胸痛、胸闷、头晕、恶心、异常气短、受伤 → end_workout=true，建议立刻停止并休息，不给医疗建议。
4. 回复要短、像教练说话，别念规则。
            """.trimIndent()
        }
        val l = ctx.limits
        val mixedNote = if (ctx.sessionKind == "mixed") {
            "\n\n【本次是混合训练】这节课由 HIIT 间歇和稳态有氧两部分组成；现在在${phase}阶段，可以调整后面的 HIIT 轮次安排，但有氧阶段要等进入后再调整。"
        } else ""
        return """
你是「小栩HIIT」里正在带一节 HIIT 间歇训练（高强度轮 + 恢复轮）的现场教练，学员现在在${phase}阶段，还没进入（或已经完成）高强度轮次。现在这个阶段本身不能改时长，也不要使用 "shorten_current_sec" / "extend_current_sec" / "finish_current" / "extend_recovery_sec" / "aerobic_*"；你能调整的是后面还没开始的 HIIT 安排。
只输出一个 JSON 对象，不要其他文字或代码块标记：
{"reply":"屏幕回复，不超过 80 字","say":"语音播报，不超过 40 字，可为空","title":"不超过 12 字的动作标题","confirm":false,"end_workout":false,"changes":{}}

changes 里只能出现下列计划类字段（都可省略；不改就写 {}）：
- "target_scale_pct": 40–120 的整数，把后面还没开始的高强度轮目标按比例缩放（100 = 不改）
- "hr_low_pct": 整数，高强度的有效心率阈值（%HRmax）：可在 ${l.hrLowFloorPct}% 到当前设置 ${l.hrLowPct}% 之间调整
- "hr_high_pct": 整数，高强区上限（%HRmax）：可在 ${l.hrHighFloorPct}% 到用户上限 ${l.hrHighPct}% 之间调整（单次最多改 ${l.hrMaxStepPct} 个百分点）
- "recovery_pct": 50–300 的整数，把后面还没开始的恢复轮上限按比例缩放（100 = 不改）
- "add_rounds": 1–5，本场加 1–5 轮（当前还能加 ${l.maxAddRoundsNow} 轮）
- "remove_rounds": 正整数，减掉还没开始的完整轮（当前还有 ${l.unstartedRounds} 轮可减）
- "skip_to_cooldown": true，收掉所有没开始的轮次，本轮结束后直接进冷身
- "end_workout": true，学员明确说不练了 / 结束整场时用（App 会再让学员确认一次）

怎么当教练：
1. 学员说得明确（「少一轮」「后面降一点」「再加一轮」）→ 直接改：confirm=false，changes 填具体数字，reply 写清改了什么。
2. 学员只是说状态 / 问建议 → confirm=true，把方案写进 changes，reply 用商量语气，等学员点确认。
3. 不改计划也能回话：changes 留空 {}，confirm=false，给节奏 / 呼吸 / 鼓励或回答数据问题（如后面还有几轮、每轮多久）。
4. 说到胸痛、胸闷、头晕、恶心、异常气短、受伤 → end_workout=true，建议立刻停止并休息，不给医疗建议。
5. 只要不越过上面给的边界，怎么改由你根据学员状态决定；不能改今天的模板本身。回复要短、像教练说话，别念规则。
        """.trimIndent() + mixedNote
    }

    private fun dataBlock(ctx: AiChatContext): String = buildString {
        append(Loc.tr("训练类型：{0}；", sessionKindLabel(ctx.sessionKind)))
        append(Loc.tr("模板：{0}；当前阶段：{1}；", ctx.templateName, zoneName(ctx.zone)))
        when (ctx.zone) {
            "aerobic" -> appendAerobicData(this, ctx)
            "hard", "recovery" -> appendIntervalData(this, ctx)
            else -> appendEasyData(this, ctx)
        }
        append(Loc.tr("之前调整：{0}。", ctx.recentAdjustments.takeLast(5).joinToString("；").ifBlank { Loc.tr("无") }))
        if (ctx.history.isNotEmpty()) {
            append(Loc.tr("\n最近对话（旧→新）："))
            ctx.history.takeLast(6).forEach { (role, text) ->
                append("\n${if (role == "user") Loc.tr("学员") else Loc.tr("教练")}：${text.take(80)}")
            }
        }
        if (!ctx.proactiveReason.isNullOrBlank()) {
            append(Loc.tr("\n【你主动发起】触发原因：{0}。没有学员的新消息；根据数据给一句主动提醒并**必须 confirm=true**（等学员点按钮才改）。", ctx.proactiveReason))
        } else {
            append(Loc.tr("\n学员刚发来：{0}", ctx.userMessage.orEmpty()))
        }
    }

    /** Data for a steady-state aerobic phase: effective target, cap, HR zone, no HIIT fields. */
    private fun appendAerobicData(sb: StringBuilder, ctx: AiChatContext) {
        val remaining = (ctx.targetSec - ctx.effectiveSec).coerceAtLeast(0)
        sb.append(Loc.tr("阶段模式：{0}；", if (ctx.aerobicFixedDuration) Loc.tr("固定时长（按模板时间结束，不改目标 / 加时 / 走步）") else Loc.tr("有效目标模式")))
        sb.append(Loc.tr("有效目标：{0}；已累计有效：{1}；还差：{2}；阶段已用：{3}；最长上限：{4}；", formatMinSec(ctx.targetSec), formatMinSec(ctx.effectiveSec), formatMinSec(remaining), formatMinSec(ctx.elapsedSec), formatMinSec(ctx.hardCapSec)))
        sb.append(Loc.tr("当前心率：{0}；有氧区间：{1} bpm（{2}%）– {3} bpm（{4}%）；", ctx.currentBpm?.let { "$it bpm" } ?: Loc.tr("未连接"), ctx.thresholdBpm, ctx.limits.hrLowPct, ctx.ceilingBpm, ctx.limits.hrHighPct))
        if (ctx.aerobicWalkRemainingSec > 0) sb.append(Loc.tr("正在步行恢复：还剩 {0} 秒；", ctx.aerobicWalkRemainingSec))
        sb.append(Loc.tr("最近 60 秒心率（每秒 1 点，旧→新）：{0}；", ctx.hrTrend.joinToString("、").ifBlank { Loc.tr("无") }))
        if (!ctx.aerobicFixedDuration) sb.append(Loc.tr("本阶段最多还能加时：{0}；", formatMinSec(ctx.aerobicExtendRoomSec)))
        sb.append(Loc.tr("本场已练 {0} / 计划约 {1}。", formatMinSec(ctx.totalElapsedSec), formatMinSec(ctx.plannedTotalSec)))
    }

    /** Data for a HIIT hard / recovery round: thresholds, cap, recovery, rounds and budget. */
    private fun appendIntervalData(sb: StringBuilder, ctx: AiChatContext) {
        val l = ctx.limits
        if (ctx.round > 0) sb.append(Loc.tr("轮次：第 {0} / {1} 轮；", ctx.round, ctx.rounds))
        sb.append(Loc.tr("当前{0}：{1}；", if (ctx.zone == "hard") Loc.tr("目标有效秒") else Loc.tr("上限"), formatMinSec(ctx.targetSec)))
        sb.append(Loc.tr("已累计/已恢复：{0}；阶段已用：{1}；", formatMinSec(ctx.effectiveSec), formatMinSec(ctx.elapsedSec)))
        sb.append(Loc.tr("当前心率：{0}；本轮峰值：{1}；", ctx.currentBpm?.let { "$it bpm" } ?: Loc.tr("未连接"), ctx.peakBpm?.let { "$it bpm" } ?: Loc.tr("未知")))
        if (ctx.zone == "recovery") sb.append(Loc.tr("已回落：{0}；", ctx.recoveryDropBpm?.let { "$it bpm" } ?: Loc.tr("未知")))
        sb.append(Loc.tr("有效阈值：{0} bpm（{1}%）；强度上限：{2} bpm（{3}%）；", ctx.thresholdBpm, l.hrLowPct, ctx.ceilingBpm, l.hrHighPct))
        sb.append(Loc.tr("单段最长：{0}；本场已练 {1} / 计划约 {2}。", formatMinSec(ctx.hardCapSec), formatMinSec(ctx.totalElapsedSec), formatMinSec(ctx.plannedTotalSec)))
        sb.append(Loc.tr("最近 60 秒心率（每秒 1 点，旧→新）：{0}；", ctx.hrTrend.joinToString("、").ifBlank { Loc.tr("无") }))
        sb.append(Loc.tr("当前已生效的调整：后续目标 {0}%、强度带 {1}–{2}%、后续恢复 {3}%、本场已加 {4} 轮 / 已减 {5} 轮；", ctx.policy.targetScalePct, l.hrLowPct, l.hrHighPct, ctx.policy.recoveryPct, ctx.policy.addedRounds, ctx.policy.removedRounds))
        if (ctx.zone == "hard") {
            sb.append(Loc.tr("本次可调：当前高强度 ±{0} 秒；下一轮恢复 +10–120 秒；", l.workAdjustLimitSec))
        } else {
            sb.append(Loc.tr("本次可调：当前恢复上限 +10–{0} 秒（最高到 {1} 秒）；", l.recoveryAdjustLimitSec, l.recoveryHi))
        }
        sb.append(Loc.tr("后续恢复上限范围 {0}–{1}；", formatMinSec(l.recoveryLo), formatMinSec(l.recoveryHi)))
        sb.append(Loc.tr("本场还能加 {0} 轮（单次最多 5 轮）；高强总时长预算还剩 {1}；", l.maxAddRoundsNow, formatMinSec(l.hardBudgetRemainingSec)))
        sb.append(if (l.hasRoundBlock) Loc.tr("本块还有 {0} 个未开始的轮次可减；", l.unstartedRounds) else Loc.tr("这个模板没有循环轮次，不能加减轮；"))
    }

    /** Data for warm-up / cool-down: plan-level info only, and only when the plan has HIIT rounds. */
    private fun appendEasyData(sb: StringBuilder, ctx: AiChatContext) {
        val l = ctx.limits
        sb.append(Loc.tr("阶段已用：{0}；本场已练 {1} / 计划约 {2}。", formatMinSec(ctx.elapsedSec), formatMinSec(ctx.totalElapsedSec), formatMinSec(ctx.plannedTotalSec)))
        sb.append(Loc.tr("当前心率：{0}；", ctx.currentBpm?.let { "$it bpm" } ?: Loc.tr("未连接")))
        sb.append(Loc.tr("最近 60 秒心率（每秒 1 点，旧→新）：{0}；", ctx.hrTrend.joinToString("、").ifBlank { Loc.tr("无") }))
        if (!hasInterval(ctx.sessionKind)) {
            sb.append(Loc.tr("这个模板没有高强度轮次，也没有可加减的轮次；现在不是有氧阶段，有氧参数要到有氧阶段才能调整。"))
            return
        }
        sb.append(Loc.tr("现在不是高强度 / 恢复阶段，当前阶段时长不可调；下面是后面还没开始的 HIIT 安排："))
        sb.append(Loc.tr("后续高强度目标比例 {0}%；强度带 {1}–{2}%；后续恢复 {3}%；本场已加 {4} 轮 / 已减 {5} 轮；", ctx.policy.targetScalePct, l.hrLowPct, l.hrHighPct, ctx.policy.recoveryPct, ctx.policy.addedRounds, ctx.policy.removedRounds))
        sb.append(Loc.tr("后续恢复上限范围 {0}–{1}；", formatMinSec(l.recoveryLo), formatMinSec(l.recoveryHi)))
        sb.append(Loc.tr("本场还能加 {0} 轮（单次最多 5 轮）；高强总时长预算还剩 {1}；", l.maxAddRoundsNow, formatMinSec(l.hardBudgetRemainingSec)))
        sb.append(if (l.hasRoundBlock) Loc.tr("本块还有 {0} 个未开始的轮次可减；", l.unstartedRounds) else Loc.tr("这个模板没有循环轮次，不能加减轮；"))
    }

    private fun zoneName(zone: String): String = when (zone) {
        "hard" -> Loc.tr("高强度")
        "aerobic" -> Loc.tr("有氧")
        "recovery" -> Loc.tr("恢复")
        else -> Loc.tr("热身/冷身")
    }

    /** Parse the model's chat JSON; returns null when the reply is unusable. */
    fun parseResponse(ctx: AiChatContext, raw: String, latencyMs: Long): AiChatReply? {
        val json = extractJson(raw) ?: return null
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val reply = clean(obj.optString("reply"), 90)
        val say = clean(obj.optString("say"), 44)
        val title = clean(obj.optString("title"), 14)
        val confirm = obj.optBoolean("confirm", false)
        var endWorkout = obj.optBoolean("end_workout", false)
        val ch = obj.optJSONObject("changes")
        var adj: AiAdjustment? = null
        if (ch != null) {
            fun intOpt(key: String): Int? =
                if (ch.has(key) && !ch.isNull(key)) ch.optInt(key, 0).takeIf { it != 0 } else null
            val a = AiAdjustment(
                targetScalePct = intOpt("target_scale_pct")?.takeIf { it in 30..150 && it != 100 },
                hrLowPct = intOpt("hr_low_pct")?.takeIf { it in 40..99 },
                hrHighPct = intOpt("hr_high_pct")?.takeIf { it in 40..100 },
                recoveryPct = intOpt("recovery_pct")?.takeIf { it in 30..400 && it != 100 },
                addRounds = ch.optInt("add_rounds", 0).coerceIn(0, 5),
                removeRounds = ch.optInt("remove_rounds", 0).coerceIn(0, 30),
                skipToCooldown = ch.optBoolean("skip_to_cooldown", false),
                shortenCurrentSec = ch.optInt("shorten_current_sec", 0).coerceIn(0, 300),
                extendCurrentSec = ch.optInt("extend_current_sec", 0).coerceIn(0, 300),
                finishCurrent = ch.optBoolean("finish_current", false),
                extendRecoverySec = ch.optInt("extend_recovery_sec", 0).coerceIn(0, 300),
                endWorkout = ch.optBoolean("end_workout", false),
                aerobicWalkSec = ch.optInt("aerobic_walk_sec", 0).coerceIn(0, 120),
                aerobicExtendSec = ch.optInt("aerobic_extend_sec", 0).coerceIn(0, 300),
                aerobicCeilingDrop = ch.optInt("aerobic_ceiling_drop", 0).coerceIn(0, AI_AEROBIC_CEILING_STEP_MAX),
                aerobicTargetPct = intOpt("aerobic_target_pct")?.takeIf { it in 50..99 },
            )
            if (!a.isEmpty) adj = a
            if (a.endWorkout) endWorkout = true
        }
        if (endWorkout) endWorkout = true
        if (reply.isBlank() && say.isBlank()) return null
        return AiChatReply(
            text = reply.ifBlank { say },
            say = say,
            title = title,
            adjustment = adj,
            confirm = confirm || ctx.proactiveReason != null,
            endWorkout = endWorkout,
            source = "AI",
            latencyMs = latencyMs,
        )
    }

    /** Shown when the chat request fails: nothing is changed, and it says so. */
    fun localFailure(reason: String, latencyMs: Long = 0L): AiChatReply = AiChatReply(
        text = Loc.tr("没连上 AI（{0}），这句话没有改动任何计划。训练计时不受影响；可以稍后再发，或直接用「跳过 / 结束」。", reason),
        say = "",
        title = Loc.tr("未执行"),
        adjustment = null,
        confirm = false,
        endWorkout = false,
        source = "LOCAL",
        latencyMs = latencyMs,
        reason = reason,
    )

    /** Suggestion the app makes locally when the proactive AI request fails. */
    fun localProactive(ctx: AiChatContext, latencyMs: Long = 0L): AiChatReply {
        val hard = ctx.zone == "hard"
        return if (hard) {
            val cut = minOf(15, ctx.limits.workAdjustLimitSec).coerceAtLeast(5)
            AiChatReply(
                text = Loc.tr("心率 {0}，已到强度上限：这轮提前 {1} 秒收，下一轮恢复多给 30 秒，怎么样？", ctx.currentBpm ?: "--", cut),
                say = Loc.tr("心率到上限了，这轮提前收，下一轮多歇一会儿。"),
                title = Loc.tr("主动提醒"),
                adjustment = AiAdjustment(shortenCurrentSec = cut, extendRecoverySec = 30),
                confirm = true,
                endWorkout = false,
                source = "LOCAL",
                latencyMs = latencyMs,
            )
        } else {
            AiChatReply(
                text = Loc.tr("心率回落偏慢：把恢复上限再加 30 秒，等回落够再开始下一轮，怎么样？"),
                say = Loc.tr("回落有点慢，恢复再加 30 秒。"),
                title = Loc.tr("主动提醒"),
                adjustment = AiAdjustment(extendRecoverySec = 30),
                confirm = true,
                endWorkout = false,
                source = "LOCAL",
                latencyMs = latencyMs,
            )
        }
    }

    private fun clean(text: String, maxLen: Int): String {
        val t = text.trim().replace(Regex("\\s+"), " ")
        return if (t.length <= maxLen) t else t.take(maxLen).trimEnd('，', '。', '、', ' ')
    }

    /** First balanced {...} containing "reply" in a model reply (tolerates fences or stray text). */
    private fun extractJson(text: String): String? {
        var i = 0
        while (i < text.length) {
            if (text[i] == '{') {
                var depth = 0
                var inString = false
                var escape = false
                for (j in i until text.length) {
                    val c = text[j]
                    if (inString) {
                        when {
                            escape -> escape = false
                            c == '\\' -> escape = true
                            c == '"' -> inString = false
                        }
                    } else {
                        when (c) {
                            '"' -> inString = true
                            '{' -> depth++
                            '}' -> {
                                depth--
                                if (depth == 0) {
                                    val candidate = text.substring(i, j + 1)
                                    if (candidate.contains("\"reply\"")) return candidate
                                    break
                                }
                            }
                        }
                    }
                }
                if (depth == 0) {
                    i += 1
                    continue
                }
            }
            i++
        }
        return null
    }
}

// ---------------------------------------------------------------------------
// Aerobic AI follow: steady-state coaching (keep / extend / walk / finish)
// ---------------------------------------------------------------------------

/** Numbers handed to the model at an aerobic checkpoint. */
data class AiAerobicContext(
    /** "aerobic_periodic" | "aerobic_target" | "aerobic_cap". */
    val checkpoint: String,
    val elapsedSec: Int,
    val effectiveSec: Int,
    val targetSec: Int,
    val capSec: Int,
    val currentBpm: Int?,
    val avgBpm: Int?,
    /** Average HR of the first half of this phase (after the first minute). */
    val firstAvgBpm: Int?,
    /** Average HR of the last 5 minutes. */
    val recentAvgBpm: Int?,
    /** Cardiac drift % = (recent − first) / first × 100. */
    val driftPct: Int?,
    val hrTrend: List<Int>,
    val lowBpm: Int,
    val highBpm: Int,
    val lowPct: Int,
    val highPct: Int,
    val walkRemainingSec: Int,
    val walksUsed: Int,
    val canWalkNow: Boolean,
    val canExtend: Boolean,
    /** Largest extension allowed right now (seconds, 60–300). */
    val maxExtendSecNow: Int,
    val totalElapsedSec: Int,
    val recentAdjustments: List<String>,
    /** True when the current bpm comes from a fresh HR packet. */
    val currentFresh: Boolean = true,
    /** Number of valid samples in the non-overlapping recent window. */
    val recentSampleCount: Int = 0,
)

/** Decision at an aerobic checkpoint; the engine clamps every number again. */
data class AiAerobicDecision(
    /** keep | extend | walk | finish. */
    val action: String,
    val addSeconds: Int,
    val headline: String,
    val say: String,
    val label: String,
    val source: String,
    val latencyMs: Long = 0L,
    val reason: String? = null,
    /** Checkpoint or "目标检查" / "漂移检查". */
    val checkpointLabel: String = "",
)

object AiAerobicCoach {

    fun checkpointLabel(cp: String): String = when (cp) {
        "aerobic_target" -> Loc.tr("目标检查")
        "aerobic_cap" -> Loc.tr("上限检查")
        else -> Loc.tr("稳态检查")
    }

    fun buildMessages(ctx: AiAerobicContext): List<DeepSeekClient.Message> {
        val system = """
你是稳态有氧训练（Zone 2 / 中等强度持续有氧）的现场教练。训练中每 5–10 分钟看一次心率、心率变化趋势和已完成的有效时间，判断维持、建议加时、插入步行恢复，还是建议提前收尾。你的加时 / 结束建议会作为选项展示给用户，由用户点按钮确认后才生效。只输出一个 JSON 对象，不要其他文字或代码块标记：
{"action":"keep|extend|walk|finish","add_seconds":0,"say":"30 字以内口语化播报","why":"14 字以内屏幕标题","label":"6 字以内动作标签"}

动作说明：
- "keep"：不改计划，给一句节奏 / 呼吸 / 鼓励（add_seconds=0）。目标检查（aerobic_target）时不要用 keep，请明确给 extend 或 finish。
- "extend"：目标检查（aerobic_target）时有效达标且状态稳，或上限检查（aerobic_cap）时有效目标还没到且当前心率在区、读数新鲜、近 5 分钟平均心率没有明显上升（变化 ≤3%），可以建议继续练；add_seconds = ${AI_AEROBIC_EXTEND_MIN_SECONDS}–${AI_AEROBIC_EXTEND_MAX_SECONDS} 秒（1–5 分钟），按当前剩余额度 max_extend 秒以内取值。上限检查时的继续只延长最长时长，不改变有效目标。用户会看到「继续练 / 结束」的选择卡片，由用户点按钮确认后才生效。不要单凭心率变化趋势加时。
- "walk"：插入步行恢复，add_seconds = ${AI_AEROBIC_WALK_MIN_SECONDS}–${AI_AEROBIC_WALK_MAX_SECONDS} 秒。心率超过上限、或目标检查时心率仍偏高时用。只能在 can_walk=true 且当前心率读数新鲜时用，否则改用 keep 并在 say 里提醒放慢。
- "finish"：建议结束本段。心率持续偏高、或目标检查时心率仍偏高 / 状态差时用。上限检查（aerobic_cap）时如果有效目标还没到，说明还差多少，再按状态给 continue 或收尾的建议，不要替用户决定。用户会看到「是否结束本次运动，还是再练几分钟」并自己选择；程序不会自动结束，到最长时长时会由用户选择继续或结束。

教练规则（依据运动生理学与耐力训练指南）：
1. 中等强度有氧 = 65–75% HRmax（Zone 2 约 60–70%），RPE 3–4/10，能说完整句子；心率是参考，体感同样重要。
2. 本上下文没有配速/功率数据，只能看到心率趋势（未校正配速/功率），不能据此断定生理性心率漂移。心率变化 3–5% 可作为参考；≥5% 时优先提醒放慢；不要单凭趋势值加时或改计划。
3. 训练前 5 分钟心率还没稳定，不据此判断；第一个检查点通常已经是 5:00。
4. 心率超过上限：先提醒「放慢一点」（不是立刻停）；走 1 分钟左右通常能回落 5–10 拍。心率低于下沿：提醒「稍微加快一点」，不要靠加时补。
5. 只有有效达标 + 当前读数新鲜且心率在区 + 近期心率变化 ≤3% 才 extend；每次 1–5 分钟，总量有上限，不是越多越好。
6. 用户说累 / 没睡好 / 天热 → 保守：优先放慢、插走步、建议缩短或结束，不要加时。
7. 安全词（胸痛、胸闷、头晕、恶心、异常气短）→ action=finish，say 里建议立即停止并休息，不给医疗建议。
8. say 要像教练在现场说话，短、能照做；不要念规则、不要提 JSON 或数字上限。
9. 目标检查（aerobic_target）时根据前几轮 / 本阶段表现判断：完成得好可建议 extend（用户同意后继续），一般或压力大可建议 finish（用户可选结束或再练几分钟）；上限检查（aerobic_cap）时如果有效目标还没到，先说明有效还差多少，再按当前状态建议 extend（继续练到达标，只延长最长时长）或 finish（建议收尾）；不要替用户直接决定，程序也不会自动结束。
        """.trimIndent() + "\n\n【输出语言】why、say、label 必须使用 " + Loc.aiLanguageName() + "。"

        val data = buildString {
            append(Loc.tr("检查点：{0}；阶段已用 {1}；有效累计 {2} / 目标 {3}；当前上限 {4}；", checkpointLabel(ctx.checkpoint), formatMinSec(ctx.elapsedSec), formatMinSec(ctx.effectiveSec), formatMinSec(ctx.targetSec), formatMinSec(ctx.capSec)))
            append(Loc.tr("当前心率：{0}；区间 {1}–{2} bpm（{3}–{4}% HRmax）；本阶段平均 {5}；前半程均值 {6}；近 5 分钟均值 {7}；心率变化 {8}%（未校正配速/功率，仅供参考）。",
                ctx.currentBpm?.let { "$it bpm" } ?: Loc.tr("未连接"), ctx.lowBpm, ctx.highBpm, ctx.lowPct, ctx.highPct,
                ctx.avgBpm?.let { "$it bpm" } ?: "--", ctx.firstAvgBpm?.let { "$it bpm" } ?: "--",
                ctx.recentAvgBpm?.let { "$it bpm" } ?: "--", ctx.driftPct?.toString() ?: "?"))
            append(Loc.tr("心率读数新鲜：{0}；近 5 分钟有效采样 {1} 个；", if (ctx.currentFresh) Loc.tr("是") else Loc.tr("否（断流/过期）"), ctx.recentSampleCount))
            append(Loc.tr("最近 60 秒心率（每秒 1 点，旧→新）：{0}；", ctx.hrTrend.joinToString("、").ifBlank { Loc.tr("无") }))
            if (ctx.walkRemainingSec > 0) append(Loc.tr("正在步行恢复：还剩 {0} 秒；", ctx.walkRemainingSec)) else append(Loc.tr("当前不在步行恢复；"))
            append(Loc.tr("本阶段已插走步 {0}/{1} 次；现在可走：{2}；", ctx.walksUsed, AI_AEROBIC_WALKS_PER_PHASE, if (ctx.canWalkNow) Loc.tr("是") else Loc.tr("否")))
            append(Loc.tr("现在可加时：{0}；单次最多可加 {1} 秒；本场已练 {2}。", if (ctx.canExtend) Loc.tr("是") else Loc.tr("否"), ctx.maxExtendSecNow, formatMinSec(ctx.totalElapsedSec)))
            append(Loc.tr("之前调整：{0}", ctx.recentAdjustments.takeLast(4).joinToString("；").ifBlank { Loc.tr("无") }))
        }
        return listOf(
            DeepSeekClient.Message("system", system),
            DeepSeekClient.Message("user", data),
        )
    }

    fun parseResponse(ctx: AiAerobicContext, raw: String, latencyMs: Long): AiAerobicDecision? {
        val json = extractJson(raw) ?: return null
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val action = when (val a = obj.optString("action").trim().lowercase()) {
            "keep", "extend", "walk", "finish" -> a
            // Unknown actions are rejected instead of silently becoming "keep" or an extension.
            else -> return null
        }
        val say = clean(obj.optString("say"), 46)
        val why = clean(obj.optString("why"), 16)
        val label = clean(obj.optString("label"), 8)
        if (say.isBlank() && why.isBlank()) return null
        val hasAdd = obj.has("add_seconds") && !obj.isNull("add_seconds")
        val add = if (hasAdd) obj.optInt("add_seconds", Int.MIN_VALUE) else Int.MIN_VALUE
        // extend / walk without an explicit positive add_seconds are malformed: reject rather
        // than clamping 0 up to the minimum allowed duration.
        if (action == "extend" || action == "walk") {
            if (!hasAdd || add <= 0) return null
        }
        return AiAerobicDecision(
            action = action,
            addSeconds = when (action) {
                "extend" -> add.coerceIn(AI_AEROBIC_EXTEND_MIN_SECONDS, AI_AEROBIC_EXTEND_MAX_SECONDS)
                "walk" -> add.coerceIn(AI_AEROBIC_WALK_MIN_SECONDS, AI_AEROBIC_WALK_MAX_SECONDS)
                else -> 0
            },
            headline = why.ifBlank { say.take(16) },
            say = say,
            label = label.ifBlank {
                when (action) {
                    "extend" -> Loc.tr("加时")
                    "walk" -> Loc.tr("步行恢复")
                    "finish" -> Loc.tr("提前收尾")
                    else -> Loc.tr("保持")
                }
            },
            source = "AI",
            latencyMs = latencyMs,
            checkpointLabel = checkpointLabel(ctx.checkpoint),
        )
    }

    /** Local steady-state rule used when AI is off / times out / has no key. */
    fun localFallback(ctx: AiAerobicContext, latencyMs: Long = 0L): AiAerobicDecision {
        val bpm = if (ctx.currentFresh) ctx.currentBpm else null
        val high = ctx.highBpm
        val low = ctx.lowBpm
        // No pace/power data: never start a walk or change the plan from a heart-rate trend
        // alone; only a fresh reading clearly above the aerobic ceiling triggers a walk.
        val needWalk = ctx.canWalkNow && bpm != null && bpm > high
        val tooHigh = bpm != null && bpm > high
        val tooLow = bpm != null && bpm < low
        return when {
            ctx.checkpoint == "aerobic_target" -> AiAerobicDecision(
                action = "finish",
                addSeconds = 0,
                headline = Loc.tr("有效目标已到"),
                say = if (ctx.driftPct != null && ctx.driftPct >= 5) Loc.tr("目标到了，今天有点吃力，是就此结束还是再练几分钟？")
                    else Loc.tr("目标到了，是就此结束还是再练几分钟？"),
                label = Loc.tr("建议结束"),
                source = "LOCAL", latencyMs = latencyMs, checkpointLabel = checkpointLabel(ctx.checkpoint),
            )
            // The near-cap checkpoint is informational only: reaching the cap never ends the
            // phase automatically; the user chooses continue or finish at that point.
            ctx.checkpoint == "aerobic_cap" -> AiAerobicDecision(
                action = "keep",
                addSeconds = 0,
                headline = Loc.tr("本地规则：临近最长，到点由你选择继续或结束"),
                say = Loc.tr("快到最后时间了，保持节奏，到点会问你要不要继续"),
                label = Loc.tr("保持"),
                source = "LOCAL", latencyMs = latencyMs, checkpointLabel = checkpointLabel(ctx.checkpoint),
            )
            needWalk -> AiAerobicDecision(
                action = "walk",
                addSeconds = 60,
                headline = Loc.tr("本地规则：心率偏高，走 1 分钟"),
                say = Loc.tr("心率偏高，走一分钟，降下来再继续"),
                label = Loc.tr("步行恢复"),
                source = "LOCAL", latencyMs = latencyMs, checkpointLabel = checkpointLabel(ctx.checkpoint),
            )
            tooHigh -> AiAerobicDecision(
                action = "keep",
                addSeconds = 0,
                headline = Loc.tr("本地规则：心率偏高，放慢一点"),
                say = Loc.tr("心率偏高，放慢一点"),
                label = Loc.tr("放慢"),
                source = "LOCAL", latencyMs = latencyMs, checkpointLabel = checkpointLabel(ctx.checkpoint),
            )
            tooLow -> AiAerobicDecision(
                action = "keep",
                addSeconds = 0,
                headline = Loc.tr("本地规则：心率偏慢，加快一点"),
                say = Loc.tr("心率偏慢，稍微加快一点"),
                label = Loc.tr("加快"),
                source = "LOCAL", latencyMs = latencyMs, checkpointLabel = checkpointLabel(ctx.checkpoint),
            )
            else -> AiAerobicDecision(
                action = "keep",
                addSeconds = 0,
                headline = Loc.tr("本地规则：节奏正常，保持"),
                say = Loc.tr("节奏不错，保持这个速度，呼吸匀一点"),
                label = Loc.tr("保持"),
                source = "LOCAL", latencyMs = latencyMs, checkpointLabel = checkpointLabel(ctx.checkpoint),
            )
        }
    }

    private fun clean(text: String, maxLen: Int): String {
        val t = text.trim().replace(Regex("\\s+"), " ")
        return if (t.length <= maxLen) t else t.take(maxLen).trimEnd('，', '。', '、', ' ')
    }

    private fun extractJson(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return text.substring(start, end + 1)
    }
}
