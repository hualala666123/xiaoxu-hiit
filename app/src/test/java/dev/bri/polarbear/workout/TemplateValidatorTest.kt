package dev.bri.polarbear.workout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateValidatorTest {

    @Test fun emptyTemplateIsRejected() {
        assertTrue(validateTemplate(emptyList()).isNotEmpty())
    }

    @Test fun validTemplatePasses() {
        val items = listOf(
            TemplateItem.PhaseItem(TemplatePhase("热身", 300, ZoneSlot.EASY)),
            TemplateItem.BlockItem(8, listOf(
                TemplatePhase("高强度", 60, ZoneSlot.HARD),
                TemplatePhase("恢复", 120, ZoneSlot.RECOVERY),
            )),
        )
        assertEquals(emptyList<String>(), validateTemplate(items))
        assertNull(validateTemplateName("我的 HIIT"))
    }

    @Test fun tooShortAndTooLongTotalsAreReported() {
        val short = listOf(TemplateItem.PhaseItem(TemplatePhase("热身", 60, ZoneSlot.EASY)))
        assertTrue(validateTemplate(short).isNotEmpty())

        val long = listOf(TemplateItem.BlockItem(60, listOf(
            TemplatePhase("有氧", 180, ZoneSlot.AEROBIC),
        )))
        // 60 × 180 s = 180 min, still allowed.
        assertEquals(emptyList<String>(), validateTemplate(long))
        val tooLong = listOf(TemplateItem.BlockItem(60, listOf(
            TemplatePhase("有氧", 200, ZoneSlot.AEROBIC),
        )))
        assertTrue(validateTemplate(tooLong).isNotEmpty())
    }

    @Test fun repeatOutsideRangeIsReportedNotClamped() {
        val items = listOf(TemplateItem.BlockItem(61, listOf(
            TemplatePhase("高强度", 60, ZoneSlot.HARD),
        )))
        val errors = validateTemplate(items)
        assertTrue(errors.any { it.contains("61") })
    }

    @Test fun nameTooLongIsRejected() {
        assertNotNull(validateTemplateName("a".repeat(TEMPLATE_NAME_MAX_CHARS + 1)))
        assertNull(validateTemplateName("a".repeat(TEMPLATE_NAME_MAX_CHARS)))
    }
}
