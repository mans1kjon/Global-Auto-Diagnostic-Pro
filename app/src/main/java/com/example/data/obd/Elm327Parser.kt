package com.example.data.obd

/**
 * Parser for ELM327 text responses. Handles echoed commands, prompts, headers,
 * whitespace and CAN response prefixes without assuming a single ECU frame.
 */
object Elm327Parser {
    fun payloadBytes(response: String): List<Int> {
        val cleaned = response
            .replace(">", " ")
            .replace("\r", " ")
            .replace('\n', ' ')
            .uppercase()
        val tokens = cleaned.split(Regex("\\s+"))
            .filter { it.matches(Regex("[0-9A-F]{2}")) }
        return tokens.mapNotNull { it.toIntOrNull(16) }
    }

    fun parsePid(response: String, pid: Int): List<Int>? {
        val bytes = payloadBytes(response)
        val marker = listOf(0x41, pid)
        val index = bytes.windowed(2).indexOfFirst { it == marker }
        if (index < 0) return null
        return bytes.drop(index + 2)
    }

    fun parseRpm(response: String): Int? {
        val data = parsePid(response, 0x0C) ?: return null
        if (data.size < 2) return null
        return ((data[0] * 256) + data[1]) / 4
    }

    fun parseSpeed(response: String): Int? =
        parsePid(response, 0x0D)?.firstOrNull()

    fun parseCoolant(response: String): Int? =
        parsePid(response, 0x05)?.firstOrNull()?.minus(40)

    fun parseEngineLoad(response: String): Double? =
        parsePid(response, 0x04)?.firstOrNull()?.let { it * 100.0 / 255.0 }

    fun parseVoltage(response: String): Double? {
        val bytes = payloadBytes(response)
        val index = bytes.indexOf(0x41)
        if (index < 0 || index + 3 >= bytes.size || bytes[index + 1] != 0x42) return null
        val raw = bytes[index + 2] * 256 + bytes[index + 3]
        return raw / 1000.0
    }

    fun parseOxygenSensor(response: String, sensor: String): OxygenSensorReading? {
        val pid = responsePid(response) ?: return null
        if (pid !in 0x14..0x1B) return null
        val data = parsePid(response, pid) ?: return null
        if (data.size < 2) return null
        return OxygenSensorReading(
            sensor = sensor,
            voltageVolts = data[0] / 200.0,
            shortTermFuelTrimPercent = data[1] * 100.0 / 128.0 - 100.0
        )
    }

    private fun responsePid(response: String): Int? {
        val bytes = payloadBytes(response)
        val marker = bytes.indexOf(0x41)
        return bytes.getOrNull(marker + 1)
    }

    fun parseReadiness(response: String): ReadinessStatus? {
        val data = parsePid(response, 0x01) ?: return null
        if (data.size < 4) return null
        val a = data[0]
        val b = data[1]
        val c = data[2]
        val d = data[3]
        return ReadinessStatus(
            milOn = (a and 0x80) != 0,
            storedDtcCount = a and 0x7F,
            rawBytes = data.take(4).joinToString(" ") { "%02X".format(it) },
            sparkSupportedMask = b, sparkIncompleteMask = c,
            compressionSupportedMask = c, compressionIncompleteMask = d
        )
    }

    fun parseFreezeFramePid(response: String, pid: Int): List<Int>? {
        val bytes = payloadBytes(response)
        val marker = listOf(0x42, pid)
        val index = bytes.windowed(2).indexOfFirst { it == marker }
        if (index < 0) return null
        return bytes.drop(index + 2)
    }

    fun parseFreezeFrameRpm(response: String): Int? {
        val data = parseFreezeFramePid(response, 0x0C) ?: return null
        if (data.size < 2) return null
        return (data[0] * 256 + data[1]) / 4
    }

    fun parseTroubleCodes(response: String): List<String> {
        val bytes = payloadBytes(response)
        val index = bytes.indexOf(0x43)
        if (index < 0) return emptyList()
        val data = bytes.drop(index + 1)
        return data.chunked(2).filter { it.size == 2 && (it[0] != 0 || it[1] != 0) }.map { pair ->
            val first = pair[0]
            val type = when ((first and 0xC0) shr 6) { 0 -> 'P'; 1 -> 'C'; 2 -> 'B'; else -> 'U' }
            val digit = (first and 0x30) shr 4
            val chars = "0123456789ABCDEF"
            "$type$digit${chars[first and 0x0F]}${chars[pair[1] shr 4]}${chars[pair[1] and 0x0F]}"
        }
    }
}
