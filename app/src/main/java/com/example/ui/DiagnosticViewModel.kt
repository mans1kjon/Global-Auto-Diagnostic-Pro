package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.DiagnosticAiRepository
import com.example.data.local.DiagnosticDatabase
import com.example.data.local.DiagnosticRepository
import com.example.domain.model.AppLanguage
import com.example.domain.model.DiagnosticReport
import com.example.domain.model.EngineType
import com.example.domain.model.VehicleInput
import com.example.localization.LocalizationProvider
import com.example.util.DiagnosticPdfExporter
import com.example.util.ImageHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "DiagnosticViewModel"

enum class TerminalTab {
    TERMINAL,
    REPORT,
    OBD,
    HISTORY
}

sealed interface DiagnosticOpState {
    data object Idle : DiagnosticOpState
    data class Loading(val statusMessage: String) : DiagnosticOpState
    data class Error(val message: String) : DiagnosticOpState
}

data class CyberDiagUiState(
    val currentTab: TerminalTab = TerminalTab.TERMINAL,
    val language: AppLanguage = AppLanguage.RU,
    val form: VehicleInput = VehicleInput(),
    val selectedDashPhotoUri: Uri? = null,
    val detectedDashIndicators: List<String> = emptyList(),
    val opState: DiagnosticOpState = DiagnosticOpState.Idle,
    val activeReport: DiagnosticReport? = null,
    val isCalculatingMarket: Boolean = false,
    val marketError: String? = null,
    val isExportingPdf: Boolean = false,
    val historyQuery: String = ""
)

@OptIn(ExperimentalCoroutinesApi::class)
class DiagnosticViewModel(application: Application) : AndroidViewModel(application) {

    private val localRepo: DiagnosticRepository by lazy {
        val db = DiagnosticDatabase.getInstance(application)
        DiagnosticRepository(application, db.diagnosticDao())
    }

    private val aiRepo: DiagnosticAiRepository by lazy {
        DiagnosticAiRepository()
    }

    private val _uiState = MutableStateFlow(CyberDiagUiState())
    val uiState: StateFlow<CyberDiagUiState> = _uiState.asStateFlow()

    private val _historyQuery = MutableStateFlow("")

