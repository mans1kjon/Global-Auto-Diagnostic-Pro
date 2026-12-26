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
            .replace("\n", " ")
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

    fun parseReadiness(response: String): ReadinessStatus? {\n        val data = parsePid(response, 0x01) ?: return null\n        if (data.size < 4) return null\n        val a = data[0]\n        val b = data[1]\n        val c = data[2]\n        val d = data[3]\n        return ReadinessStatus(\n            milOn = (a and 0x80) != 0,\n            storedDtcCount = a and 0x7F,\n            rawBytes = data.take(4).joinToString(" ") { "%02X".format(it) },\n            sparkSupportedMask = b, sparkIncompleteMask = c,\n            compressionSupportedMask = c, compressionIncompleteMask = d\n        )\n    }\n\n    fun parseFreezeFramePid(response: String, pid: Int): List<Int>? {\n        val bytes = payloadBytes(response)\n        val marker = listOf(0x42, pid)\n        val index = bytes.windowed(2).indexOfFirst { it == marker }\n        if (index < 0) return null\n        return bytes.drop(index + 2)\n    }\n\n    fun parseFreezeFrameRpm(response: String): Int? {\n        val data = parseFreezeFramePid(response, 0x0C) ?: return null\n        if (data.size < 2) return null\n        return (data[0] * 256 + data[1]) / 4\n    }\n\n    fun parseTroubleCodes(response: String): List<String> {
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
