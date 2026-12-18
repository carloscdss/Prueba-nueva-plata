package com.example.ui

import android.app.Application
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AlarmEngine
import com.example.data.AlarmEventRecord
import com.example.data.AlarmHistoryStore
import com.example.data.AlarmState
import com.example.data.AuditEventRecord
import com.example.data.DemoTelemetryGenerator
import com.example.data.EquipmentItem
import com.example.data.HistorySource
import com.example.data.HistoryTelemetryRepository
import com.example.data.MqttConnectionState
import com.example.data.PlantRegistry
import com.example.data.PlantRegistryRepository
import com.example.data.PlantUnit
import com.example.data.SecurityPreferencesStore
import com.example.data.SecuritySettings
import com.example.data.SecurityValidator
import com.example.data.SimulationMode
import com.example.data.TelemetryRestClient
import com.example.data.TelemetrySample
import com.example.data.TelemetryTagValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

data class LayerVisibility(
  val showPipes: Boolean = true,
  val showLabels: Boolean = true,
  val showRacks: Boolean = true,
  val showFlow: Boolean = true,
)

data class MqttConnectCommand(
  val id: Long,
  val wsUrl: String,
  val username: String,
  val password: String,
)

data class PlantTwinUiState(
  val currentUnit: PlantUnit = PlantUnit.ALK_6800,
  val registry: PlantRegistry? = null,
  val selectedZoneId: String? = null,
  val selectedEquipment: EquipmentItem? = null,
  val simulationMode: SimulationMode = SimulationMode.DEMO_NORMAL,
  val forcedAlarmEquipment: String? = null,
  val telemetry: Map<String, TelemetryTagValue> = emptyMap(),
  val layers: LayerVisibility = LayerVisibility(),
  val cameraPreset: String = "isometric",
  val pendingFocusTag: String? = null,
  val mqttState: MqttConnectionState = MqttConnectionState.DISCONNECTED,
  val mqttStatusDetail: String = "Modo Demo Local",
  val pendingMqttCommand: MqttConnectCommand? = null,
  val disconnectMqttSignal: Long = 0L,
  val showMqttDialog: Boolean = false,
  val alarmEvents: List<AlarmEventRecord> = emptyList(),
  val activeAlarmEquipments: Set<String> = emptySet(),
  val activeUnackedCount: Int = 0,
  val silenceUntilEpochMs: Long = 0L,
  val historyVersion: Long = 0L,
  val historySource: HistorySource = HistorySource.LOCAL,
  val serverHistorySamples: Map<String, List<TelemetrySample>> = emptyMap(),
  val serverHistoryLoading: Boolean = false,
  val serverHistoryError: String? = null,
  val securitySettings: SecuritySettings = SecuritySettings(),
  val healthCheckMessage: String? = null,
  val healthCheckLatencyMs: Long? = null,
)

class PlantTwinViewModel(application: Application) : AndroidViewModel(application) {

  private val repository = PlantRegistryRepository(application.applicationContext)
  private val alarmStore = AlarmHistoryStore(application.applicationContext)
  private val securityStore = SecurityPreferencesStore(application.applicationContext)
  private val historyRepo = HistoryTelemetryRepository(capacityPerTag = 300)

  private val _uiState = MutableStateFlow(PlantTwinUiState())
  val uiState: StateFlow<PlantTwinUiState> = _uiState.asStateFlow()

  private var tickCounter = 0L
  private var cmdSeq = 0L

  init {
    loadUnit(PlantUnit.ALK_6800)
    viewModelScope.launch {
      val savedAlarms = alarmStore.loadEvents()
      val savedSecurity = securityStore.load()
      _uiState.update { state ->
        val sorted = AlarmEngine.sortForDisplay(savedAlarms)
        val activeEqs =
          sorted
            .filter { it.unit == state.currentUnit && it.state == AlarmState.ACTIVA }
            .map { it.equipmentTag }
            .toSet()
        val unackedActive = sorted.count { it.state == AlarmState.ACTIVA }
        state.copy(
          alarmEvents = sorted,
          activeAlarmEquipments = activeEqs,
          activeUnackedCount = unackedActive,
          securitySettings = savedSecurity,
        )
      }
    }
    startDemoTelemetryLoop()
  }

