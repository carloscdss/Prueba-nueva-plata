package com.example.data

enum class PlantUnit(
  val code: String,
  val displayName: String,
  val assetPath: String,
  val subtitle: String,
) {
  ALK_6800(
    code = "ALK-6800",
    displayName = "Alquilación 6800-S",
    assetPath = "data/alk6800_registry.json",
    subtitle = "23 láminas DTI · 6800-1-50-0001 a 0034",
  ),
  HDT_2500(
    code = "HDT-2500",
    displayName = "Hidrotratamiento HDT-2500",
    assetPath = "data/hdt2500_registry.json",
    subtitle = "15 láminas DTI · 2500-1-50-0001 a 0015",
  ),
}

data class ZoneInfo(
  val id: String,
  val description: String,
  val bbox: List<Double>,
)

data class EquipmentGeometry(
  val primitive: String,
  val diameterM: Double? = null,
  val heightM: Double? = null,
  val lengthM: Double? = null,
  val widthM: Double? = null,
  val depthM: Double? = null,
  val stackHeightM: Double? = null,
)

data class NozzleSpec(
  val elevM: Double,
  val side: String,
  val dnIn: Int,
)

data class EquipmentDetail(
  val platformsM: List<Double> = emptyList(),
  val ladder: Boolean? = null,
  val nozzles: List<NozzleSpec> = emptyList(),
)

data class EquipmentItem(
  val tagDti: String,
  val alias: String?,
  val type: String,
  val lamina: String,
  val zone: String,
  val function: String,
  val posX: Double,
  val posY: Double,
  val posZ: Double,
  val elevationM: Double,
  val geometry: EquipmentGeometry,
  val instruments: List<String>,
  val mqttTopic: String,
  val detail: EquipmentDetail? = null,
)

data class PipeLine(
  val id: String,
  val from: String,
  val to: String,
  val diameterIn: Int,
  val schedule: String,
  val service: String,
) {
  val isCarSealOpen: Boolean
    get() = service.contains("car-seal open", ignoreCase = true)
}

data class ControlLoop(
  val tag: String,
  val lamina: String,
  val equipment: String,
  val type: String,
  val description: String,
)

data class SafetyInterlock(
  val tag: String,
  val lamina: String,
  val trigger: String,
  val action: String,
)

data class DtiSheet(
  val code: String,
  val title: String,
  val status: String,
  val equipments: List<String>,
)

data class PlantRegistry(
  val unit: PlantUnit,
  val refinery: String,
  val source: String,
  val engineers: String,
  val mqttPattern: String,
  val zones: List<ZoneInfo>,
  val equipments: List<EquipmentItem>,
  val pipes: List<PipeLine>,
  val controlLoops: List<ControlLoop>,
  val interlocks: List<SafetyInterlock>,
  val laminas: List<DtiSheet>,
)

data class TelemetryTagValue(
  val tag: String,
  val value: Double,
  val unit: String,
  val quality: String,
  val alarm: Boolean,
  val minAlarm: Double,
  val maxAlarm: Double,
  val timestamp: String,
)

data class TelemetrySample(
  val tag: String,
  val timestampIso: String,
  val timestampEpochMs: Long,
  val value: Double,
  val unit: String,
  val alarm: Boolean,
)

enum class AlarmPriority(val label: String) {
  ALTA("ALTA"),
  MEDIA("MEDIA"),
}

enum class AlarmState(val label: String) {
  ACTIVA("ACTIVA"),
  RECONOCIDA("RECONOCIDA"),
  RTN("RTN"),
}

data class AlarmEventRecord(
  val id: String,
  val unit: PlantUnit,
  val tag: String,
  val equipmentTag: String,
  val zone: String,
  val lamina: String,
  val value: Double,
  val unitStr: String,
  val minAlarm: Double,
  val maxAlarm: Double,
  val priority: AlarmPriority,
  val state: AlarmState,
  val activatedAtIso: String,
  val activatedAtEpochMs: Long,
  val rtnAtIso: String? = null,
  val ackAtIso: String? = null,
)

data class AuditEventRecord(
  val id: String,
  val timestampIso: String,
  val category: String,
  val actor: String,
  val detail: String,
)

enum class HistorySource(val label: String) {
  LOCAL("Local"),
  SERVER("Servidor"),
}

enum class SimulationMode(val label: String) {
  DEMO_NORMAL("Normal"),
  DEMO_REGEN("Regeneración"),
  MQTT_LIVE("MQTT en vivo"),
}

enum class MqttConnectionState {
  DISCONNECTED,
  CONNECTING,
  CONNECTED,
  ERROR,
}
