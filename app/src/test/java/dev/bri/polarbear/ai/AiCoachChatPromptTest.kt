package dev.bri.polarbear.ai

import dev.bri.polarbear.workout.AiPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCoachChatPromptTest {

    private fun limits() = ChatLimits(
        workAdjustLimitSec = 30,
        recoveryAdjustLimitSec = 60,
        hrLowPct = 80,
        hrHighPct = 92,
        hrLowFloorPct = 70,
        hrHighFloorPct = 85,
        hrMaxStepPct = 8,
        recoveryLo = 60,
        recoveryHi = 180,
        unstartedRounds = 3,
        maxAddRoundsNow = 2,
        hardBudgetRemainingSec = 600,
        hasRoundBlock = true,
        roundHardSec = 60,
        roundRecoverySec = 120,
    )

    private fun ctx(
        zone: String,
        sessionKind: String = "hiit",
        fixedAerobic: Boolean = false,
        extendRoom: Int = 300,
        walkRemaining: Int = 0,
    ) = AiChatContext(
        templateName = "测试模板",
        zone = zone,
        round = if (zone == "hard" || zone == "recovery") 2 else 0,
        rounds = if (zone == "hard" || zone == "recovery") 8 else 0,
        targetSec = if (zone == "aerobic") 36 * 60 else 60,
        effectiveSec = if (zone == "aerobic") 20 * 60 else 50,
        elapsedSec = if (zone == "aerobic") 25 * 60 else 65,
        currentBpm = 138,
        peakBpm = 155,
        recoveryDropBpm = if (zone == "recovery") 22 else null,
        hrTrend = listOf(136, 138, 140),
        thresholdBpm = 144,
        ceilingBpm = 165,
        hardCapSec = if (zone == "aerobic") 43 * 60 else 120,
        totalElapsedSec = 25 * 60,
        plannedTotalSec = 45 * 60,
        policy = AiPolicy(),
        limits = limits(),
        recentAdjustments = emptyList(),
        history = emptyList(),
        userMessage = "有点累",
        sessionKind = sessionKind,
        aerobicFixedDuration = fixedAerobic,
        aerobicExtendRoomSec = extendRoom,
        aerobicWalkRemainingSec = walkRemaining,
    )

    private fun system(c: AiChatContext) = AiCoachChat.buildMessages(c).first().content
    private fun data(c: AiChatContext) = AiCoachChat.buildMessages(c).last().content

    @Test fun aerobicChatPromptUsesOnlyAerobicFields() {
        val c = ctx("aerobic", sessionKind = "aerobic")
        val sys = system(c)
        assertTrue(sys.contains("稳态有氧训练"))
        assertTrue(sys.contains("aerobic_walk_sec"))
        assertTrue(sys.contains("aerobic_target_pct"))
        assertTrue(sys.contains("finish_current"))
        assertFalse(sys.contains("add_rounds"))
        assertFalse(sys.contains("target_scale_pct"))
        assertFalse(sys.contains("recovery_pct"))
        val d = data(c)
        assertTrue(d.contains("训练类型：稳态有氧训练"))
        assertTrue(d.contains("有效目标："))
        assertTrue(d.contains("有氧区间："))
        assertTrue(d.contains("最长上限："))
        assertFalse(d.contains("高强度"))
        assertFalse(d.contains("本场还能加"))
        assertFalse(d.contains("有效阈值"))
    }

    @Test fun aerobicFixedDurationPromptHidesExtendWalkAndTarget() {
        val c = ctx("aerobic", sessionKind = "aerobic", fixedAerobic = true, extendRoom = 0)
        val sys = system(c)
        assertTrue(sys.contains("固定时长模式"))
        assertFalse(sys.contains("aerobic_extend_sec"))
        assertFalse(sys.contains("aerobic_walk_sec"))
        assertFalse(sys.contains("aerobic_target_pct"))
        assertTrue(sys.contains("aerobic_ceiling_drop"))
        val d = data(c)
        assertTrue(d.contains("固定时长"))
        assertFalse(d.contains("本阶段最多还能加时"))
    }

    @Test fun aerobicWithoutRoomSaysCannotExtend() {
        val c = ctx("aerobic", sessionKind = "aerobic", extendRoom = 0)
        assertTrue(system(c).contains("当前不能再加时"))
        assertTrue(data(c).contains("本阶段最多还能加时：0:00"))
    }

    @Test fun hiitChatPromptUsesIntervalFieldsOnly() {
        val c = ctx("hard", sessionKind = "hiit")
        val sys = system(c)
        assertTrue(sys.contains("HIIT 间歇训练"))
        assertTrue(sys.contains("add_rounds"))
        assertTrue(sys.contains("shorten_current_sec"))
        assertFalse(sys.contains("aerobic_walk_sec"))
        assertFalse(sys.contains("aerobic_extend_sec"))
        val d = data(c)
        assertTrue(d.contains("训练类型：HIIT 间歇训练"))
        assertTrue(d.contains("有效阈值："))
        assertTrue(d.contains("本场还能加"))
        assertTrue(d.contains("轮次：第 2 / 8 轮"))
        assertFalse(d.contains("稳态有氧训练"))
        assertFalse(d.contains("有氧区间"))
    }

    @Test fun recoveryPhasePointsToRecoveryFieldOnly() {
        val c = ctx("recovery", sessionKind = "hiit")
        val sys = system(c)
        assertTrue(sys.contains("当前是恢复阶段"))
        assertTrue(sys.contains("当前恢复上限"))
        assertFalse(sys.contains("下一轮恢复多给"))
        val d = data(c)
        assertTrue(d.contains("已回落："))
        assertTrue(d.contains("当前恢复上限 +10–"))
    }

    @Test fun easyInPureAerobicPlanOffersNoRounds() {
        val c = ctx("easy", sessionKind = "aerobic")
        val sys = system(c)
        assertFalse(sys.contains("add_rounds"))
        assertFalse(sys.contains("aerobic_extend_sec"))
        assertTrue(sys.contains("end_workout"))
        val d = data(c)
        assertTrue(d.contains("训练类型：稳态有氧训练"))
        assertTrue(d.contains("这个模板没有高强度轮次"))
        assertFalse(d.contains("本场还能加"))
    }

    @Test fun easyInHiitPlanAllowsPlanLevelChanges() {
        val c = ctx("easy", sessionKind = "hiit")
        val sys = system(c)
        assertTrue(sys.contains("计划类字段"))
        assertTrue(sys.contains("add_rounds"))
        assertFalse(sys.contains("aerobic_walk_sec"))
        val d = data(c)
        assertTrue(d.contains("训练类型：HIIT 间歇训练"))
        assertTrue(d.contains("本场还能加"))
        assertTrue(d.contains("当前阶段时长不可调"))
    }

    @Test fun mixedSessionLabelsBothParts() {
        val c = ctx("hard", sessionKind = "mixed")
        assertTrue(system(c).contains("混合训练"))
        assertTrue(data(c).contains("训练类型：混合训练（HIIT 间歇 + 稳态有氧）"))
        val easy = ctx("easy", sessionKind = "mixed")
        assertTrue(system(easy).contains("混合训练"))
        assertTrue(system(easy).contains("计划类字段"))
    }
}