  private fun startDemoTelemetryLoop() {
    viewModelScope.launch {
      while (isActive) {
        val state = _uiState.value
        val reg = state.registry
        if (reg != null && state.simulationMode != SimulationMode.MQTT_LIVE) {
          tickCounter++
          val snapshot =
            DemoTelemetryGenerator.generateSnapshot(
              registry = reg,
              tick = tickCounter,
              mode = state.simulationMode,
              forcedAlarmEquipment = state.forcedAlarmEquipment,
            )
          applyTelemetrySnapshot(
            registry = reg,
            snapshot = snapshot,
            usePayloadFlagsOnly = false,
          )
        }
        delay(2000L)
      }
    }
  }

  fun loadUnit(unit: PlantUnit) {
    val registry = repository.loadRegistry(unit)
    val initialEq =
      registry.equipments.firstOrNull {
        it.tagDti == if (unit == PlantUnit.ALK_6800) "D-6803" else "D-2501"
      } ?: registry.equipments.firstOrNull()

    val nextMode =
      if (_uiState.value.mqttState == MqttConnectionState.CONNECTED) SimulationMode.MQTT_LIVE
      else SimulationMode.DEMO_NORMAL

    val initialSnapshot =
      DemoTelemetryGenerator.generateSnapshot(
        registry = registry,
        tick = tickCounter,
        mode = nextMode,
        forcedAlarmEquipment = null,
      )
    val nowEpoch = System.currentTimeMillis()
    historyRepo.recordSnapshot(initialSnapshot, nowEpoch)

    val eval =
      AlarmEngine.evaluate(
        unit = unit,
        registry = registry,
        telemetry = initialSnapshot,
        existingEvents = _uiState.value.alarmEvents,
        nowIso = DemoTelemetryGenerator.formatIso(nowEpoch),
        nowEpochMs = nowEpoch,
        usePayloadFlagsOnly = nextMode == SimulationMode.MQTT_LIVE,
      )

    _uiState.update {
      it.copy(
        currentUnit = unit,
        registry = registry,
        selectedZoneId = null,
        selectedEquipment = initialEq,
        simulationMode = nextMode,
        forcedAlarmEquipment = null,
        telemetry = initialSnapshot,
        pendingFocusTag = initialEq?.tagDti,
        alarmEvents = eval.events,
        activeAlarmEquipments = eval.activeEquipmentTags,
        activeUnackedCount = eval.events.count { ev -> ev.state == AlarmState.ACTIVA },
        historyVersion = it.historyVersion + 1L,
      )
    }
    persistAlarmsAsync(eval.events)
  }

  fun selectEquipmentByTag(tagDti: String, focusCamera: Boolean = false) {
    val reg = _uiState.value.registry ?: return
    val eq =
      reg.equipments.firstOrNull {
        it.tagDti.equals(tagDti, ignoreCase = true) ||
          it.tagDti.replace(" ", "").startsWith(tagDti.replace(" ", ""), ignoreCase = true)
      } ?: return
    _uiState.update {
      it.copy(
        selectedEquipment = eq,
        pendingFocusTag = if (focusCamera) eq.tagDti else it.pendingFocusTag,
      )
    }
  }

  fun clearPendingFocus() {
    _uiState.update { it.copy(pendingFocusTag = null) }
  }

  fun selectZone(zoneId: String?) {
    _uiState.update { it.copy(selectedZoneId = zoneId) }
  }

  fun setCameraPreset(preset: String) {
    _uiState.update { it.copy(cameraPreset = preset) }
  }

  fun toggleLayerPipes() {
    _uiState.update { it.copy(layers = it.layers.copy(showPipes = !it.layers.showPipes)) }
  }

  fun toggleLayerLabels() {
    _uiState.update { it.copy(layers = it.layers.copy(showLabels = !it.layers.showLabels)) }
  }

  fun toggleLayerRacks() {
    _uiState.update { it.copy(layers = it.layers.copy(showRacks = !it.layers.showRacks)) }
  }

  fun toggleLayerFlow() {
    _uiState.update { it.copy(layers = it.layers.copy(showFlow = !it.layers.showFlow)) }
  }

  fun setSimulationMode(mode: SimulationMode) {
    val reg = _uiState.value.registry ?: return
    val snapshot =
      DemoTelemetryGenerator.generateSnapshot(
        registry = reg,
        tick = tickCounter,
        mode = mode,
        forcedAlarmEquipment = _uiState.value.forcedAlarmEquipment,
      )
    _uiState.update { it.copy(simulationMode = mode) }
    applyTelemetrySnapshot(
      registry = reg,
      snapshot = snapshot,
      usePayloadFlagsOnly = mode == SimulationMode.MQTT_LIVE,
    )
  }

