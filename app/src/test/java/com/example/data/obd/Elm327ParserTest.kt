package com.example.data.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Elm327ParserTest {
    @Test fun parsesRpm() {
        assertEquals(1726, Elm327Parser.parseRpm("41 0C 1A F8>"))
    }

    @Test fun parsesSpeed() {
        assertEquals(100, Elm327Parser.parseSpeed("7E8 03 41 0D 64>"))
    }

    @Test fun parsesCoolant() {
        assertEquals(90, Elm327Parser.parseCoolant("41 05 82>"))
    }

    @Test fun parsesLoad() {
        assertEquals(50.19607843137255, Elm327Parser.parseEngineLoad("41 04 80>")!!, 0.000001)
    }

    @Test fun parsesVoltage() {
        assertEquals(12.5, Elm327Parser.parseVoltage("41 42 30 D4>")!!, 0.000001)
    }

    @Test fun parsesTroubleCodes() {
        assertEquals(listOf("P0133", "P0301"), Elm327Parser.parseTroubleCodes("43 01 33 03 01"))
    }

    @Test fun parsesOxygenSensorVoltageAndTrim() {
        val sensor = Elm327Parser.parseOxygenSensor("41 14 80 80>", "O2 Sensor 1")
        assertEquals(0.64, sensor!!.voltageVolts!!, 0.000001)
        assertEquals(0.0, sensor.shortTermFuelTrimPercent!!, 0.000001)
    }

    @Test fun parsesFreezeFrameRpm() {
        assertEquals(1726, Elm327Parser.parseFreezeFrameRpm("42 0C 1A F8>"))
    }

    @Test fun returnsNullForMissingPid() {
        assertNull(Elm327Parser.parseRpm("NO DATA"))
    }
}
