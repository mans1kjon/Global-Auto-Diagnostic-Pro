package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.domain.model.AppLanguage
import com.example.domain.model.CostTier
import com.example.domain.model.DashboardScanResult
import com.example.domain.model.DiagnosticReport
import com.example.domain.model.DriveabilityVerdict
import com.example.domain.model.EngineType
import com.example.domain.model.FaultCause
import com.example.domain.model.GroundingSource
import com.example.domain.model.MarketValuationImpact
import com.example.domain.model.UrgencyLevel
import com.example.domain.model.VehicleInput
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "DiagnosticAiRepo"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class DiagnosticAiRepository {

    private val diagnosticSchema = Schema.obj(
        properties = mapOf(
            "isValidVehicle" to Schema.boolean(
                description = "True if the make, model, production year, and engine type could plausibly exist in real automotive history."
            ),
            "validationMessage" to Schema.string(
                description = "Polite explanation if isValidVehicle is false (e.g. BMW X5 started production in 1999, not 1990).",
                nullable = true
            ),
            "suggestedCorrection" to Schema.string(
                description = "Short corrected year/model hint if isValidVehicle is false.",
                nullable = true
            ),
            "safetyWarning" to Schema.string(
                description = "Urgent red-alert safety warning ONLY if symptoms threaten life or severe damage (overheating, brake failure, fuel leak smell, zero oil pressure, steering failure).",
                nullable = true
            ),
            "overallUrgency" to Schema.enumeration(
                values = listOf("LOW", "MEDIUM", "CRITICAL"),
                description = "Overall repair urgency."
            ),
            "driveabilityVerdict" to Schema.enumeration(
                values = listOf("CAN_DRIVE", "CAUTION_TO_SERVICE", "TOW_TRUCK_ONLY"),
                description = "Whether the driver can drive normally, drive carefully to a shop, or strictly needs a tow truck."
            ),
            "driveabilityReason" to Schema.string(
                description = "Concise explanation of the driveability verdict."
            ),
            "systemSummary" to Schema.string(
                description = "Concise summary of the affected vehicle system."
            ),
            "causes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Name of the probable fault or failed component."),
                        "probabilityPercent" to Schema.integer(description = "Estimated likelihood percentage from 1 to 100."),
                        "urgency" to Schema.enumeration(
                            values = listOf("LOW", "MEDIUM", "CRITICAL"),
                            description = "Urgency for this specific cause."
                        ),
                        "technicalExplanation" to Schema.string(
                            description = "Detailed technical explanation connecting the fault mechanism to the user's symptoms and OBD code."
                        ),
                        "inspectionSteps" to Schema.array(
                            items = Schema.string(),
                            description = "Step-by-step manual inspection checks for a mechanic or owner."
                        ),
                        "technicalSpecs" to Schema.array(
                            items = Schema.string(),
                            description = "Reference technical norms: operating pressures, voltages, resistances, clearances, temperatures."
                        ),
                        "partsList" to Schema.array(
                            items = Schema.string(),
                            description = "Specific replacement parts, seals, sensors, or consumables likely needed."
                        ),
                        "costTier" to Schema.enumeration(
                            values = listOf("BUDGET", "MODERATE", "EXPENSIVE"),
                            description = "Relative repair cost tier without fixed currency."
                        ),
                        "youtubeQuery" to Schema.string(
                            description = "Focused YouTube repair tutorial search query including vehicle make, model, year, and fault."
                        )
                    )
                ),
                description = "Maximum 3 most probable causes ordered from highest to lowest probability."
            )
        ),
        optionalProperties = listOf("validationMessage", "suggestedCorrection", "safetyWarning")
    )

    private val dashboardScanSchema = Schema.obj(
        properties = mapOf(
            "detectedIndicators" to Schema.array(
                items = Schema.string(),
                description = "Short names of every illuminated dashboard warning light or symbol seen in the image."
            ),
            "appendedSymptomsText" to Schema.string(
                description = "Concise technical summary of the illuminated dashboard warning lights ready to append to vehicle symptoms."
            )
        )
    )

    private val voiceParseSchema = Schema.obj(
        properties = mapOf(
            "make" to Schema.string(description = "Vehicle brand/make if mentioned, else empty string."),
            "model" to Schema.string(description = "Vehicle model if mentioned, else empty string."),
            "year" to Schema.string(description = "4-digit model year if mentioned, else empty string."),
            "engineType" to Schema.enumeration(
                values = listOf("PETROL", "DIESEL", "HYBRID", "ELECTRIC", "LPG"),
                description = "Engine fuel/powertrain type."
            ),
            "displacement" to Schema.string(description = "Engine displacement (e.g. 2.5L) if mentioned, else empty string."),
            "obdCode" to Schema.string(description = "OBD-II trouble code (e.g. P0300) if mentioned, else empty string."),
            "symptoms" to Schema.string(description = "All described symptoms and complaints.")
        )
    )

    private val marketImpactSchema = Schema.obj(
        properties = mapOf(
            "depreciationPercentMin" to Schema.integer(description = "Minimum estimated market price reduction percent (integer, e.g. 5)."),
            "depreciationPercentMax" to Schema.integer(description = "Maximum estimated market price reduction percent (integer, e.g. 12)."),
            "severityLabel" to Schema.string(description = "Short severity tag in the requested language."),
            "negotiationSummary" to Schema.string(description = "Concise buyer/seller negotiation justification explaining the price drop.")
        )
    )

    private val primaryGroundedDiagnosticModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = diagnosticSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            },
            tools = listOf(Tool.googleSearch())
        )
    }

    private val primaryDiagnosticModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = diagnosticSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackDiagnosticModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = diagnosticSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val primaryVisionModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = dashboardScanSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackVisionModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = dashboardScanSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val primaryVoiceParseModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = voiceParseSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val fallbackVoiceParseModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = voiceParseSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val primaryMarketModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = marketImpactSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackMarketModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = marketImpactSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private data class StreamedResult(
        val jsonText: String,
        val sources: List<GroundingSource>,
        val searchRenderedHtml: String?
    )

    private suspend fun streamModelResponse(
        model: GenerativeModel,
        promptText: String
    ): StreamedResult {
        val buffer = StringBuilder()
        val sources = linkedMapOf<String, GroundingSource>()
        var renderedHtml: String? = null

        model.generateContentStream(promptText).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
            val grounding = chunk.candidates.firstOrNull()?.groundingMetadata
            if (grounding != null) {
                grounding.searchEntryPoint?.renderedContent?.takeIf { it.isNotBlank() }?.let {
                    renderedHtml = it
                }
                grounding.groundingChunks.forEach { gChunk ->
                    val web = gChunk.web
                    val uri = web?.uri
                    if (!uri.isNullOrBlank()) {
                        sources[uri] = GroundingSource(
                            title = web.title?.takeIf { it.isNotBlank() } ?: uri,
                            uri = uri
                        )
                    }
                }
            }
        }
        return StreamedResult(
            jsonText = buffer.toString(),
            sources = sources.values.toList(),
            searchRenderedHtml = renderedHtml
        )
    }

    suspend fun analyzeVehicle(
        input: VehicleInput,
        language: AppLanguage
    ): DiagnosticReport {
        val prompt = buildString {
            appendLine("You are an elite Master Automotive Diagnostician in CYBER SERVICE STATION.")
            appendLine("Respond strictly in ${language.aiLanguageName} (${language.code}). Every human-readable field must be in ${language.aiLanguageName}.")
            appendLine()
            appendLine("VEHICLE INPUT:")
            appendLine("- Make: ${input.make.trim()}")
            appendLine("- Model: ${input.model.trim()}")
            appendLine("- Year: ${input.year.trim()}")
            appendLine("- Engine Type: ${input.engineType.wireValue}")
            appendLine("- Displacement: ${input.displacement.trim().ifBlank { "Not specified" }}")
            appendLine("- OBD-II Code: ${input.obdCode.trim().uppercase().ifBlank { "None provided" }}")
            appendLine("- Symptoms: ${input.symptoms.trim()}")
            appendLine()
            appendLine("INSTRUCTIONS:")
            appendLine("1. VEHICLE LOGIC VALIDATION: Verify whether this make, model, production year, and powertrain plausibly existed in reality (e.g., BMW X5 started production in 1999 so 1990 is invalid; Tesla Model 3 started in 2017; diesel/EV mismatches for classic models). If impossible/invalid, set isValidVehicle=false, provide a polite validationMessage and suggestedCorrection in ${language.aiLanguageName}, set causes=[], and skip diagnosing.")
            appendLine("2. DEEP DIAGNOSTICS: If valid, verify OEM architecture, common TSBs, and exact working norms (pressures in bar/psi, voltages in V, resistances in Ohm, clearances in mm, temperatures in C).")
            appendLine("3. CAUSES: Return up to 3 most probable causes ordered by probabilityPercent descending.")
            appendLine("4. SAFETY & URGENCY: Populate safetyWarning ONLY if there is an immediate safety hazard (overheating, brake loss, fuel leak smell, zero oil pressure, steering/airbag failure). Set overallUrgency to CRITICAL when safetyWarning is present or major mechanical failure is imminent.")
            appendLine("5. DRIVEABILITY: Set driveabilityVerdict to CAN_DRIVE, CAUTION_TO_SERVICE, or TOW_TRUCK_ONLY with a clear driveabilityReason.")
            appendLine("6. MULTI-CODE CORRELATION: The symptoms field may contain several DTC codes and measured OBD-II live values. Analyze all codes together, identify shared power/ground/air/fuel causes, rank tests before parts replacement, and never diagnose a sensor from its code alone.")
            appendLine("7. LIVE DATA: If RPM, coolant, voltage, load, oxygen sensor voltage or fuel trims are supplied in symptoms, compare them with plausible operating conditions. Distinguish unavailable PIDs from normal values. State when measurements are needed at idle, warm engine, or under load.")
            appendLine("8. PARTS REPLACEMENT: Give a test-first sequence (wiring, connector, fuse, supply/ground, signal, related components) before recommending a new component.")
            appendLine("9. COST TIER & YOUTUBE: Set costTier (BUDGET, MODERATE, EXPENSIVE) without currency symbols, and craft a sharp youtubeQuery including year, make, model, and fault component.")
        }

        val streamed = try {
            runWithFallback(primaryGroundedDiagnosticModel, fallbackDiagnosticModel) { model ->
                streamModelResponse(model, prompt)
            }
        } catch (e: ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("400" in msg && ("tool" in msg || "search" in msg || "schema" in msg || "mime" in msg)) {
                Log.w(TAG, "Grounded + schema call rejected; retrying structured diagnostic without search tool", e)
                runWithFallback(primaryDiagnosticModel, fallbackDiagnosticModel) { model ->
                    streamModelResponse(model, prompt)
                }
            } else {
                throw e
            }
        }

        if (streamed.jsonText.isBlank()) {
            throw IllegalStateException("AI model returned an empty diagnostic payload.")
        }

        val root = JSONObject(streamed.jsonText)
        val isValidVehicle = root.optBoolean("isValidVehicle", true)
        val validationMessage = root.optNullableString("validationMessage")
        val suggestedCorrection = root.optNullableString("suggestedCorrection")
        val safetyWarning = root.optNullableString("safetyWarning")
        val overallUrgency = UrgencyLevel.fromWire(root.optString("overallUrgency"))
        val driveabilityVerdict = DriveabilityVerdict.fromWire(root.optString("driveabilityVerdict"))
        val driveabilityReason = root.optString("driveabilityReason", "")
        val systemSummary = root.optString("systemSummary", "")

        val causesArr = root.optJSONArray("causes") ?: JSONArray()
        val causes = (0 until causesArr.length().coerceAtMost(3)).map { idx ->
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
                youtubeQuery = obj.optString("youtubeQuery", "${input.year} ${input.make} ${input.model} repair")
            )
        }

        return DiagnosticReport(
            timestamp = System.currentTimeMillis(),
            languageCode = language.code,
            vehicle = input,
            isValidVehicle = isValidVehicle,
            validationMessage = validationMessage,
            suggestedCorrection = suggestedCorrection,
            safetyWarning = safetyWarning,
            overallUrgency = if (isValidVehicle) overallUrgency else UrgencyLevel.MEDIUM,
            driveabilityVerdict = driveabilityVerdict,
            driveabilityReason = driveabilityReason,
            systemSummary = systemSummary,
            causes = if (isValidVehicle) causes else emptyList(),
            groundingSources = streamed.sources,
            searchRenderedHtml = streamed.searchRenderedHtml
        )
    }

    suspend fun scanDashboardPhoto(
        bitmap: Bitmap,
        language: AppLanguage
    ): DashboardScanResult {
        val prompt = content {
            image(bitmap)
            text(
                """
                Inspect this vehicle instrument cluster / dashboard photo carefully.
                Identify every illuminated warning light or indicator symbol (e.g., Check Engine, Oil Pressure, ABS, Battery/Alternator, Coolant Temp, Airbag/SRS, TPMS, Glow Plug, Traction Control, Brake Warning).
                Write all indicator names and the appendedSymptomsText strictly in ${language.aiLanguageName}.
                If no warning lights are visible or the photo is unclear, state that clearly in appendedSymptomsText.
                Separate clearly recognized symbols from uncertain interpretations. Never infer a fault code, failed component, wiring damage, spark plug condition, or part number unless it is legible and directly visible. Mention blur, glare, cropping, and low resolution as limitations. State what is actually visible and what cannot be reliably determined from this image.
                """.trimIndent()
            )
        }

        val jsonText = runWithFallback(primaryVisionModel, fallbackVisionModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("AI model returned empty dashboard scan output.")
        }

        val root = JSONObject(jsonText)
        return DashboardScanResult(
            detectedIndicators = jsonArrayToList(root.optJSONArray("detectedIndicators")),
            appendedSymptomsText = root.optString("appendedSymptomsText", "")
        )
    }

    suspend fun parseVoiceCommand(
        transcript: String,
        language: AppLanguage
    ): VehicleInput {
        val prompt = """
            Extract structured vehicle diagnostic form fields from this dictated user statement:
            "$transcript"

            Rules:
            - Normalize brand and model names cleanly (e.g., "Тойота Камри" -> make "Toyota", model "Camry", or keep standard automotive spelling).
            - Put 4-digit year in year (or "" if omitted).
            - Map powertrain to PETROL, DIESEL, HYBRID, ELECTRIC, or LPG (default PETROL if unspecified).
            - Put displacement like "2.5L" in displacement (or "" if omitted).
            - Put normalized uppercase OBD-II fault code like "P0300" in obdCode (or "" if omitted).
            - Write symptoms cleanly in ${language.aiLanguageName}.
        """.trimIndent()

        val jsonText = runWithFallback(primaryVoiceParseModel, fallbackVoiceParseModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("AI model returned empty voice parse output.")
        }

        val root = JSONObject(jsonText)
        return VehicleInput(
            make = root.optString("make", ""),
            model = root.optString("model", ""),
            year = root.optString("year", ""),
            engineType = EngineType.fromWire(root.optString("engineType")),
            displacement = root.optString("displacement", ""),
            obdCode = root.optString("obdCode", "").uppercase(),
            symptoms = root.optString("symptoms", "")
        )
    }

    suspend fun estimateMarketImpact(
        report: DiagnosticReport,
        language: AppLanguage
    ): MarketValuationImpact {
        val causesSummary = report.causes.joinToString("\n") { c ->
            "- ${c.title} (${c.probabilityPercent}%, urgency=${c.urgency.wireValue}, cost=${c.costTier.wireValue})"
        }
        val prompt = """
            You are an automotive appraiser advising a used car buyer or seller.
            Respond strictly in ${language.aiLanguageName}.
            Calculate how much the diagnosed faults reduce the fair market resale price of this vehicle in percentage terms (e.g., 5% to 12%).

            Vehicle: ${report.vehicle.year} ${report.vehicle.make} ${report.vehicle.model} (${report.vehicle.engineType.wireValue} ${report.vehicle.displacement})
            OBD-II Code: ${report.vehicle.obdCode.ifBlank { "None" }}
            Overall Urgency: ${report.overallUrgency.wireValue}
            System Summary: ${report.systemSummary}
            Probable Causes:
            $causesSummary

            Provide:
            - depreciationPercentMin (integer)
            - depreciationPercentMax (integer >= min)
            - severityLabel (short label in ${language.aiLanguageName})
            - negotiationSummary (practical 2-3 sentence bargaining justification in ${language.aiLanguageName})
        """.trimIndent()

        val jsonText = runWithFallback(primaryMarketModel, fallbackMarketModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("AI model returned empty market valuation output.")
        }

        val root = JSONObject(jsonText)
        val min = root.optInt("depreciationPercentMin", 5).coerceIn(0, 90)
        val max = root.optInt("depreciationPercentMax", min + 5).coerceIn(min, 95)
        return MarketValuationImpact(
            depreciationPercentMin = min,
            depreciationPercentMax = max,
            severityLabel = root.optString("severityLabel", ""),
            negotiationSummary = root.optString("negotiationSummary", "")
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
