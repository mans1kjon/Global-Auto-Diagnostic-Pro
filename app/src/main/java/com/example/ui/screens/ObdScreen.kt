package com.example.ui.screens

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.obd.Elm327Client
import com.example.data.obd.ObdPidSnapshot
import com.example.data.obd.ObdSessionRepository
import com.example.data.obd.ObdDiagnosticSession
import com.example.data.obd.ObdSafetyAdvisor
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ObdScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val adapter = remember { BluetoothAdapter.getDefaultAdapter() }
    val client = remember { Elm327Client() }
    val sessionRepo = remember { ObdSessionRepository(context) }
    var savedSessions by remember { mutableStateOf(sessionRepo.recentSessions()) }
    var devices by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    var selected by remember { mutableStateOf<BluetoothDevice?>(null) }
    var connected by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Отключено. Выберите ранее сопряжённый ELM327.") }
    var telemetry by remember { mutableStateOf(ObdPidSnapshot()) }
    var dtcs by remember { mutableStateOf<List<String>>(emptyList()) }
    var readiness by remember { mutableStateOf<String?>(null) }
    var freezeFrame by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var permissionGranted by remember { mutableStateOf(Build.VERSION.SDK_INT < 31) }

    fun refreshDevices() {
        try {
            devices = adapter?.bondedDevices?.sortedBy { it.name ?: it.address }?.toList().orEmpty()
            status = if (devices.isEmpty()) "Нет сопряжённых устройств. Сначала подключите адаптер в настройках Bluetooth Android." else "Найдено устройств: ${devices.size}"
        } catch (e: SecurityException) {
            status = "Нет разрешения Bluetooth. Разрешите доступ и повторите."
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionGranted = result.values.all { it }
        if (permissionGranted) refreshDevices() else status = "Для работы требуется разрешение «Устройства поблизости»."
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 31) {
            permissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
        } else {
            permissionGranted = true
            refreshDevices()
        }
    }

    LaunchedEffect(connected) {
        while (connected) {
            try {
                telemetry = client.readTelemetry()
                status = "Подключено • данные ECU обновляются"
            } catch (e: Exception) {
                status = "Ошибка чтения ECU: ${e.localizedMessage ?: "нет ответа"}"
            }
            delay(1200)
        }
    }

    DisposableEffect(Unit) {
        onDispose { client.close() }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("OBD-II / ELM327", style = MaterialTheme.typography.headlineSmall)
        Text("Bluetooth Classic (SPP). Поддерживаются сопряжённые адаптеры ELM327; BLE-адаптеры требуют отдельного GATT-драйвера.")
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (connected) "ПОДКЛЮЧЕНО" else "НЕ ПОДКЛЮЧЕНО", style = MaterialTheme.typography.titleMedium)
                Text(status)
                if (busy) CircularProgressIndicator()
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                context.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
            }) { Text("Настройки Bluetooth") }
            OutlinedButton(onClick = {
                if (Build.VERSION.SDK_INT >= 31 && !permissionGranted) {
                    permissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
                } else refreshDevices()
            }) { Text("Обновить список") }
        }
        if (!connected) {
            Text("Сопряжённые устройства", style = MaterialTheme.typography.titleMedium)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(devices, key = { it.address }) { device ->
                    val name = try { device.name ?: "Bluetooth OBD" } catch (_: SecurityException) { "Bluetooth OBD" }
                    Card(
                        onClick = { selected = device },
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected?.address == device.address) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(name, style = MaterialTheme.typography.titleSmall)
                            Text(device.address, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            Button(
                enabled = selected != null && !busy && permissionGranted,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val device = selected ?: return@Button
                    scope.launch {
                        busy = true
                        status = "Подключение и инициализация ELM327…"
                        val result = client.connect(device)
                        result.onSuccess {
                            connected = true
                            status = "Подключено. Проверяем связь с ECU…"
                            try { dtcs = client.readTroubleCodes() } catch (_: Exception) { dtcs = emptyList() }
                try { readiness = client.readReadiness()?.let { "MIL: ${if (it.milOn) "ВКЛ" else "ВЫКЛ"} • сохранённых DTC: ${it.storedDtcCount} • байты: ${it.rawBytes}" } } catch (_: Exception) { readiness = null }
                        }.onFailure {
                            connected = false
                            status = "Не удалось подключиться: ${it.localizedMessage ?: "проверьте адаптер"}"
                            client.close()
                        }
                        busy = false
                    }
                }
            ) { Text("Подключиться") }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    scope.launch {
                        busy = true
                        try { dtcs = client.readTroubleCodes(); status = "Коды неисправностей обновлены" }
                        catch (e: Exception) { status = e.localizedMessage ?: "Ошибка чтения DTC" }
                        busy = false
                    }
                }) { Text("Прочитать DTC") }
                OutlinedButton(onClick = { showClearConfirm = true }) { Text("Очистить DTC") }
            }
            Text("Текущие параметры", style = MaterialTheme.typography.titleMedium)
            Text("Оценка риска по совокупности DTC и Live Data", style = MaterialTheme.typography.titleSmall)
            ObdSafetyAdvisor.assess(telemetry, dtcs).forEach { finding -> Text("• $finding", color = MaterialTheme.colorScheme.error) }
            Metric("Обороты", telemetry.rpm?.let { "$it об/мин" } ?: "—")
            Metric("Скорость", telemetry.speedKph?.let { "$it км/ч" } ?: "—")
            Metric("Температура ОЖ", telemetry.coolantCelsius?.let { "$it °C" } ?: "—")
            Metric("Нагрузка двигателя", telemetry.engineLoadPercent?.let { "%.1f %%".format(it) } ?: "—")
            Metric("Напряжение ECU", telemetry.controlModuleVoltage?.let { "%.2f В".format(it) } ?: "—")
            Divider()
            Text("Датчики кислорода / топливная коррекция", style = MaterialTheme.typography.titleMedium)
            if (telemetry.oxygenSensors.isEmpty()) Text("ECU не сообщил поддерживаемые PID кислородных датчиков.")
            telemetry.oxygenSensors.forEach { sensor ->
                Metric(sensor.sensor, "U: ${sensor.voltageVolts?.let { "%.3f В".format(it) } ?: "—"} • STFT: ${sensor.shortTermFuelTrimPercent?.let { "%.1f %%".format(it) } ?: "—"}")
            }
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val now = System.currentTimeMillis()
                            val readinessModel = runCatching { client.readReadiness() }.getOrNull()
                            val ffRpm = runCatching { client.readFreezeFrameRpm() }.getOrNull()
                            val ffCoolant = runCatching { client.readFreezeFrameCoolant() }.getOrNull()
                            sessionRepo.save(ObdDiagnosticSession(
                                id = UUID.randomUUID().toString(),
                                startedAt = now,
                                adapterName = selected?.name ?: "ELM327",
                                telemetry = telemetry,
                                troubleCodes = dtcs,
                                readiness = readinessModel,
                                freezeFrameRpm = ffRpm,
                                freezeFrameCoolantC = ffCoolant
                            ))
                            savedSessions = sessionRepo.recentSessions()
                            status = "Диагностическая сессия сохранена на устройстве"
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text("Сохранить диагностическую сессию") }
            Text("Последние сохранённые сессии", style = MaterialTheme.typography.titleMedium)
            if (savedSessions.isEmpty()) Text("Сохранённых сессий пока нет.")
            savedSessions.take(5).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            Text("Мониторы готовности", style = MaterialTheme.typography.titleMedium)
            Text(readiness ?: "Данные readiness недоступны или ECU не поддерживает PID 01.")
            OutlinedButton(onClick = {
                scope.launch {
                    busy = true
                    try {
                        val rpm = client.readFreezeFrameRpm()
                        val coolant = client.readFreezeFrameCoolant()
                        freezeFrame = "Обороты: ${rpm?.let { "$it об/мин" } ?: "нет данных"} • ОЖ: ${coolant?.let { "$it °C" } ?: "нет данных"}"
                    } catch (e: Exception) { freezeFrame = e.localizedMessage ?: "Freeze Frame недоступен" }
                    busy = false
                }
            }) { Text("Прочитать Freeze Frame") }
            freezeFrame?.let { Text(it) }
            Text("Коды неисправностей", style = MaterialTheme.typography.titleMedium)
            Text(if (dtcs.isEmpty()) "Активные коды не получены" else dtcs.joinToString())
            Spacer(Modifier.height(4.dp))
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = { client.close(); connected = false; telemetry = ObdPidSnapshot(); status = "Отключено" }
            ) { Text("Отключиться") }
        }
    }

        if (showClearConfirm) {
            AlertDialog(
                onDismissRequest = { showClearConfirm = false },
                title = { Text("Очистить коды неисправностей?") },
                text = { Text("Команда Mode 04 удалит сохранённые коды и может сбросить readiness-мониторы. Сначала сохраните отчёт и устраните причину неисправности.") },
                confirmButton = {
                    Button(onClick = {
                        showClearConfirm = false
                        scope.launch {
                            busy = true
                            try {
                                client.clearTroubleCodes()
                                dtcs = emptyList()
                                readiness = null
                                status = "Команда очистки отправлена. Повторно прочитайте DTC и проверьте индикатор MIL."
                            } catch (e: Exception) {
                                status = e.localizedMessage ?: "Ошибка очистки"
                            }
                            busy = false
                        }
                    }) { Text("Очистить") }
                },
                dismissButton = {
                    OutlinedButton(onClick = { showClearConfirm = false }) { Text("Отмена") }
                }
            )
        }
}

@Composable
private fun Metric(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}
