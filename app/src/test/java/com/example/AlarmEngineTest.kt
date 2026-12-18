package com.example

import com.example.data.AlarmEngine
import com.example.data.AlarmPriority
import com.example.data.AlarmState
import com.example.data.EquipmentGeometry
import com.example.data.EquipmentItem
import com.example.data.PlantRegistry
import com.example.data.PlantUnit
import com.example.data.TelemetryTagValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmEngineTest {

  private fun sampleRegistry(): PlantRegistry =
    PlantRegistry(
      unit = PlantUnit.HDT_2500,
      refinery = "El Palito",
      source = "DTI",
      engineers = "Auditado",
      mqttPattern = "refineria/elpalito/hdt2500/<zona>/<equipo>/<tag>",
      zones = emptyList(),
      equipments =
        listOf(
          EquipmentItem(
            tagDti = "D-2501",
            alias = "R-2501",
            type = "reactor",
            lamina = "2500-1-50-0003",
            zone = "Z3_HORNO_REACTOR",
            function = "Reactor HDT",
            posX = 0.0,
            posY = 0.0,
            posZ = 0.0,
            elevationM = 0.0,
            geometry = EquipmentGeometry(primitive = "cylinder_vertical"),
            instruments = listOf("PT-2501A", "TI-2504"),
            mqttTopic = "refineria/elpalito/hdt2500/Z3_HORNO_REACTOR/D-2501",
          )
        ),
      pipes = emptyList(),
      controlLoops = emptyList(),
      interlocks = emptyList(),
      laminas = emptyList(),
    )

  @Test
  fun `small deviation generates MEDIA and large deviation or bad quality generates ALTA`() {
    val registry = sampleRegistry()
    // Span = 100.0 (0..100). Exceso = 2.0 (< 5%) -> MEDIA; exceso = 8.0 (>= 5%) -> ALTA
    val telemetry =
      mapOf(
        "PT-2501A" to TelemetryTagValue("PT-2501A", 102.0, "psig", "alarm", true, 0.0, 100.0, "2026-12-18T00:00:00Z"),
        "TI-2504" to TelemetryTagValue("TI-2504", 108.0, "°C", "alarm", true, 0.0, 100.0, "2026-12-18T00:00:00Z"),
      )

    val res =
      AlarmEngine.evaluate(
        unit = PlantUnit.HDT_2500,
        registry = registry,
        telemetry = telemetry,
        existingEvents = emptyList(),
        nowIso = "2026-12-18T00:00:00Z",
        nowEpochMs = 1000L,
        usePayloadFlagsOnly = false,
      )

    assertEquals(2, res.newlyActivatedCount)
    assertEquals(AlarmPriority.MEDIA, res.events.first { it.tag == "PT-2501A" }.priority)
    assertEquals(AlarmPriority.ALTA, res.events.first { it.tag == "TI-2504" }.priority)
    assertTrue("D-2501" in res.activeEquipmentTags)

    val badQualityRes =
      AlarmEngine.evaluate(
        unit = PlantUnit.HDT_2500,
        registry = registry,
        telemetry =
          mapOf(
            "PT-2501A" to TelemetryTagValue("PT-2501A", 50.0, "psig", "bad", false, 0.0, 100.0, "2026-12-18T00:00:02Z")
          ),
        existingEvents = emptyList(),
        nowIso = "2026-12-18T00:00:02Z",
        nowEpochMs = 2000L,
        usePayloadFlagsOnly = true,
      )
    assertEquals(AlarmPriority.ALTA, badQualityRes.events.first().priority)
  }

  @Test
  fun `acknowledge transitions ACTIVA to RECONOCIDA and normalization transitions ACTIVA to RTN`() {
    val registry = sampleRegistry()
    val activeRes =
      AlarmEngine.evaluate(
        unit = PlantUnit.HDT_2500,
        registry = registry,
        telemetry =
          mapOf(
            "PT-2501A" to TelemetryTagValue("PT-2501A", 110.0, "psig", "alarm", true, 0.0, 100.0, "2026-12-18T00:00:00Z")
          ),
        existingEvents = emptyList(),
        nowIso = "2026-12-18T00:00:00Z",
        nowEpochMs = 1000L,
        usePayloadFlagsOnly = true,
      )

    val alarmId = activeRes.events.first().id
    val rtnRes =
      AlarmEngine.evaluate(
        unit = PlantUnit.HDT_2500,
        registry = registry,
        telemetry =
          mapOf(
            "PT-2501A" to TelemetryTagValue("PT-2501A", 50.0, "psig", "good", false, 0.0, 100.0, "2026-12-18T00:00:05Z")
          ),
        existingEvents = activeRes.events,
        nowIso = "2026-12-18T00:00:05Z",
        nowEpochMs = 5000L,
        usePayloadFlagsOnly = true,
      )

    val rtnEvent = rtnRes.events.first { it.id == alarmId }
    assertEquals(AlarmState.RTN, rtnEvent.state)
    assertNotNull(rtnEvent.rtnAtIso)

    val acked = AlarmEngine.acknowledge(rtnRes.events, alarmId, "2026-12-18T00:00:10Z")
    val ackEvent = acked.first { it.id == alarmId }
    assertEquals(AlarmState.RECONOCIDA, ackEvent.state)
    assertEquals("2026-12-18T00:00:10Z", ackEvent.ackAtIso)
  }
}
