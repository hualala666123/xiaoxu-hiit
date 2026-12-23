package dev.bri.polarbear.ble

import dev.bri.polarbear.util.Loc

/**
 * Polar Measurement Data (PMD) protocol helpers for the H10 ECG stream.
 *
 * UUIDs and command layout follow Polar's public BLE SDK / "Polar Measurement Data" document:
 *  - Service      FB005C80-02E7-F387-1CAD-8ACD2D8DF0C8
 *  - Control point FB005C81-02E7-F387-1CAD-8ACD2D8DF0C8 (write + notify)
 *  - Data          FB005C82-02E7-F387-1CAD-8ACD2D8DF0C8 (notify)
 *
 * Control point commands: 1 = get measurement settings, 2 = request measurement start,
 * 3 = request measurement stop. A response notification starts with 0xF0 followed by
 * [opCode, measurementType, status, more, parameters...].
 *
 * ECG data frames: [0] measurement type (bit mask 0x3F, ECG = 0), [1..8] timestamp (ns since
 * 2000-01-01, little endian), [9] frame type (bit 7 = compressed, bits 0..6 = type),
 * [10..] payload. ECG type 0 is a sequence of 24-bit signed little-endian microvolt samples.
 */
object PolarPmd {
    const val MEASUREMENT_ECG = 0

    const val CMD_GET_SETTINGS = 1
    const val CMD_START = 2
    const val CMD_STOP = 3

    const val RESPONSE_CODE = 0xF0
    const val SERVICE_TO_CLIENT_STOPPED = 0x01

    const val SETTING_SAMPLE_RATE = 0
    const val SETTING_RESOLUTION = 1
    const val SETTING_RANGE = 2
    const val SETTING_CHANNELS = 4
    const val SETTING_FACTOR = 5

    const val PROPERTY_NOTIFY = 0x10
    const val PROPERTY_INDICATE = 0x20

    /**
     * Settings used when the device does not answer the settings query in time. Only sample
     * rate and resolution are sent: the H10 rejects a start command that carries range or
     * channel entries it did not advertise (status 5, invalid parameter).
     */
    val DEFAULT_ECG_SETTINGS = EcgSettings(
        sampleRate = 130,
        resolution = 14,
        range = null,
        channels = null,
    )

    data class EcgSettings(
        val sampleRate: Int,
        val resolution: Int,
        /** Only serialized when the device advertised a range. */
        val range: Int? = null,
        /** Only serialized when the device advertised channel counts. */
        val channels: Int? = null,
    )

    data class ControlResponse(
        val opCode: Int,
        val measurementType: Int,
        val status: Int,
        val more: Boolean,
        val parameters: ByteArray,
    )

    fun getSettingsCommand(measurementType: Int = MEASUREMENT_ECG): ByteArray =
        byteArrayOf(CMD_GET_SETTINGS.toByte(), measurementType.toByte())

    /**
     * Picks the CCCD value for enabling updates on a characteristic. The H10 PMD Control Point
     * only supports indications; writing the notification value enables nothing and responses
     * never arrive. Other characteristics (HR, PMD Data) use notifications.
     *
     * @param preferIndicate true for the PMD Control Point.
     * @param properties BluetoothGattCharacteristic property bitmask (0x10 notify, 0x20 indicate).
     */
    fun chooseCccdValue(preferIndicate: Boolean, properties: Int): ByteArray? {
        val canNotify = properties and PROPERTY_NOTIFY != 0
        val canIndicate = properties and PROPERTY_INDICATE != 0
        return when {
            canIndicate && (preferIndicate || !canNotify) -> byteArrayOf(0x02, 0x00)
            canNotify -> byteArrayOf(0x01, 0x00)
            else -> null
        }
    }

    fun stopCommand(measurementType: Int = MEASUREMENT_ECG): ByteArray =
        byteArrayOf(CMD_STOP.toByte(), measurementType.toByte())

    /**
     * Start command: [0x02, firstByte, settings...] where firstByte = (recordingType << 7) |
     * measurementType; online recording uses recordingType 0.
     */
    fun startEcgCommand(settings: EcgSettings): ByteArray {
        val payload = serializeSettings(settings)
        val out = ByteArray(2 + payload.size)
        out[0] = CMD_START.toByte()
        out[1] = MEASUREMENT_ECG.toByte()
        payload.copyInto(out, 2)
        return out
    }

    /**
     * Serializes the selected settings as PMD TLV: [type, count=1, value little-endian...].
     * Range and channels are only written when the device advertised them in its settings
     * response; sending unadvertised entries makes the H10 reject the start command.
     */
    fun serializeSettings(settings: EcgSettings): ByteArray {
        val out = ArrayList<Byte>(24)
        fun putU16(type: Int, value: Int) {
            out.add(type.toByte())
            out.add(1)
            out.add((value and 0xFF).toByte())
            out.add((value shr 8 and 0xFF).toByte())
        }
        putU16(SETTING_SAMPLE_RATE, settings.sampleRate)
        putU16(SETTING_RESOLUTION, settings.resolution)
        settings.range?.let { putU16(SETTING_RANGE, it) }
        settings.channels?.let {
            out.add(SETTING_CHANNELS.toByte())
            out.add(1)
            out.add(it.coerceIn(0, 255).toByte())
        }
        return out.toByteArray()
    }