  fun toggleForcedAlarm() {
    val state = _uiState.value
    val targetTag =
      if (state.forcedAlarmEquipment != null) null
      else state.selectedEquipment?.tagDti
        ?: if (state.currentUnit == PlantUnit.ALK_6800) "D-6807" else "D-2501"
    val reg = state.registry ?: return
    val snapshot =
      DemoTelemetryGenerator.generateSnapshot(
        registry = reg,
        tick = tickCounter,
        mode = state.simulationMode,
        forcedAlarmEquipment = targetTag,
      )
    _uiState.update { it.copy(forcedAlarmEquipment = targetTag) }
    applyTelemetrySnapshot(
      registry = reg,
      snapshot = snapshot,
      usePayloadFlagsOnly = state.simulationMode == SimulationMode.MQTT_LIVE,
    )
  }

  private fun applyTelemetrySnapshot(
    registry: PlantRegistry,
    snapshot: Map<String, TelemetryTagValue>,
    usePayloadFlagsOnly: Boolean,
  ) {
    val nowEpoch = System.currentTimeMillis()
    val nowIso = DemoTelemetryGenerator.formatIso(nowEpoch)
    historyRepo.recordSnapshot(snapshot, nowEpoch)

    val eval =
      AlarmEngine.evaluate(
        unit = registry.unit,
        registry = registry,
        telemetry = snapshot,
        existingEvents = _uiState.value.alarmEvents,
        nowIso = nowIso,
        nowEpochMs = nowEpoch,
        usePayloadFlagsOnly = usePayloadFlagsOnly,
      )

    if (eval.newlyActivatedCount > 0) {
      playShortAlarmToneIfAllowed()
    }

    _uiState.update { state ->
      state.copy(
        telemetry = snapshot,
        alarmEvents = eval.events,
        activeAlarmEquipments = eval.activeEquipmentTags,
        activeUnackedCount = eval.events.count { it.state == AlarmState.ACTIVA },
        historyVersion = state.historyVersion + 1L,
      )
    }
    persistAlarmsAsync(eval.events)
  }

  fun acknowledgeAlarm(alarmId: String) {
    val nowIso = DemoTelemetryGenerator.nowIso()
    val updated = AlarmEngine.acknowledge(_uiState.value.alarmEvents, alarmId, nowIso)
    val unit = _uiState.value.currentUnit
    _uiState.update { state ->
      state.copy(
        alarmEvents = updated,
        activeAlarmEquipments =
          updated
            .filter { it.unit == unit && it.state == AlarmState.ACTIVA }
            .map { it.equipmentTag }
            .toSet(),
        activeUnackedCount = updated.count { it.state == AlarmState.ACTIVA },
      )
    }
    persistAlarmsAsync(updated)
  }

  fun acknowledgeAllAlarms(unitFilter: PlantUnit? = null) {
    val nowIso = DemoTelemetryGenerator.nowIso()
    val updated = AlarmEngine.acknowledgeAll(_uiState.value.alarmEvents, unitFilter, nowIso)
    val unit = _uiState.value.currentUnit
    _uiState.update { state ->
      state.copy(
        alarmEvents = updated,
        activeAlarmEquipments =
          updated
            .filter { it.unit == unit && it.state == AlarmState.ACTIVA }
            .map { it.equipmentTag }
            .toSet(),
        activeUnackedCount = updated.count { it.state == AlarmState.ACTIVA },
      )
    }
    persistAlarmsAsync(updated)
  }

  fun silenceAudio5Min() {
    val until = System.currentTimeMillis() + 5 * 60_000L
    _uiState.update { it.copy(silenceUntilEpochMs = until) }
  }

  fun toggleAlarmSound(enabled: Boolean) {
    viewModelScope.launch {
      securityStore.saveAlarmSoundEnabled(enabled)
      _uiState.update {
        it.copy(securitySettings = it.securitySettings.copy(alarmSoundEnabled = enabled))
      }
    }
  }

  fun getSparkline(tag: String): List<TelemetrySample> = historyRepo.getSparkline(tag, maxPoints = 60)

