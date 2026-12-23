package dev.bri.polarbear.ai

import dev.bri.polarbear.data.TemplateCodec
import dev.bri.polarbear.workout.WorkoutTemplate
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.defaultZoneRanges
import dev.bri.polarbear.workout.flattenTemplate
import dev.bri.polarbear.workout.templateTotalSeconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateImportParserTest {
    @Test fun aerobicPromptExampleImportsWithoutChangingZones() {
        val parsed = TemplateImportParser.parse(AiPromptBuilder.templateFormatRules()).getOrThrow()
        assertEquals(listOf(ZoneSlot.EASY, ZoneSlot.AEROBIC, ZoneSlot.EASY), flattenTemplate(parsed.items).map { it.zone })
        assertEquals(2400, templateTotalSeconds(parsed.items))
        assertFalse(parsed.hasZoneChanges)
        val current = defaultZoneRanges().map {
            if (it.slot == ZoneSlot.AEROBIC) ZoneRange(it.slot, 64, 73) else it
        }
        assertEquals(current, TemplateImportParser.applyZones(current, parsed.zones))
    }

    @Test fun durationBoundariesSurviveSavingAndReloading() {
        val parsed = TemplateImportParser.parse(
            """{"name":"有氧耐力","items":[
                {"type":"phase","name":"热身","durationSec":300,"zone":"easy"},
                {"type":"phase","name":"连续有氧","durationSec":7200,"zone":"aerobic"},
                {"type":"phase","name":"短冷身","durationSec":5,"zone":"easy"}
            ]}""",
        ).getOrThrow()
        val template = WorkoutTemplate(42, parsed.name, items = parsed.items)
        assertEquals(listOf(template), TemplateCodec.decode(TemplateCodec.encode(listOf(template))))
    }

    @Test fun hiitRepeatBlocksStillImport() {
        val parsed = TemplateImportParser.parse(
            """{"name":"间歇训练","items":[{"type":"block","repeat":2,"phases":[
                {"name":"高强度","durationSec":60,"zone":"hard"},
                {"name":"恢复","durationSec":60,"zone":"recovery"}
            ]}]}""",
        ).getOrThrow()
        val pair = listOf(ZoneSlot.HARD, ZoneSlot.RECOVERY)
        assertEquals(pair + pair, flattenTemplate(parsed.items).map { it.zone })
        assertEquals(240, templateTotalSeconds(parsed.items))
    }

    @Test fun aerobicZoneProposalDoesNotChangeOtherRanges() {
        val parsed = TemplateImportParser.parse(
            """{"zones":{"aerobic":{"low":64,"high":78}},"items":[
                {"name":"快走","durationSec":1800,"zone":"aerobic"}
            ]}""",
        ).getOrThrow()
        val current = defaultZoneRanges()
        val expected = current.map { if (it.slot == ZoneSlot.AEROBIC) ZoneRange(it.slot, 64, 78) else it }
        assertEquals(expected, TemplateImportParser.applyZones(current, parsed.zones))
    }

    @Test fun unknownPhaseZoneIsRejected() {
        val result = TemplateImportParser.parse(
            """{"items":[{"name":"阶段","durationSec":180,"zone":"unknown"}]}""",
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("aerobic"))
    }
}
