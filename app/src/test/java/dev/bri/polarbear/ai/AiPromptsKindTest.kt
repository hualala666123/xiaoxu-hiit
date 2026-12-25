package dev.bri.polarbear.ai

import dev.bri.polarbear.data.model.SessionPhaseRecord
import dev.bri.polarbear.data.model.WorkoutSession
import dev.bri.polarbear.data.model.WorkoutSessionWithDetails
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPromptsKindTest {

    private fun details(zoneKey: String): WorkoutSessionWithDetails {
        val s = WorkoutSession(
            id = 1,
            templateName = "测试模板",
            startedAt = 1_700_000_000_000,
            endedAt = 1_700_000_600_000,
            endReason = "COMPLETED",
            totalPhasesPlanned = 1,
            totalPhasesCompleted = 1,
            durationSeconds = 600,
            maxHrUsed = 190,
            mode = "AI",
        )
        val rec = SessionPhaseRecord(
            sessionId = 1,
            sortOrder = 0,
            phaseName = "阶段",
            plannedDurationSeconds = 600,
            actualDurationSeconds = 600,
            completionStatus = "COMPLETED",
            zoneKey = zoneKey,
        )
        return WorkoutSessionWithDetails(s, emptyList(), emptyList(), listOf(rec))
    }

    @Test fun aerobicSessionIsNotCalledHiit() {
        val prompt = AiPromptBuilder.analyzeSession(details("aerobic"), 190).prompt
        assertTrue(prompt.startsWith("请分析我这次训练记录（训练类型：稳态有氧训练）"))
        assertTrue(prompt.contains("训练类型：稳态有氧训练"))
        assertFalse(prompt.contains("HIIT"))
    }

    @Test fun hiitSessionIsCalledIntervalTraining() {
        val prompt = AiPromptBuilder.analyzeSession(details("hard"), 190).prompt
        assertTrue(prompt.startsWith("请分析我这次训练记录（训练类型：HIIT 间歇训练）"))
        assertTrue(prompt.contains("训练类型：HIIT 间歇训练"))
        assertFalse(prompt.contains("稳态有氧训练"))
    }

    @Test fun recentSummaryNamesTheActualKinds() {
        val aerobic = AiPromptBuilder.analyzeRecent(listOf(details("aerobic")), 190, 30)!!
        assertTrue(aerobic.prompt.contains("最近 1 次稳态有氧训练"))
        val hiit = AiPromptBuilder.analyzeRecent(listOf(details("hard")), 190, 30)!!
        assertTrue(hiit.prompt.contains("最近 1 次 HIIT 训练"))
        val mixed = AiPromptBuilder.analyzeRecent(listOf(details("aerobic"), details("hard")), 190, 30)!!
        assertTrue(mixed.prompt.contains("含 HIIT 间歇与稳态有氧"))
    }

    @Test fun chatSystemPromptTellsCoachToReadTrainingType() {
        val sys = AiPromptBuilder.chatSystemPrompt(
            age = 30, maxHr = 190, zones = emptyList(), templates = emptyList(),
            recent = emptyList(), totalSessions = 0, webEnabled = false, localEnabled = false,
            autoAttach = false, today = "2026-12-25",
        )
        assertTrue(sys.contains("先看记录里的「训练类型」"))
        assertTrue(sys.contains("不要把稳态有氧记录说成 HIIT"))
    }
}
