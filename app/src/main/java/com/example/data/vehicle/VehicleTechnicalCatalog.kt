package com.example.data.vehicle

/**
 * Vehicle-specific technical reference record.
 * Only populate with OEM/service-manual verified values and retain provenance.
 * Empty fields mean unknown; callers must never substitute generic guesses.
 */
data class VehicleTechnicalRecord(
    val make: String,
    val model: String,
    val yearFrom: Int,
    val yearTo: Int,
    val engineCode: String,
    val displacementCc: Int?,
    val wiringDiagramSource: String?,
    val connectorPinouts: List<VerifiedPinout>,
    val torqueSpecs: List<VerifiedTorque>,
    val oilSpecification: String?,
    val oilCapacityLitres: Double?,
    val fuseRelayLayoutSource: String?,
    val serviceScheduleSource: String?,
    val troubleshootingProcedures: List<VerifiedProcedure>,
    val sourceTitle: String,
    val sourceUrl: String,
    val verifiedAtEpochMs: Long
)

data class VerifiedPinout(
    val connector: String,
    val pin: String,
    val function: String,
    val sourcePage: String
)

data class VerifiedTorque(
    val component: String,
    val valueNm: Double,
    val conditions: String,
    val sourcePage: String
)

data class VerifiedProcedure(
    val symptomOrCode: String,
    val steps: List<String>,
    val sourcePage: String
)

class VehicleTechnicalCatalog(records: List<VehicleTechnicalRecord> = emptyList()) {
    private val verifiedRecords = records.filter {
        it.make.isNotBlank() && it.model.isNotBlank() && it.engineCode.isNotBlank() &&
            it.sourceTitle.isNotBlank() && it.sourceUrl.startsWith("https://") &&
            it.verifiedAtEpochMs > 0L
    }

    fun find(make: String, model: String, year: Int, engineCode: String): VehicleTechnicalRecord? =
        verifiedRecords.firstOrNull {
            it.make.equals(make.trim(), true) &&
                it.model.equals(model.trim(), true) &&
                year in it.yearFrom..it.yearTo &&
                it.engineCode.equals(engineCode.trim(), true)
        }
}
