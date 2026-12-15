package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DemoTelemetryGenerator
import com.example.data.EquipmentItem
import com.example.data.MqttConnectionState
import com.example.data.PlantRegistry
import com.example.data.PlantRegistryRepository
import com.example.data.PlantUnit
import com.example.data.SimulationMode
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
)

class PlantTwinViewModel(application: Application) : AndroidViewModel(application) {

  private val repository = PlantRegistryRepository(application.applicationContext)
  private val _uiState = MutableStateFlow(PlantTwinUiState())
  val uiState: StateFlow<PlantTwinUiState> = _uiState.asStateFlow()

  private var tickCounter = 0L
  private var cmdSeq = 0L

  init {
    loadUnit(PlantUnit.ALK_6800)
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
          _uiState.update { it.copy(telemetry = snapshot) }
        }
        delay(2000L)
      }
    }
  }

  fun loadUnit(unit: PlantUnit) {
    val registry = repository.loadRegistry(unit)
    val initialEq = registry.equipments.firstOrNull {
      it.tagDti == if (unit == PlantUnit.ALK_6800) "D-6803" else "D-2501"
    } ?: registry.equipments.firstOrNull()

    val initialSnapshot =
      DemoTelemetryGenerator.generateSnapshot(
        registry = registry,
        tick = tickCounter,
        mode = SimulationMode.DEMO_NORMAL,
        forcedAlarmEquipment = null,
      )

    _uiState.update {
      it.copy(
        currentUnit = unit,
        registry = registry,
        selectedZoneId = null,
        selectedEquipment = initialEq,
        simulationMode =
          if (it.mqttState == MqttConnectionState.CONNECTED) SimulationMode.MQTT_LIVE
          else SimulationMode.DEMO_NORMAL,
        forcedAlarmEquipment = null,
        telemetry = initialSnapshot,
        pendingFocusTag = initialEq?.tagDti,
      )
    }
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
    _uiState.update { it.copy(simulationMode = mode, telemetry = snapshot) }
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
    _uiState.update { it.copy(forcedAlarmEquipment = targetTag, telemetry = snapshot) }
  }

  fun openMqttDialog(show: Boolean) {
    _uiState.update { it.copy(showMqttDialog = show) }
  }

  fun connectMqtt(wsUrl: String, username: String, password: String) {
    val cmd =
      MqttConnectCommand(
        id = ++cmdSeq,
        wsUrl = wsUrl.trim(),
        username = username.trim(),
        password = password,
      )
    _uiState.update {
      it.copy(
        showMqttDialog = false,
        pendingMqttCommand = cmd,
        mqttState = MqttConnectionState.CONNECTING,
        mqttStatusDetail = "Conectando a ${cmd.wsUrl}…",
      )
    }
  }

  fun clearPendingMqttCommand() {
    _uiState.update { it.copy(pendingMqttCommand = null) }
  }

  fun disconnectMqtt() {
    _uiState.update {
      it.copy(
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
      val ts = payload.optString("ts", "")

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
      _uiState.update { state ->
        state.copy(telemetry = state.telemetry + (tag to updated))
      }
    } catch (_: Exception) {
      // Ignore malformed MQTT payload
    }
  }
}
