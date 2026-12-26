package com.example.data.obd

data class ObdPidSnapshot(
    val rpm: Int? = null,
    val speedKph: Int? = null,
    val coolantCelsius: Int? = null,
    val engineLoadPercent: Double? = null,
    val controlModuleVoltage: Double? = null,
    val oxygenSensors: List<OxygenSensorReading> = emptyList()
)

data class ObdConnectionState(
    val connected: Boolean = false,
    val adapterName: String? = null,
    val status: String = "Disconnected",
    val telemetry: ObdPidSnapshot = ObdPidSnapshot(),
    val troubleCodes: List<String> = emptyList()
)

sealed class ObdResult<out T> {
    data class Success<T>(val value: T) : ObdResult<T>()
    data class Failure(val message: String, val cause: Throwable? = null) : ObdResult<Nothing>()
}

data class ReadinessStatus(
    val milOn: Boolean,
    val storedDtcCount: Int,
    val rawBytes: String,
    val sparkSupportedMask: Int,
    val sparkIncompleteMask: Int,
    val compressionSupportedMask: Int,
    val compressionIncompleteMask: Int
)

data class OxygenSensorReading(
    val sensor: String,
    val voltageVolts: Double?,
    val shortTermFuelTrimPercent: Double?
)

data class ObdDiagnosticSession(
    val id: String,
    val startedAt: Long,
    val adapterName: String,
    val telemetry: ObdPidSnapshot,
    val troubleCodes: List<String>,
    val readiness: ReadinessStatus?,
    val freezeFrameRpm: Int?,
    val freezeFrameCoolantC: Int?
)
