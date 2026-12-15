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