  fun getTrendSamples(tag: String, windowMinutes: Int?): List<TelemetrySample> =
    if (_uiState.value.historySource == HistorySource.SERVER) {
      _uiState.value.serverHistorySamples[tag] ?: historyRepo.getSamples(tag, windowMinutes)
    } else {
      historyRepo.getSamples(tag, windowMinutes)
    }

  fun buildTrendsCsv(tags: List<String>, windowMinutes: Int?): String =
    if (_uiState.value.historySource == HistorySource.SERVER) {
      val sb = StringBuilder("tag,ts,val,unit\n")
      tags.forEach { tag ->
        getTrendSamples(tag, windowMinutes).forEach { s ->
          sb.append("${s.tag},${s.timestampIso},${s.value},${s.unit.replace(",", " ")}\n")
        }
      }
      sb.toString()
    } else {
      historyRepo.buildCsv(tags, windowMinutes)
    }

  fun setHistorySource(
    source: HistorySource,
    selectedTags: List<String>,
    windowMinutes: Int?,
  ) {
    _uiState.update { it.copy(historySource = source, serverHistoryError = null) }
    if (source == HistorySource.SERVER && selectedTags.isNotEmpty()) {
      fetchServerHistory(selectedTags, windowMinutes)
    }
  }

  fun fetchServerHistory(tags: List<String>, windowMinutes: Int?) {
    if (tags.isEmpty()) return
    val sec = _uiState.value.securitySettings
    val validUrl = SecurityValidator.validateRestUrl(sec.restBaseUrl)
    if (validUrl.isFailure) {
      _uiState.update {
        it.copy(serverHistoryError = validUrl.exceptionOrNull()?.message ?: "URL REST inválida.")
      }
      return
    }
    val nowMs = System.currentTimeMillis()
    val fromMs = nowMs - (windowMinutes ?: 60) * 60_000L
    val fromIso = DemoTelemetryGenerator.formatIso(fromMs)
    val toIso = DemoTelemetryGenerator.formatIso(nowMs)

    viewModelScope.launch {
      _uiState.update { it.copy(serverHistoryLoading = true, serverHistoryError = null) }
      val resultMap = LinkedHashMap<String, List<TelemetrySample>>()
      var firstError: String? = null
      tags.forEach { tag ->
        val res =
          TelemetryRestClient.fetchHistory(
            baseUrl = validUrl.getOrThrow(),
            certSha256Pin = sec.certSha256Pin,
            tag = tag,
            fromIso = fromIso,
            toIso = toIso,
          )
        res.onSuccess { list -> resultMap[tag] = list }
          .onFailure { err -> if (firstError == null) firstError = err.message }
      }
      _uiState.update {
        it.copy(
          serverHistoryLoading = false,
          serverHistorySamples = if (resultMap.isNotEmpty()) resultMap else it.serverHistorySamples,
          serverHistoryError = firstError,
          historyVersion = it.historyVersion + 1L,
        )
      }
    }
  }

  fun openMqttDialog(show: Boolean) {
    _uiState.update { it.copy(showMqttDialog = show) }
  }

  fun connectMqtt(wsUrl: String, username: String, password: String) {
    val validation = SecurityValidator.validateBrokerUrl(wsUrl)
    if (validation.isFailure) {
      val msg = validation.exceptionOrNull()?.message ?: "URL MQTT inválida."
      _uiState.update {
        it.copy(
          mqttState = MqttConnectionState.ERROR,
          mqttStatusDetail = msg,
        )
      }
      recordAudit("MQTT_REJECTED", "URL rechazada: $wsUrl ($msg)", actor = username.ifBlank { "Operador" })
      return
    }

    val cleanUrl = validation.getOrThrow()
    val cleanUser = username.trim()
    val cmd =
      MqttConnectCommand(
        id = ++cmdSeq,
        wsUrl = cleanUrl,
        username = cleanUser,
        password = password, // Solo en RAM mientras se entrega al puente WebView
      )
    val unencryptedTag = if (SecurityValidator.isUnencryptedWs(cleanUrl)) " [SIN CIFRAR ws://]" else " [TLS wss://]"
    viewModelScope.launch {
      securityStore.saveMqttEndpoint(cleanUrl, cleanUser)
      _uiState.update {
        it.copy(
          securitySettings =
            it.securitySettings.copy(lastMqttUrl = cleanUrl, lastMqttUsername = cleanUser)
        )
      }
    }
    recordAudit(
      category = "MQTT_CONNECT",
      detail = "Conexión solicitada a $cleanUrl$unencryptedTag",
      actor = cleanUser.ifBlank { "Anónimo" },
    )

    _uiState.update {
      it.copy(
        showMqttDialog = false,
        pendingMqttCommand = cmd,
        mqttState = MqttConnectionState.CONNECTING,
        mqttStatusDetail = "Conectando a $cleanUrl…",
      )
    }
  }