    val historyItems: StateFlow<List<DiagnosticReport>> = _historyQuery
        .flatMapLatest { query ->
            flow { emitAll(localRepo.observeHistory(query)) }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            localRepo.selectedLanguage.collect { lang ->
                _uiState.update { it.copy(language = lang) }
            }
        }
    }

    fun selectTab(tab: TerminalTab) {
        _uiState.update { it.copy(currentTab = tab) }
    }

    fun setLanguage(language: AppLanguage) {
        _uiState.update { it.copy(language = language) }
        viewModelScope.launch(Dispatchers.IO) {
            localRepo.setLanguage(language)
        }
    }

    fun updateMake(value: String) = _uiState.update { it.copy(form = it.form.copy(make = value)) }
    fun updateModel(value: String) = _uiState.update { it.copy(form = it.form.copy(model = value)) }
    fun updateYear(value: String) = _uiState.update {
        it.copy(form = it.form.copy(year = value.filter { ch -> ch.isDigit() }.take(4)))
    }
    fun updateEngineType(type: EngineType) = _uiState.update { it.copy(form = it.form.copy(engineType = type)) }
    fun updateDisplacement(value: String) = _uiState.update { it.copy(form = it.form.copy(displacement = value)) }
    fun updateObdCode(value: String) = _uiState.update { it.copy(form = it.form.copy(obdCode = value.uppercase())) }
    fun updateSymptoms(value: String) = _uiState.update { it.copy(form = it.form.copy(symptoms = value)) }

    fun clearForm() {
        _uiState.update {
            it.copy(
                form = VehicleInput(),
                selectedDashPhotoUri = null,
                detectedDashIndicators = emptyList(),
                opState = DiagnosticOpState.Idle
            )
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(opState = DiagnosticOpState.Idle) }
    }

    fun updateHistoryQuery(query: String) {
        _historyQuery.value = query
        _uiState.update { it.copy(historyQuery = query) }
    }

    fun openReportFromHistory(report: DiagnosticReport) {
        _uiState.update {
            it.copy(
                activeReport = report,
                marketError = null,
                currentTab = TerminalTab.REPORT
            )
        }
    }

    fun deleteHistoryRecord(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            localRepo.deleteReport(id)
            if (_uiState.value.activeReport?.id == id) {
                _uiState.update { it.copy(activeReport = null) }
            }
        }
    }

    fun runDiagnostic() {
        val state = _uiState.value
        val strings = LocalizationProvider.get(state.language)
        val input = state.form

        val hasMinimumData = input.make.isNotBlank() &&
            input.model.isNotBlank() &&
            input.year.isNotBlank() &&
            (input.symptoms.isNotBlank() || input.obdCode.isNotBlank())

        if (!hasMinimumData) {
            _uiState.update { it.copy(opState = DiagnosticOpState.Error(strings.validationRequiredError)) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(opState = DiagnosticOpState.Loading(strings.analyzingStatus)) }
            try {
                val generated = aiRepo.analyzeVehicle(input, state.language)
                val persisted = if (generated.isValidVehicle) {
                    localRepo.saveReport(generated)
                } else {
                    generated
                }
                _uiState.update {
                    it.copy(
                        opState = DiagnosticOpState.Idle,
                        activeReport = persisted,
                        marketError = null,
                        currentTab = TerminalTab.REPORT
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Diagnostic request timed out", e)
                _uiState.update {
                    it.copy(opState = DiagnosticOpState.Error("Request timed out. Please check connection and retry."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Diagnostic failed", e)
                _uiState.update {
                    it.copy(opState = DiagnosticOpState.Error(e.localizedMessage ?: "Diagnostic AI error."))
                }
            }
        }
    }

    fun onDashboardPhotoSelected(uri: Uri) {
        val state = _uiState.value
        val strings = LocalizationProvider.get(state.language)

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedDashPhotoUri = uri,
                    opState = DiagnosticOpState.Loading(strings.scanningDashStatus)
                )
            }
            try {
                val bitmap: Bitmap? = ImageHelper.loadScaledBitmap(getApplication(), uri)
                if (bitmap == null) {
                    _uiState.update {
                        it.copy(opState = DiagnosticOpState.Error("Unable to decode selected image."))
                    }
                    return@launch
                }
                val scanResult = aiRepo.scanDashboardPhoto(bitmap, _uiState.value.language)
                _uiState.update { current ->
                    val existing = current.form.symptoms.trim()
                    val addition = scanResult.appendedSymptomsText.trim()
                    val mergedSymptoms = when {
                        addition.isBlank() -> existing
                        existing.isBlank() -> addition
                        else -> "$existing\n[$addition]"
                    }
                    current.copy(
                        form = current.form.copy(symptoms = mergedSymptoms),
                        detectedDashIndicators = scanResult.detectedIndicators,
                        opState = DiagnosticOpState.Idle
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Dashboard photo scan timed out", e)
                _uiState.update {
                    it.copy(opState = DiagnosticOpState.Error("Dashboard scan timed out. Please retry."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Dashboard scan failed", e)
                _uiState.update {
                    it.copy(opState = DiagnosticOpState.Error(e.localizedMessage ?: "Dashboard photo scan failed."))
                }
            }
        }
    }

    fun parseVoiceTranscript(transcript: String) {
        val cleaned = transcript.trim()
        if (cleaned.isBlank()) return
        val state = _uiState.value
        val strings = LocalizationProvider.get(state.language)

        viewModelScope.launch {
            _uiState.update { it.copy(opState = DiagnosticOpState.Loading(strings.parsingVoiceStatus)) }
            try {
                val parsed = aiRepo.parseVoiceCommand(cleaned, _uiState.value.language)
                _uiState.update { current ->
                    val prev = current.form
                    current.copy(
                        form = VehicleInput(
                            make = parsed.make.ifBlank { prev.make },
                            model = parsed.model.ifBlank { prev.model },
                            year = parsed.year.ifBlank { prev.year },
                            engineType = parsed.engineType,
                            displacement = parsed.displacement.ifBlank { prev.displacement },
                            obdCode = parsed.obdCode.ifBlank { prev.obdCode },
                            symptoms = parsed.symptoms.ifBlank { cleaned }
                        ),
                        opState = DiagnosticOpState.Idle
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Voice parsing timed out", e)
                _uiState.update {
                    it.copy(opState = DiagnosticOpState.Error("Voice parsing timed out. Please retry."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice parsing failed", e)
                _uiState.update {
                    it.copy(opState = DiagnosticOpState.Error(e.localizedMessage ?: "Voice command parsing failed."))
                }
            }
        }
    }

    fun calculateMarketImpact() {
        val report = _uiState.value.activeReport ?: return
        if (!report.isValidVehicle || _uiState.value.isCalculatingMarket) return

        viewModelScope.launch {
            _uiState.update { it.copy(isCalculatingMarket = true, marketError = null) }
            try {
                val impact = aiRepo.estimateMarketImpact(report, _uiState.value.language)
                val updated = localRepo.attachMarketImpact(report, impact)
                _uiState.update {
                    it.copy(
                        activeReport = updated,
                        isCalculatingMarket = false
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Market estimation timed out", e)
                _uiState.update {
                    it.copy(
                        isCalculatingMarket = false,
                        marketError = "Market valuation timed out. Please retry."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Market estimation failed", e)
                _uiState.update {
                    it.copy(
                        isCalculatingMarket = false,
                        marketError = e.localizedMessage ?: "Market valuation failed."
                    )
                }
            }
        }
    }

    fun exportPdf() {
        val report = _uiState.value.activeReport ?: return
        val strings = LocalizationProvider.get(_uiState.value.language)
        if (_uiState.value.isExportingPdf) return

        viewModelScope.launch {
            _uiState.update { it.copy(isExportingPdf = true) }
            try {
                DiagnosticPdfExporter.exportAndSharePdf(getApplication(), report, strings)
                _snackbarEvents.tryEmit(strings.pdfGeneratedMessage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "PDF export failed", e)
                _snackbarEvents.tryEmit(e.localizedMessage ?: "PDF export failed")
            } finally {
                _uiState.update { it.copy(isExportingPdf = false) }
            }
        }
    }

    fun notifyMessage(message: String) {
        _snackbarEvents.tryEmit(message)
    }
}
