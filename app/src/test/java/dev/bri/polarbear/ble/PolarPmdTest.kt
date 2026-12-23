package dev.bri.polarbear.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolarPmdTest {

    @Test
    fun startEcgCommandMatchesPolarDefaults() {
        val cmd = PolarPmd.startEcgCommand(PolarPmd.DEFAULT_ECG_SETTINGS)
        // Only sample rate + resolution: the H10 rejects unadvertised range/channel entries.
        val expected = byteArrayOf(
            0x02, 0x00,
            0x00, 0x01, 0x82.toByte(), 0x00,
            0x01, 0x01, 0x0E, 0x00,
        )
        assertArrayEquals(expected, cmd)
    }

    @Test
    fun startCommandFromH10SettingsOnlyCarriesAdvertisedEntries() {
        // Actual H10 GET_SETTINGS response parameters: sample rate 130, resolution 14 only.
        val h10Params = byteArrayOf(
            0x00, 0x01, 0x82.toByte(), 0x00,
            0x01, 0x01, 0x0E, 0x00,
        )
        val chosen = PolarPmd.chooseEcgSettings(PolarPmd.parseSettings(h10Params))
        assertNotNull(chosen)
        assertEquals(130, chosen!!.sampleRate)
        assertEquals(14, chosen.resolution)
        assertNull(chosen.range)
        assertNull(chosen.channels)
        assertArrayEquals(
            byteArrayOf(
                0x02, 0x00,
                0x00, 0x01, 0x82.toByte(), 0x00,
                0x01, 0x01, 0x0E, 0x00,
            ),
            PolarPmd.startEcgCommand(chosen),
        )

        // Range and channels are serialized only when explicitly selected.
        val full = PolarPmd.startEcgCommand(
            PolarPmd.EcgSettings(sampleRate = 130, resolution = 14, range = 20000, channels = 1),
        )
        assertArrayEquals(
            byteArrayOf(
                0x02, 0x00,
                0x00, 0x01, 0x82.toByte(), 0x00,
                0x01, 0x01, 0x0E, 0x00,
                0x02, 0x01, 0x20, 0x4E,
                0x04, 0x01, 0x01,
            ),
            full,
        )
    }

    @Test
    fun settingsQueryAndStopCommandsUseMeasurementType() {
        assertArrayEquals(byteArrayOf(0x01, 0x00), PolarPmd.getSettingsCommand())
        assertArrayEquals(byteArrayOf(0x03, 0x00), PolarPmd.stopCommand())
    }

    @Test
    fun parsesSettingsResponseAndChoosesHighestValues() {
        val data = byteArrayOf(
            0x00, 0x01, 0x82.toByte(), 0x00, // sample rate 130
            0x01, 0x01, 0x0E, 0x00,         // resolution 14
            0x02, 0x01, 0x20, 0x4E,         // range 20000
            0x04, 0x01, 0x01,               // channels 1
            0x05, 0x01, 0x00, 0x00, 0x80.toByte(), 0x3F, // factor 1.0f
        )
        val parsed = PolarPmd.parseSettings(data)
        assertEquals(listOf(130), parsed[PolarPmd.SETTING_SAMPLE_RATE])
        assertEquals(listOf(14), parsed[PolarPmd.SETTING_RESOLUTION])
        assertEquals(listOf(20000), parsed[PolarPmd.SETTING_RANGE])
        assertEquals(listOf(1), parsed[PolarPmd.SETTING_CHANNELS])

        val chosen = PolarPmd.chooseEcgSettings(parsed)
        assertNotNull(chosen)
        assertEquals(130, chosen!!.sampleRate)
        assertEquals(14, chosen.resolution)
        assertEquals(20000, chosen.range)
        assertEquals(1, chosen.channels)
        assertNull(PolarPmd.chooseEcgSettings(emptyMap()))
    }

    @Test
    fun parsesControlPointResponse() {
        val response = PolarPmd.parseControlResponse(
            byteArrayOf(0xF0.toByte(), 0x02, 0x00, 0x00, 0x00, 0x00, 0x01, 0x82.toByte(), 0x00),
        )
        assertNotNull(response)
        assertEquals(2, response!!.opCode)
        assertEquals(0, response.measurementType)
        assertEquals(0, response.status)
        assertFalse(response.more)
        assertArrayEquals(byteArrayOf(0x00, 0x01, 0x82.toByte(), 0x00), response.parameters)

        val error = PolarPmd.parseControlResponse(byteArrayOf(0xF0.toByte(), 0x02, 0x00, 0x0C))
        assertNotNull(error)
        assertEquals(12, error!!.status)
        assertEquals(0, error.parameters.size)
        assertNull(PolarPmd.parseControlResponse(byteArrayOf(0x01, 0x00, 0x00, 0x00)))
    }

    @Test
    fun detectsDeviceStopNotification() {
        assertTrue(PolarPmd.isDeviceStopNotification(byteArrayOf(0x01, 0x00)))
        assertFalse(PolarPmd.isDeviceStopNotification(byteArrayOf(0xF0.toByte(), 0x02)))
    }

    @Test
    fun parsesUncompressedEcgType0WithSigned24BitSamples() {
        val frame = byteArrayOf(
            0x00, // measurement type ECG
            0, 0, 0, 0, 0, 0, 0, 0, // timestamp
            0x00, // frame type 0, uncompressed
            0xE8.toByte(), 0x03, 0x00, // 1000
            0x18, 0xFC.toByte(), 0xFF.toByte(), // -1000
            0x20, 0x4E, 0x00, // 20000
        )
        val samples = PolarPmd.parseEcgFrame(frame)
        assertNotNull(samples)
        assertArrayEquals(intArrayOf(1000, -1000, 20000), samples)
    }

    @Test
    fun ignoresCompressedAndNonEcgFrames() {
        val compressed = byteArrayOf(0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0x80.toByte(), 0x01, 0x02, 0x03)
        assertNull(PolarPmd.parseEcgFrame(compressed))
        val accFrame = byteArrayOf(0x02, 0, 0, 0, 0, 0, 0, 0, 0, 0x00, 0x01, 0x02, 0x03)
        assertNull(PolarPmd.parseEcgFrame(accFrame))
        assertNull(PolarPmd.parseEcgFrame(byteArrayOf(0x00, 0x01)))
    }

    @Test
    fun choosesIndicationForControlPointAndNotificationForData() {
        // H10 PMD control point only supports indicate (0x20): must write 0x02 0x00.
        assertArrayEquals(
            byteArrayOf(0x02, 0x00),
            PolarPmd.chooseCccdValue(preferIndicate = true, properties = PolarPmd.PROPERTY_INDICATE),
        )
        // Control point advertising both notify and indicate still prefers indication.
        assertArrayEquals(
            byteArrayOf(0x02, 0x00),
            PolarPmd.chooseCccdValue(
                preferIndicate = true,
                properties = PolarPmd.PROPERTY_NOTIFY or PolarPmd.PROPERTY_INDICATE,
            ),
        )
        // HR / PMD data: notifications.
        assertArrayEquals(
            byteArrayOf(0x01, 0x00),
            PolarPmd.chooseCccdValue(preferIndicate = false, properties = PolarPmd.PROPERTY_NOTIFY),
        )
        // Indicate-only characteristic used without preference falls back to indication.
        assertArrayEquals(
            byteArrayOf(0x02, 0x00),
            PolarPmd.chooseCccdValue(preferIndicate = false, properties = PolarPmd.PROPERTY_INDICATE),
        )
        assertNull(PolarPmd.chooseCccdValue(preferIndicate = true, properties = 0x02))
    }
}
