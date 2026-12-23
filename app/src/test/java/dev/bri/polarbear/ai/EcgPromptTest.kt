package dev.bri.polarbear.ai

import dev.bri.polarbear.data.model.EcgRecord
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EcgPromptTest {

    private fun sampleRecord() = EcgRecord(
        id = 7,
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

    /** 4 s at 130 Hz with a single-sample R spike every 0.5 s (65 samples -> 500 ms RR). */
    private fun syntheticSamples(): IntArray = IntArray(130 * 4) { i -> if (i % 65 == 0) 1200 else 0 }

    @Test
    fun analyzeEcgBuildsConversationalPromptWithLocalMetrics() {
        val prepared = AiPromptBuilder.analyzeEcg(sampleRecord())
        assertTrue(prepared.actionLabel.contains("心电图"))
        val labels = prepared.fields.map { it.label }
        assertTrue(labels.containsAll(listOf("记录时间", "心率", "HRV", "上传内容")))
        val prompt = prepared.prompt
        assertTrue(prompt.contains("平均 79 bpm"))
        assertTrue(prompt.contains("最低 70 bpm"))
        assertTrue(prompt.contains("最高 91 bpm"))
        assertTrue(prompt.contains("RMSSD 25 ms"))
        assertTrue(prompt.contains("SDNN 41 ms"))
        assertTrue(prompt.contains("未上传"))
        assertTrue(prompt.contains("不构成医疗诊断"))
        assertTrue(prompt.contains("追问"))
        assertTrue(prompt.contains("原始波形文件缺失"))
        assertFalse(prompt.contains("ecg_1.bin"))
        val upload = prepared.fields.first { it.label == "上传内容" }.value
        assertTrue(upload.contains("原始波形文件缺失"))
    }

    @Test
    fun analyzeEcgAttachesRawWaveformAndRrWhenSamplesPresent() {
        val prepared = AiPromptBuilder.analyzeEcg(sampleRecord(), syntheticSamples())
        val prompt = prepared.prompt
        assertTrue(prompt.contains("【原始波形（µV）】"))
        assertTrue(prompt.contains("前 4 秒原始波形"))
        assertTrue(prompt.contains("0s: 1200,0,0"))
        assertTrue(prompt.contains("【逐拍 RR 间期（ms，已剔除明显伪差）】"))
        assertTrue(prompt.contains("共检出"))
        assertTrue(prompt.contains("500,500"))
        assertFalse(prompt.contains("原始波形文件缺失"))
        assertFalse(prompt.contains("ecg_1.bin"))
        val upload = prepared.fields.first { it.label == "上传内容" }.value
        assertTrue(upload.contains("前 4 秒原始波形"))
        assertTrue(upload.contains("逐拍 RR 间期"))
    }

    @Test
    fun chatSystemPromptMentionsRawEcgData() {
        val sys = AiPromptBuilder.chatSystemPrompt(
            age = 30,
            maxHr = 190,
            zones = emptyList(),
            templates = emptyList(),
            recent = emptyList(),
            totalSessions = 0,
            webEnabled = false,
            localEnabled = false,
            autoAttach = false,
            today = "2026-12-23",
        )
        assertTrue(sys.contains("逐点波形"))
        assertTrue(sys.contains("逐拍 RR 间期"))
        assertTrue(sys.contains("不构成医疗诊断"))
    }
}
