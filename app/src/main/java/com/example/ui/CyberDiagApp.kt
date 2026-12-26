package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth\nimport androidx.compose.material.icons.outlined.Bluetooth\nimport androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.domain.model.AppLanguage
import com.example.localization.LocalizationProvider
import com.example.ui.components.VoiceCommandDialog
import com.example.ui.screens.ObdScreen\nimport com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ReportScreen
import com.example.ui.screens.TerminalScreen
import com.example.ui.theme.CriticalRed
import com.example.ui.theme.CriticalRedContainer
import com.example.ui.theme.CyberDiagTheme

@Composable
fun CyberDiagApp(
    viewModel: DiagnosticViewModel = viewModel()
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = remember(uiState.language) { LocalizationProvider.get(uiState.language) }
    val snackbarHostState = remember { SnackbarHostState() }
    var useNavRail by remember { mutableStateOf(false) }

    val isRedAlert = uiState.activeReport?.isRedAlert == true

    var showVoiceDialog by remember { mutableStateOf(false) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        showVoiceDialog = true
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.onDashboardPhotoSelected(uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    if (uiState.currentTab != TerminalTab.TERMINAL) {
        BackHandler {
            viewModel.selectTab(TerminalTab.TERMINAL)
        }
    }

    CyberDiagTheme(isRedAlert = isRedAlert) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    val shouldUseRail = with(density) { size.width.toDp() >= 600.dp }
                    if (shouldUseRail != useNavRail) {
                        useNavRail = shouldUseRail
                    }
                }
        ) {
            Scaffold(
                contentWindowInsets = WindowInsets.navigationBars,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    CyberTopBar(
                        brandTitle = strings.brandTitle,
                        redAlertBadge = strings.redAlertBadge,
                        isRedAlert = isRedAlert,
                        selectedLanguage = uiState.language,
                        onSelectLanguage = viewModel::setLanguage
                    )
                },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            TerminalTab.entries.forEach { tab ->
                                val selected = uiState.currentTab == tab
                                val (label, selectedIcon, unselectedIcon, tag) = tabMetadata(tab, strings)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) selectedIcon else unselectedIcon,
                                            contentDescription = label
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag(tag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            TerminalTab.entries.forEach { tab ->
                                val selected = uiState.currentTab == tab
                                val (label, selectedIcon, unselectedIcon, tag) = tabMetadata(tab, strings)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) selectedIcon else unselectedIcon,
                                            contentDescription = label
                                        )
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag(tag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (uiState.currentTab) {
                            TerminalTab.TERMINAL -> TerminalScreen(
                                uiState = uiState,
                                strings = strings,
                                onMakeChange = viewModel::updateMake,
                                onModelChange = viewModel::updateModel,
                                onYearChange = viewModel::updateYear,
                                onEngineTypeChange = viewModel::updateEngineType,
                                onDisplacementChange = viewModel::updateDisplacement,
                                onObdCodeChange = viewModel::updateObdCode,
                                onSymptomsChange = viewModel::updateSymptoms,
                                onVoiceClick = {
                                    if (hasMicPermission) {
                                        showVoiceDialog = true
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                onDashboardPhotoClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onRunDiagnostic = viewModel::runDiagnostic,
                                onClearForm = viewModel::clearForm,
                                onDismissError = viewModel::dismissError
                            )

                            TerminalTab.REPORT -> ReportScreen(
                                report = uiState.activeReport,
                                strings = strings,
                                isCalculatingMarket = uiState.isCalculatingMarket,
                                marketError = uiState.marketError,
                                isExportingPdf = uiState.isExportingPdf,
                                onGoToTerminal = { viewModel.selectTab(TerminalTab.TERMINAL) },
                                onCalculateMarketImpact = viewModel::calculateMarketImpact,
                                onExportPdf = viewModel::exportPdf,
                                onWhatsAppFallback = { viewModel.notifyMessage(strings.whatsappFallbackMessage) }
                            )

                            TerminalTab.OBD -> ObdScreen()\n\n                            TerminalTab.HISTORY -> {
                                val historyItems by viewModel.historyItems.collectAsStateWithLifecycle()
                                HistoryScreen(
                                    items = historyItems,
                                    query = uiState.historyQuery,
                                    strings = strings,
                                    onQueryChange = viewModel::updateHistoryQuery,
                                    onSelectReport = viewModel::openReportFromHistory,
                                    onDeleteReport = viewModel::deleteHistoryRecord
                                )
                            }
                        }
                    }
                }
            }

            if (showVoiceDialog) {
                VoiceCommandDialog(
                    language = uiState.language,
                    strings = strings,
                    hasMicPermission = hasMicPermission,
                    onDismiss = { showVoiceDialog = false },
                    onSubmitTranscript = { spoken ->
                        showVoiceDialog = false
                        viewModel.parseVoiceTranscript(spoken)
                    }
                )
            }
        }
    }
}

@Composable
private fun CyberTopBar(
    brandTitle: String,
    redAlertBadge: String,
    isRedAlert: Boolean,
    selectedLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit
) {
    var langMenuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = brandTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    Surface(
                        onClick = { langMenuExpanded = true },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.testTag("language_selector_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Language,
                                contentDescription = "Language",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = selectedLanguage.code.uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = langMenuExpanded,
                        onDismissRequest = { langMenuExpanded = false }
                    ) {
                        AppLanguage.entries.forEach { lang ->
                            DropdownMenuItem(
                                text = { Text("${lang.code.uppercase()} • ${lang.nativeLabel}") },
                                onClick = {
                                    langMenuExpanded = false
                                    onSelectLanguage(lang)
                                },
                                modifier = Modifier.testTag("lang_option_${lang.code}")
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = isRedAlert) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CriticalRedContainer,
                    border = BorderStroke(1.dp, CriticalRed)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = redAlertBadge,
                            tint = CriticalRed,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = redAlertBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = CriticalRed
                        )
                    }
                }
            }
        }
    }
}

private data class TabMeta(
    val label: String,
    val selectedIcon: androidx.compose.ui.graphics.vector.ImageVector,
    val unselectedIcon: androidx.compose.ui.graphics.vector.ImageVector,
    val testTag: String
)

private fun tabMetadata(tab: TerminalTab, strings: com.example.localization.AppStrings): TabMeta =
    when (tab) {
        TerminalTab.TERMINAL -> TabMeta(
            strings.tabTerminal,
            Icons.Filled.Terminal,
            Icons.Outlined.Terminal,
            "nav_terminal"
        )
        TerminalTab.REPORT -> TabMeta(
            strings.tabReport,
            Icons.Filled.Assignment,
            Icons.Outlined.Assignment,
            "nav_report"
        )
        TerminalTab.OBD -> TabMeta(\n            "OBD-II",\n            Icons.Filled.Bluetooth,\n            Icons.Outlined.Bluetooth,\n            "nav_obd"\n        )\n        TerminalTab.HISTORY -> TabMeta(
            strings.tabHistory,
            Icons.Filled.History,
            Icons.Outlined.History,
            "nav_history"
        )
    }
