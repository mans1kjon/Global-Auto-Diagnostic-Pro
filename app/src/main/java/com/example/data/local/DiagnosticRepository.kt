package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.DiagnosticReport
import com.example.domain.model.MarketValuationImpact
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "cyberdiag_prefs")

class DiagnosticRepository(
    private val context: Context,
    private val dao: DiagnosticDao
) {
    private val languageKey = stringPreferencesKey("selected_language")

    val selectedLanguage: Flow<AppLanguage> = context.settingsDataStore.data.map { prefs ->
        AppLanguage.fromCode(prefs[languageKey])
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.settingsDataStore.edit { prefs ->
            prefs[languageKey] = language.code
        }
    }

    fun observeHistory(query: String): Flow<List<DiagnosticReport>> =
        dao.observeRecentDiagnostics(query.trim()).map { entities ->
            entities.mapNotNull { entity ->
                runCatching {
                    DiagnosticJsonCodec.decodeReport(
                        id = entity.id,
                        timestamp = entity.timestamp,
                        jsonString = entity.reportJson
                    )
                }.getOrNull()
            }
        }

    suspend fun saveReport(report: DiagnosticReport): DiagnosticReport {
        val json = DiagnosticJsonCodec.encodeReport(report)
        val entity = DiagnosticEntity(
            id = report.id,
            timestamp = report.timestamp,
            make = report.vehicle.make.trim(),
            model = report.vehicle.model.trim(),
            year = report.vehicle.year.trim(),
            obdCode = report.vehicle.obdCode.trim().uppercase(),
            symptoms = report.vehicle.symptoms.trim(),
            overallUrgency = report.overallUrgency.wireValue,
            systemSummary = report.systemSummary,
            languageCode = report.languageCode,
            reportJson = json
        )
        val insertedId = dao.insertDiagnostic(entity)
        return report.copy(id = insertedId)
    }

    suspend fun attachMarketImpact(
        report: DiagnosticReport,
        impact: MarketValuationImpact
    ): DiagnosticReport {
        val updated = report.copy(marketImpact = impact)
        if (updated.id > 0L) {
            dao.updateReportJson(updated.id, DiagnosticJsonCodec.encodeReport(updated))
        }
        return updated
    }

    suspend fun deleteReport(id: Long) {
        dao.deleteDiagnosticById(id)
    }
}