  fun clearPendingMqttCommand() {
    // Borra cualquier referencia de contraseña en memoria tras entregarla al WebView
    _uiState.update { it.copy(pendingMqttCommand = null) }
  }

  fun disconnectMqtt() {
    recordAudit(
      category = "MQTT_DISCONNECT",
      detail = "Desconexión MQTT y limpieza de credenciales en memoria",
      actor = _uiState.value.securitySettings.lastMqttUsername.ifBlank { "Operador" },
    )
    _uiState.update {
      it.copy(
        pendingMqttCommand = null,
        disconnectMqttSignal = ++cmdSeq,
        mqttState = MqttConnectionState.DISCONNECTED,
        simulationMode = SimulationMode.DEMO_NORMAL,
        mqttStatusDetail = "Modo Demo Local",
      )
    }
  }

  fun onMqttStatusFromWeb(status: String) {
    when {
      status == "CONNECTED" ->
        _uiState.update {
          it.copy(
            mqttState = MqttConnectionState.CONNECTED,
            simulationMode = SimulationMode.MQTT_LIVE,
            mqttStatusDetail = "MQTT WebSocket activo (solo lectura)",
          )
        }
      status == "CONNECTING" ->
        _uiState.update {
          it.copy(
            mqttState = MqttConnectionState.CONNECTING,
            mqttStatusDetail = "Conectando al broker…",
          )
        }
      status.startsWith("ERROR:") ->
        _uiState.update {
          it.copy(
            mqttState = MqttConnectionState.ERROR,
            simulationMode = SimulationMode.DEMO_NORMAL,
            mqttStatusDetail = status.removePrefix("ERROR:"),
          )
        }
      else ->
        _uiState.update {
          it.copy(
            mqttState = MqttConnectionState.DISCONNECTED,
            simulationMode = SimulationMode.DEMO_NORMAL,
            mqttStatusDetail = "Modo Demo Local",
          )
        }
    }
  }

  fun onMqttMessageFromWeb(rawJson: String) {
    try {
      val envelope = JSONObject(rawJson)
      val topic = envelope.optString("topic")
      val payload = JSONObject(envelope.optString("payload"))
      val tag = topic.substringAfterLast('/')
      if (tag.isBlank()) return
      val valNum = payload.optDouble("val", Double.NaN)
      if (valNum.isNaN()) return
      val unitStr = payload.optString("unit", "")
      val quality = payload.optString("quality", "good")
      val alarm = payload.optBoolean("alarm", false)
      val ts = payload.optString("ts", DemoTelemetryGenerator.nowIso())

      val existing = _uiState.value.telemetry[tag]
      val updated =
        TelemetryTagValue(
          tag = tag,
          value = valNum,
          unit = unitStr.ifBlank { existing?.unit ?: "" },
          quality = quality,
          alarm = alarm,
          minAlarm = existing?.minAlarm ?: 0.0,
          maxAlarm = existing?.maxAlarm ?: 1000.0,
          timestamp = ts,
        )

      val nowEpoch = System.currentTimeMillis()
      historyRepo.recordSingle(updated, nowEpoch)

      val state = _uiState.value
      val nextMap = state.telemetry + (tag to updated)
      val reg = state.registry

      if (reg != null) {
        val eval =
          AlarmEngine.evaluate(
            unit = reg.unit,
            registry = reg,
            telemetry = mapOf(tag to updated),
            existingEvents = state.alarmEvents,
            nowIso = ts.ifBlank { DemoTelemetryGenerator.formatIso(nowEpoch) },
            nowEpochMs = nowEpoch,
            usePayloadFlagsOnly = true, // En MQTT_LIVE siempre deriva del payload
          )
        if (eval.newlyActivatedCount > 0) {
          playShortAlarmToneIfAllowed()
        }
        _uiState.update {
          it.copy(
            telemetry = nextMap,
            alarmEvents = eval.events,
            activeAlarmEquipments = eval.activeEquipmentTags,
            activeUnackedCount = eval.events.count { ev -> ev.state == AlarmState.ACTIVA },
            historyVersion = it.historyVersion + 1L,
          )
        }
        persistAlarmsAsync(eval.events)
      } else {
        _uiState.update { it.copy(telemetry = nextMap, historyVersion = it.historyVersion + 1L) }
      }
    } catch (_: Exception) {
      // Ignore malformed MQTT payload
    }
  }

