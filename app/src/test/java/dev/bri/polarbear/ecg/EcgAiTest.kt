package dev.bri.polarbear.ecg

import dev.bri.polarbear.data.model.EcgRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EcgAiTest {

    private fun sampleRecord() = EcgRecord(
        id = 3,
        startedAt = 1_766_437_440_000L,
        durationMs = 61_000,
        sampleRate = 130,
        sampleCount = 7930,
        beatCount = 79,
        avgHr = 79,
        minHr = 70,
        maxHr = 91,
        rmssdMs = 25.0,
        sdnnMs = 41.0,
        noisePct = 0.0,
        irregularPct = 1.5,
        quality = "GOOD",
        filePath = "/data/user/0/dev.bri.polarbear/files/ecg/ecg_1.bin",
    )

    @Test
    fun parsesPlainJsonReply() {
        val r = EcgAi.parseReply(
            """{"title":"安静窦性节律","body":"整体平稳，心率 79 bpm。","basis":["信号良好","RMSSD 25 ms","建议保持安静复测"]}""",
        )
        assertEquals("安静窦性节律", r.title)
        assertEquals("整体平稳，心率 79 bpm。", r.body)
        assertEquals(listOf("信号良好", "RMSSD 25 ms", "建议保持安静复测"), r.basis)
    }

    @Test
    fun parsesFencedJsonReplyWithSurroundingText() {
        val r = EcgAi.parseReply(
            "以下是总结：\n```json\n{\"title\":\"大致正常\",\"body\":\"节律规整。\",\"basis\":[\"无明显伪差\"]}\n```",
        )
        assertEquals("大致正常", r.title)
        assertEquals("节律规整。", r.body)
        assertEquals(listOf("无明显伪差"), r.basis)
    }

    @Test
    fun fallsBackToPlainTextWhenNotJson() {
        val r = EcgAi.parseReply("这段记录整体平稳，未见明显异常。")
        assertTrue(r.body.contains("整体平稳"))
        assertTrue(r.basis.isEmpty())
        assertTrue(r.title.isNotBlank())
    }

    @Test
    fun buildMessagesIncludesRawWaveformAndRr() {
        val samples = IntArray(130 * 4) { i -> if (i % 65 == 0) 1200 else 0 }
        val msgs = EcgAi.buildMessages(sampleRecord(), samples)
        assertEquals(listOf("system", "user"), msgs.map { it.role })
        val user = msgs.last().content
        assertTrue(user.contains("【原始波形（µV）】"))
        assertTrue(user.contains("【逐拍 RR 间期"))
        assertTrue(user.contains("500,500"))
        assertTrue(msgs.first().content.contains("JSON"))
        assertTrue(msgs.first().content.contains("不构成医疗诊断"))
    }
}
