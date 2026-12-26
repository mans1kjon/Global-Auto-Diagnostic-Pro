package com.example.data.obd

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.UUID

/**
 * Bluetooth Classic SPP client for paired ELM327 adapters.
 * BLE adapters require a separate GATT transport and are intentionally not
 * reported as supported by this RFCOMM implementation.
 */
class Elm327Client {
    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    private var socket: BluetoothSocket? = null
    private var reader: BufferedReader? = null
    private var output: OutputStream? = null

    val isConnected: Boolean get() = socket?.isConnected == true

    suspend fun connect(device: BluetoothDevice): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            close()
            val newSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            newSocket.connect()
            socket = newSocket
            reader = BufferedReader(InputStreamReader(newSocket.inputStream))
            output = newSocket.outputStream
            listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0").forEach { command ->
                command(command, 3000)
            }
            val protocol = command("0100", 5000)
            check(protocol.contains("41") || protocol.contains("SEARCHING") || protocol.contains("OK")) {
                "ECU did not respond to OBD-II protocol query"
            }
        }
    }

    suspend fun command(command: String, timeoutMs: Long = 2500): String = withContext(Dispatchers.IO) {
        val out = output ?: error("ELM327 is not connected")
        val input = reader ?: error("ELM327 is not connected")
        require(command.matches(Regex("[A-Za-z0-9 ]{1,16}"))) { "Invalid ELM327 command" }
        out.write((command.trim() + "\r").toByteArray(Charsets.US_ASCII))
        out.flush()
        val result = StringBuilder()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (input.ready()) {
                val ch = input.read()
                if (ch == -1 || ch.toChar() == '>') break
                result.append(ch.toChar())
            } else {
                Thread.sleep(25)
            }
        }
        result.toString().trim()
    }

    suspend fun readTelemetry(): ObdPidSnapshot {
        val rpm = command("010C").let(Elm327Parser::parseRpm)
        val speed = command("010D").let(Elm327Parser::parseSpeed)
        val coolant = command("0105").let(Elm327Parser::parseCoolant)
        val load = command("0104").let(Elm327Parser::parseEngineLoad)
        val voltage = command("0142").let(Elm327Parser::parseVoltage)
        val oxygen = (0x14..0x1B).mapNotNull { pid ->
            val response = command("01%02X".format(pid), 2500)
            Elm327Parser.parseOxygenSensor(response, "Bank ${if (pid <= 0x17) 1 else 2} Sensor ${(pid - 0x14) % 4 + 1}")
        }
        return ObdPidSnapshot(rpm, speed, coolant, load, voltage, oxygen)
    }

    suspend fun readTroubleCodes(): List<String> =
        Elm327Parser.parseTroubleCodes(command("03", 5000))

    suspend fun readReadiness(): ReadinessStatus? =
        Elm327Parser.parseReadiness(command("0101", 5000))

    suspend fun readFreezeFrameRpm(): Int? =
        Elm327Parser.parseFreezeFrameRpm(command("020C", 5000))

    suspend fun readFreezeFrameCoolant(): Int? =
        Elm327Parser.parseFreezeFramePid(command("0205", 5000), 0x05)?.firstOrNull()?.minus(40)

    suspend fun clearTroubleCodes(): String = command("04", 5000)

    fun close() {
        runCatching { socket?.close() }
        socket = null
        reader = null
        output = null
    }
}