  fun saveBackendConfig(restBaseUrl: String, certPin: String) {
    val cleanRest = restBaseUrl.trim().trimEnd('/')
    val cleanPin = certPin.trim()
    viewModelScope.launch {
      securityStore.saveBackendConfig(cleanRest, cleanPin)
      _uiState.update {
        it.copy(
          securitySettings =
            it.securitySettings.copy(restBaseUrl = cleanRest, certSha256Pin = cleanPin),
          healthCheckMessage = "Configuración guardada localmente.",
        )
      }
      recordAudit("CONFIG_BACKEND", "REST=$cleanRest | Pin=${if (cleanPin.isBlank()) "ninguno" else "configurado"}")
    }
  }

  fun testBackendHealth() {
    val sec = _uiState.value.securitySettings
    val validated = SecurityValidator.validateRestUrl(sec.restBaseUrl)
    if (validated.isFailure) {
      _uiState.update {
        it.copy(
          healthCheckMessage = validated.exceptionOrNull()?.message ?: "URL REST inválida",
          healthCheckLatencyMs = null,
        )
      }
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(healthCheckMessage = "Probando /health…", healthCheckLatencyMs = null) }
      val res = TelemetryRestClient.checkHealth(validated.getOrThrow(), sec.certSha256Pin)
      res.onSuccess { ms ->
        _uiState.update {
          it.copy(
            healthCheckMessage = "Backend F6 operativo (/health OK en $ms ms)",
            healthCheckLatencyMs = ms,
          )
        }
        recordAudit("HEALTH_OK", "${validated.getOrThrow()}/health (${ms}ms)")
      }.onFailure { err ->
        _uiState.update {
          it.copy(
            healthCheckMessage = "Sin respuesta de /health: ${err.localizedMessage ?: "error"}",
            healthCheckLatencyMs = null,
          )
        }
        recordAudit("HEALTH_FAIL", "${validated.getOrThrow()}/health: ${err.message}")
      }
    }
  }

  fun grantPdfUploadConsent() {
    viewModelScope.launch {
      securityStore.grantPdfConsent()
      _uiState.update {
        it.copy(securitySettings = it.securitySettings.copy(pdfUploadConsentGranted = true))
      }
      recordAudit("PDF_CONSENT", "Usuario aprobó envío puntual de láminas PDF a Gemini AI Logic")
    }
  }

  fun recordAudit(category: String, detail: String, actor: String = "Ingeniero") {
    viewModelScope.launch {
      val event =
        AuditEventRecord(
          id = "aud_${System.currentTimeMillis()}_${category.take(4)}",
          timestampIso = DemoTelemetryGenerator.nowIso(),
          category = category,
          actor = actor,
          detail = detail,
        )
      val updated = securityStore.appendAuditEvent(event)
      _uiState.update {
        it.copy(securitySettings = it.securitySettings.copy(auditLog = updated))
      }
    }
  }

  fun exportAuditCsv(): String = securityStore.exportAuditCsv(_uiState.value.securitySettings.auditLog)

  private fun persistAlarmsAsync(events: List<AlarmEventRecord>) {
    viewModelScope.launch {
      runCatching { alarmStore.saveEvents(events) }
    }
  }

  private fun playShortAlarmToneIfAllowed() {
    val state = _uiState.value
    if (!state.securitySettings.alarmSoundEnabled) return
    if (System.currentTimeMillis() < state.silenceUntilEpochMs) return
    runCatching {
      val audioManager =
        getApplication<Application>().getSystemService(AudioManager::class.java)
      if (audioManager != null && audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
        val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60)
        tone.startTone(ToneGenerator.TONE_PROP_BEEP, 180)
        viewModelScope.launch {
          delay(240L)
          runCatching { tone.release() }
        }
      }
    }
  }
}
