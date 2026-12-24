package com.example.domain.model

enum class EngineType(val wireValue: String) {
    PETROL("PETROL"),
    DIESEL("DIESEL"),
    HYBRID("HYBRID"),
    ELECTRIC("ELECTRIC"),
    LPG("LPG");

    companion object {
        fun fromWire(value: String?): EngineType =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: PETROL
    }
}

enum class UrgencyLevel(val wireValue: String) {
    LOW("LOW"),
    MEDIUM("MEDIUM"),
    CRITICAL("CRITICAL");

    companion object {
        fun fromWire(value: String?): UrgencyLevel =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: MEDIUM
    }
}

enum class DriveabilityVerdict(val wireValue: String) {
    CAN_DRIVE("CAN_DRIVE"),
    CAUTION_TO_SERVICE("CAUTION_TO_SERVICE"),
    TOW_TRUCK_ONLY("TOW_TRUCK_ONLY");

    companion object {
        fun fromWire(value: String?): DriveabilityVerdict =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) }
                ?: CAUTION_TO_SERVICE
    }
}

enum class CostTier(val wireValue: String) {
    BUDGET("BUDGET"),
    MODERATE("MODERATE"),
    EXPENSIVE("EXPENSIVE");

    companion object {
        fun fromWire(value: String?): CostTier =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: MODERATE
    }
}

data class VehicleInput(
    val make: String = "",
    val model: String = "",
    val year: String = "",
    val engineType: EngineType = EngineType.PETROL,
    val displacement: String = "",
    val obdCode: String = "",
    val symptoms: String = ""
)

data class FaultCause(
    val title: String,
    val probabilityPercent: Int,
    val urgency: UrgencyLevel,
    val technicalExplanation: String,
    val inspectionSteps: List<String>,
    val technicalSpecs: List<String>,
    val partsList: List<String>,
    val costTier: CostTier,
    val youtubeQuery: String
)

data class MarketValuationImpact(
    val depreciationPercentMin: Int,
    val depreciationPercentMax: Int,
    val severityLabel: String,
    val negotiationSummary: String
)

data class GroundingSource(
    val title: String,
    val uri: String
)

data class DiagnosticReport(
    val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val languageCode: String,
    val vehicle: VehicleInput,
    val isValidVehicle: Boolean,
    val validationMessage: String? = null,
    val suggestedCorrection: String? = null,
    val safetyWarning: String? = null,
    val overallUrgency: UrgencyLevel = UrgencyLevel.MEDIUM,
    val driveabilityVerdict: DriveabilityVerdict = DriveabilityVerdict.CAUTION_TO_SERVICE,
    val driveabilityReason: String = "",
    val systemSummary: String = "",
    val causes: List<FaultCause> = emptyList(),
    val groundingSources: List<GroundingSource> = emptyList(),
    val searchRenderedHtml: String? = null,
    val marketImpact: MarketValuationImpact? = null
) {
    val isRedAlert: Boolean
        get() = isValidVehicle && (
            overallUrgency == UrgencyLevel.CRITICAL ||
                !safetyWarning.isNullOrBlank() ||
                driveabilityVerdict == DriveabilityVerdict.TOW_TRUCK_ONLY
            )
}

data class DashboardScanResult(
    val detectedIndicators: List<String>,
    val appendedSymptomsText: String
)