    /** Parses a PMD settings response payload into type -> available values. */
    fun parseSettings(data: ByteArray): Map<Int, List<Int>> {
        val result = LinkedHashMap<Int, List<Int>>()
        var offset = 0
        while (offset + 1 < data.size) {
            val type = data[offset++].toInt() and 0xFF
            val count = data[offset++].toInt() and 0xFF
            val size = settingFieldSize(type)
            if (size <= 0 || offset + count * size > data.size) break
            val values = ArrayList<Int>(count)
            repeat(count) {
                var v = 0
                for (i in 0 until size) {
                    v = v or ((data[offset + i].toInt() and 0xFF) shl (8 * i))
                }
                offset += size
                values.add(v)
            }
            result[type] = values
        }
        return result
    }

    private fun settingFieldSize(type: Int): Int = when (type) {
        SETTING_SAMPLE_RATE, SETTING_RESOLUTION, SETTING_RANGE -> 2
        3 -> 4
        SETTING_CHANNELS -> 1
        SETTING_FACTOR -> 4
        else -> 0
    }

    /**
     * Chooses ECG stream settings from the device's advertised values: highest sample rate and
     * resolution, plus range / channel count only when the device advertised them. Returns null
     * when no usable sample rate was advertised.
     */
    fun chooseEcgSettings(available: Map<Int, List<Int>>): EcgSettings? {
        val rates = available[SETTING_SAMPLE_RATE]?.filter { it > 0 }?.takeIf { it.isNotEmpty() } ?: return null
        val resolutions = available[SETTING_RESOLUTION]?.filter { it > 0 }?.takeIf { it.isNotEmpty() }
        val ranges = available[SETTING_RANGE]?.filter { it > 0 }?.takeIf { it.isNotEmpty() }
        val channels = available[SETTING_CHANNELS]?.filter { it > 0 }?.takeIf { it.isNotEmpty() }
        return EcgSettings(
            sampleRate = rates.max(),
            resolution = resolutions?.max() ?: DEFAULT_ECG_SETTINGS.resolution,
            range = ranges?.max(),
            channels = channels?.let { list -> if (list.contains(1)) 1 else list.first() },
        )
    }

    fun parseControlResponse(data: ByteArray): ControlResponse? {
        if (data.size < 4) return null
        if ((data[0].toInt() and 0xFF) != RESPONSE_CODE) return null
        val opCode = data[1].toInt() and 0xFF
        val measurementType = data[2].toInt() and 0xFF
        val status = data[3].toInt() and 0xFF
        val more = status == 0 && data.size > 4 && data[4].toInt() != 0
        val params = if (status == 0 && data.size > 5) data.copyOfRange(5, data.size) else ByteArray(0)
        return ControlResponse(opCode, measurementType, status, more, params)
    }

    /** True when this control point notification is "online measurement stopped" from the device. */
    fun isDeviceStopNotification(data: ByteArray): Boolean =
        data.isNotEmpty() && (data[0].toInt() and 0xFF) == SERVICE_TO_CLIENT_STOPPED

    /**
     * Parses an ECG data notification into microvolt samples. Returns null for other measurement
     * types, compressed frames (not used by ECG on H10) and unsupported frame types.
     */
    fun parseEcgFrame(data: ByteArray): IntArray? {
        if (data.size < 11) return null
        if ((data[0].toInt() and 0x3F) != MEASUREMENT_ECG) return null
        val frameByte = data[9].toInt() and 0xFF
        if (frameByte and 0x80 != 0) return null // compressed frame
        val frameType = frameByte and 0x7F
        val content = data.copyOfRange(10, data.size)
        return when (frameType) {
            0 -> parseType0(content)
            1 -> parseType1(content)
            else -> null
        }
    }

    private fun parseType0(content: ByteArray): IntArray? {
        if (content.isEmpty() || content.size % 3 != 0) return null
        val n = content.size / 3
        val out = IntArray(n)
        for (i in 0 until n) {
            val o = i * 3
            val raw = (content[o].toInt() and 0xFF) or
                ((content[o + 1].toInt() and 0xFF) shl 8) or
                ((content[o + 2].toInt() and 0xFF) shl 16)
            // sign-extend 24-bit
            out[i] = if (raw and 0x800000 != 0) raw or 0xFF000000.toInt() else raw
        }
        return out
    }

    private fun parseType1(content: ByteArray): IntArray? {
        if (content.isEmpty() || content.size % 3 != 0) return null
        val n = content.size / 3
        val out = IntArray(n)
        for (i in 0 until n) {
            val o = i * 3
            val raw = (content[o].toInt() and 0xFF) or ((content[o + 1].toInt() and 0x3F) shl 8)
            // 14-bit signed
            out[i] = if (raw and 0x2000 != 0) raw or 0xFFFFC000.toInt() else raw
        }
        return out
    }

    fun statusMessage(status: Int): String = when (status) {
        0 -> Loc.tr("成功")
        1 -> Loc.tr("设备不支持该命令")
        2 -> Loc.tr("设备不支持心电测量")
        3 -> Loc.tr("设备不支持该功能")
        4 -> Loc.tr("参数长度错误")
        5 -> Loc.tr("参数错误")
        6 -> Loc.tr("设备已处于该状态")
        7 -> Loc.tr("分辨率不支持")
        8 -> Loc.tr("采样率不支持")
        9 -> Loc.tr("量程不支持")
        10 -> Loc.tr("MTU 不足")
        11 -> Loc.tr("通道数不支持")
        12 -> Loc.tr("设备状态不允许")
        13 -> Loc.tr("设备正在充电")
        else -> Loc.tr("设备返回错误（{0}）", status)
    }
}
