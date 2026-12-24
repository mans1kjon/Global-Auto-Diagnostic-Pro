package com.example.data.local

import com.example.domain.model.CostTier
import com.example.domain.model.DiagnosticReport
import com.example.domain.model.DriveabilityVerdict
import com.example.domain.model.EngineType
import com.example.domain.model.FaultCause
import com.example.domain.model.GroundingSource
import com.example.domain.model.MarketValuationImpact
import com.example.domain.model.UrgencyLevel
import com.example.domain.model.VehicleInput
import org.json.JSONArray
import org.json.JSONObject

object DiagnosticJsonCodec {
    fun encodeReport(report: DiagnosticReport): String {
        val root = JSONObject()
        root.put("languageCode", report.languageCode)
        root.put("isValidVehicle", report.isValidVehicle)
        root.put("validationMessage", report.validationMessage ?: JSONObject.NULL)
        root.put("suggestedCorrection", report.suggestedCorrection ?: JSONObject.NULL)
        root.put("safetyWarning", report.safetyWarning ?: JSONObject.NULL)
        root.put("overallUrgency", report.overallUrgency.wireValue)
        root.put("driveabilityVerdict", report.driveabilityVerdict.wireValue)
        root.put("driveabilityReason", report.driveabilityReason)
        root.put("systemSummary", report.systemSummary)
        root.put("searchRenderedHtml", report.searchRenderedHtml ?: JSONObject.NULL)

        val vehicleObj = JSONObject().apply {
            put("make", report.vehicle.make)
            put("model", report.vehicle.model)
            put("year", report.vehicle.year)
            put("engineType", report.vehicle.engineType.wireValue)
            put("displacement", report.vehicle.displacement)
            put("obdCode", report.vehicle.obdCode)
            put("symptoms", report.vehicle.symptoms)
        }
        root.put("vehicle", vehicleObj)

        val causesArr = JSONArray()
        report.causes.take(3).forEach { cause ->
            val obj = JSONObject().apply {
                put("title", cause.title)
                put("probabilityPercent", cause.probabilityPercent)
                put("urgency", cause.urgency.wireValue)
                put("technicalExplanation", cause.technicalExplanation)
                put("inspectionSteps", JSONArray(cause.inspectionSteps))
                put("technicalSpecs", JSONArray(cause.technicalSpecs))
                put("partsList", JSONArray(cause.partsList))
                put("costTier", cause.costTier.wireValue)
                put("youtubeQuery", cause.youtubeQuery)
            }
            causesArr.put(obj)
        }
        root.put("causes", causesArr)

        val sourcesArr = JSONArray()
        report.groundingSources.forEach { src ->
            sourcesArr.put(JSONObject().apply {
                put("title", src.title)
                put("uri", src.uri)
            })
        }
        root.put("groundingSources", sourcesArr)

        if (report.marketImpact != null) {
            root.put("marketImpact", encodeMarketImpact(report.marketImpact))
        } else {
            root.put("marketImpact", JSONObject.NULL)
        }

        return root.toString()
    }

    fun encodeMarketImpact(impact: MarketValuationImpact): JSONObject =
        JSONObject().apply {
            put("depreciationPercentMin", impact.depreciationPercentMin)
            put("depreciationPercentMax", impact.depreciationPercentMax)
            put("severityLabel", impact.severityLabel)
            put("negotiationSummary", impact.negotiationSummary)
        }

    fun decodeReport(id: Long, timestamp: Long, jsonString: String): DiagnosticReport {
        val root = JSONObject(jsonString)
        val vObj = root.optJSONObject("vehicle") ?: JSONObject()
        val vehicle = VehicleInput(
            make = vObj.optString("make", ""),
            model = vObj.optString("model", ""),
            year = vObj.optString("year", ""),
            engineType = EngineType.fromWire(vObj.optString("engineType")),
            displacement = vObj.optString("displacement", ""),
            obdCode = vObj.optString("obdCode", ""),
            symptoms = vObj.optString("symptoms", "")
        )

        val causesArr = root.optJSONArray("causes") ?: JSONArray()
        val causes = (0 until causesArr.length()).map { idx ->
            val obj = causesArr.getJSONObject(idx)
            FaultCause(
                title = obj.optString("title", ""),
                probabilityPercent = obj.optInt("probabilityPercent", 50).coerceIn(1, 100),
                urgency = UrgencyLevel.fromWire(obj.optString("urgency")),
                technicalExplanation = obj.optString("technicalExplanation", ""),
                inspectionSteps = jsonArrayToList(obj.optJSONArray("inspectionSteps")),
                technicalSpecs = jsonArrayToList(obj.optJSONArray("technicalSpecs")),
                partsList = jsonArrayToList(obj.optJSONArray("partsList")),
                costTier = CostTier.fromWire(obj.optString("costTier")),
                youtubeQuery = obj.optString("youtubeQuery", "")
            )
        }

        val sourcesArr = root.optJSONArray("groundingSources") ?: JSONArray()
        val sources = (0 until sourcesArr.length()).mapNotNull { idx ->
            val obj = sourcesArr.optJSONObject(idx) ?: return@mapNotNull null
            val uri = obj.optString("uri", "")
            if (uri.isBlank()) null else GroundingSource(
                title = obj.optString("title", uri),
                uri = uri
            )
        }

        val marketObj = root.optJSONObject("marketImpact")
        val marketImpact = marketObj?.let {
            MarketValuationImpact(
                depreciationPercentMin = it.optInt("depreciationPercentMin", 0),
                depreciationPercentMax = it.optInt("depreciationPercentMax", 0),
                severityLabel = it.optString("severityLabel", ""),
                negotiationSummary = it.optString("negotiationSummary", "")
            )
        }

        return DiagnosticReport(
            id = id,
            timestamp = timestamp,
            languageCode = root.optString("languageCode", "ru"),
            vehicle = vehicle,
            isValidVehicle = root.optBoolean("isValidVehicle", true),
            validationMessage = root.optNullableString("validationMessage"),
            suggestedCorrection = root.optNullableString("suggestedCorrection"),
            safetyWarning = root.optNullableString("safetyWarning"),
            overallUrgency = UrgencyLevel.fromWire(root.optString("overallUrgency")),
            driveabilityVerdict = DriveabilityVerdict.fromWire(root.optString("driveabilityVerdict")),
            driveabilityReason = root.optString("driveabilityReason", ""),
            systemSummary = root.optString("systemSummary", ""),
            causes = causes,
            groundingSources = sources,
            searchRenderedHtml = root.optNullableString("searchRenderedHtml"),
            marketImpact = marketImpact
        )
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            arr.optString(i).takeIf { it.isNotBlank() }
        }
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key, "")
        return value.takeIf { it.isNotBlank() && it != "null" }
    }
}
