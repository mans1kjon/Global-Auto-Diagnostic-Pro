package com.example.data.obd

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stores recent OBD snapshots locally on-device. No vehicle data is uploaded.
 */
class ObdSessionRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("obd_sessions", Context.MODE_PRIVATE)

    fun save(session: ObdDiagnosticSession) {
        val all = JSONArray(prefs.getString("sessions", "[]") ?: "[]")
        val item = JSONObject().apply {
            put("id", session.id)
            put("startedAt", session.startedAt)
            put("adapterName", session.adapterName)
            put("rpm", session.telemetry.rpm ?: JSONObject.NULL)
            put("speedKph", session.telemetry.speedKph ?: JSONObject.NULL)
            put("coolantCelsius", session.telemetry.coolantCelsius ?: JSONObject.NULL)
            put("engineLoadPercent", session.telemetry.engineLoadPercent ?: JSONObject.NULL)
            put("controlModuleVoltage", session.telemetry.controlModuleVoltage ?: JSONObject.NULL)
            put("dtcs", JSONArray(session.troubleCodes))
            put("oxygen", JSONArray().apply {
                session.telemetry.oxygenSensors.forEach { sensor ->
                    put(JSONObject().put("sensor", sensor.sensor)
                        .put("voltage", sensor.voltageVolts ?: JSONObject.NULL)
                        .put("trim", sensor.shortTermFuelTrimPercent ?: JSONObject.NULL))
                }
            })
            put("freezeFrameRpm", session.freezeFrameRpm ?: JSONObject.NULL)
            put("freezeFrameCoolantC", session.freezeFrameCoolantC ?: JSONObject.NULL)
            put("readinessRaw", session.readiness?.rawBytes ?: JSONObject.NULL)
        }
        val updated = JSONArray().put(item)
        for (i in 0 until minOf(all.length(), 49)) updated.put(all.getJSONObject(i))
        prefs.edit().putString("sessions", updated.toString()).apply()
    }

    fun recentSessions(): List<String> {
        val all = JSONArray(prefs.getString("sessions", "[]") ?: "[]")
        return (0 until all.length()).map { index ->
            val item = all.getJSONObject(index)
            "${item.optString("adapterName")} • ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(item.optLong("startedAt")))} • DTC: ${item.optJSONArray("dtcs")?.length() ?: 0}"
        }
    }

    fun latestDtcSnapshot(): Pair<Long, List<String>>? {
        val all = JSONArray(prefs.getString("sessions", "[]") ?: "[]")
        if (all.length() == 0) return null
        val item = all.getJSONObject(0)
        val codes = item.optJSONArray("dtcs") ?: JSONArray()
        return item.optLong("startedAt") to (0 until codes.length()).map { codes.optString(it) }
    }

    fun exportJson(): String = prefs.getString("sessions", "[]") ?: "[]"
}
