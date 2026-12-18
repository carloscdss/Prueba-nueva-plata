package com.example.data

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.sin
import org.json.JSONArray
import org.json.JSONObject

class PlantRegistryRepository(private val context: Context) {

  private val cache = mutableMapOf<PlantUnit, PlantRegistry>()

  fun loadRegistry(unit: PlantUnit): PlantRegistry {
    cache[unit]?.let { return it }

    val jsonString =
      context.assets.open(unit.assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
    val root = JSONObject(jsonString)
    val meta = root.optJSONObject("_meta") ?: JSONObject()

    val zonesObj = root.optJSONObject("zones") ?: JSONObject()
    val zones =
      zonesObj.keys().asSequence().toList().map { key ->
        val item = zonesObj.getJSONObject(key)
        val bboxArr = item.optJSONArray("bbox") ?: JSONArray()
        val bbox = (0 until bboxArr.length()).map { bboxArr.optDouble(it, 0.0) }
        ZoneInfo(
          id = key,
          description = item.optString("desc", key),
          bbox = bbox,
        )
      }

    val eqArr = root.optJSONArray("equipments") ?: JSONArray()
    val equipments =
      (0 until eqArr.length()).map { idx ->
        val eq = eqArr.getJSONObject(idx)
        val posArr = eq.optJSONArray("pos_xyz_m") ?: JSONArray()
        val geomObj = eq.optJSONObject("geometry") ?: JSONObject()
        val instArr = eq.optJSONArray("instruments") ?: JSONArray()
        val aliasVal = eq.opt("alias")
        val alias =
          if (aliasVal == null || aliasVal == JSONObject.NULL) null else aliasVal.toString()

        val detailObj = eq.optJSONObject("detail")
        val detail =
          detailObj?.let { dObj ->
            val platArr = dObj.optJSONArray("platforms_m") ?: JSONArray()
            val platforms = (0 until platArr.length()).map { i -> platArr.optDouble(i, 0.0) }
            val ladder = if (dObj.has("ladder") && !dObj.isNull("ladder")) dObj.optBoolean("ladder") else null
            val nozzlesArr = dObj.optJSONArray("nozzles") ?: JSONArray()
            val nozzles =
              (0 until nozzlesArr.length()).mapNotNull { i ->
                nozzlesArr.optJSONObject(i)?.let { n ->
                  NozzleSpec(
                    elevM = n.optDouble("elev_m", 1.0),
                    side = n.optString("side", "N"),
                    dnIn = n.optInt("dn_in", 4),
                  )
                }
              }
            EquipmentDetail(platformsM = platforms, ladder = ladder, nozzles = nozzles)
          }

        EquipmentItem(
          tagDti = eq.getString("tag_dti"),
          alias = alias?.takeIf { it.isNotBlank() },
          type = eq.optString("type", "vessel_vertical"),
          lamina = eq.optString("lamina", ""),
          zone = eq.optString("zone", ""),
          function = eq.optString("function", ""),
          posX = posArr.optDouble(0, 0.0),
          posY = posArr.optDouble(1, 0.0),
          posZ = posArr.optDouble(2, 0.0),
          elevationM = eq.optDouble("elevation_m", 0.0),
          geometry =
            EquipmentGeometry(
              primitive = geomObj.optString("primitive", "cylinder_vertical"),
              diameterM = geomObj.optDoubleOrNull("diameter_m"),
              heightM = geomObj.optDoubleOrNull("height_m"),
              lengthM = geomObj.optDoubleOrNull("length_m"),
              widthM = geomObj.optDoubleOrNull("w_m"),
              depthM = geomObj.optDoubleOrNull("d_m"),
              stackHeightM = geomObj.optDoubleOrNull("stack_h_m"),
            ),
          instruments = (0 until instArr.length()).map { instArr.getString(it) },
          mqttTopic = eq.optString("mqtt_topic", ""),
          detail = detail,
        )
      }

    val pipeArr = root.optJSONArray("pipes") ?: JSONArray()
    val pipes =
      (0 until pipeArr.length()).map { idx ->
        val p = pipeArr.getJSONObject(idx)
        PipeLine(
          id = p.getString("id"),
          from = p.getString("from"),
          to = p.getString("to"),
          diameterIn = p.optInt("diameter_in", 4),
          schedule = p.optString("schedule", ""),
          service = p.optString("service", ""),
        )
      }

    val loopArr = root.optJSONArray("control_loops_critical") ?: JSONArray()
    val controlLoops =
      (0 until loopArr.length()).map { idx ->
        val l = loopArr.getJSONObject(idx)
        ControlLoop(
          tag = l.getString("tag"),
          lamina = l.optString("lamina", ""),
          equipment = l.optString("equipment", ""),
          type = l.optString("type", ""),
          description = l.optString("description", ""),
        )
      }

    val sdArr = root.optJSONArray("interlocks_S/D") ?: JSONArray()
    val interlocks =
      (0 until sdArr.length()).map { idx ->
        val sd = sdArr.getJSONObject(idx)
        SafetyInterlock(
          tag = sd.getString("tag"),
          lamina = sd.optString("lamina", ""),
          trigger = sd.optString("trigger", ""),
          action = sd.optString("action", ""),
        )
      }

    val laminaObj = root.optJSONObject("lamina_index") ?: JSONObject()
    val laminas =
      laminaObj.keys().asSequence().toList().sorted().map { code ->
        val item = laminaObj.getJSONObject(code)
        val eqList = item.optJSONArray("equipments") ?: JSONArray()
        DtiSheet(
          code = code,
          title = item.optString("title", code),
          status = item.optString("status", "ok"),
          equipments = (0 until eqList.length()).map { eqList.getString(it) },
        )
      }

    val registry =
      PlantRegistry(
        unit = unit,
        refinery = meta.optString("refinery", "Complejo Refinador El Palito (PDVSA)"),
        source = meta.optString("source", unit.subtitle),
        engineers = meta.optString("engineers", ""),
        mqttPattern = meta.optString("mqtt_topic_pattern", ""),
        zones = zones,
        equipments = equipments,
        pipes = pipes,
        controlLoops = controlLoops,
        interlocks = interlocks,
        laminas = laminas,
      )
    cache[unit] = registry
    return registry
  }

  private fun JSONObject.optDoubleOrNull(key: String): Double? =
    if (has(key) && !isNull(key)) optDouble(key) else null
}

object DemoTelemetryGenerator {

  private val isoFormatter =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
      timeZone = TimeZone.getTimeZone("UTC")
    }

  @Synchronized
  fun nowIso(): String = isoFormatter.format(Date())

  @Synchronized
  fun formatIso(epochMs: Long): String = isoFormatter.format(Date(epochMs))

  @Synchronized
  fun parseIsoToEpochMs(iso: String): Long? =
    runCatching { isoFormatter.parse(iso)?.time }.getOrNull()

  private data class TagBaseline(
    val nominal: Double,
    val unit: String,
    val minAlarm: Double,
    val maxAlarm: Double,
    val amp: Double,
  )

  private val calibratedBaselines =
    mapOf(
      // HDT-2500 calibrated tags from Guia Rapida 2D+3D
      "PT-2501A" to TagBaseline(2510.0, "psig", 2100.0, 2750.0, 8.0),
      "TI-2504" to TagBaseline(340.0, "°C", 290.0, 385.0, 1.8),
      "TI-2505" to TagBaseline(378.0, "°C", 320.0, 420.0, 2.2),
      "PT-283" to TagBaseline(480.0, "psig", 410.0, 540.0, 3.5),
      "LT-7603" to TagBaseline(62.0, "%", 25.0, 85.0, 1.5),
      "PIC-283A" to TagBaseline(58.0, "% OP", 0.0, 100.0, 2.0),
      "PIC-283B" to TagBaseline(0.0, "% OP", 0.0, 100.0, 0.0),
      "TI-2510" to TagBaseline(165.0, "°C", 130.0, 200.0, 1.4),
      "TI-2511" to TagBaseline(235.0, "°C", 195.0, 270.0, 1.6),
      "TG-5011" to TagBaseline(720.0, "°C", 400.0, 850.0, 4.5),
      "TG-5012" to TagBaseline(680.0, "°C", 380.0, 800.0, 4.0),
      "XT-2573" to TagBaseline(96.5, "% Conv S", 88.0, 100.0, 0.3),
      "PDIT-2502" to TagBaseline(18.5, "psi", 5.0, 35.0, 0.6),
      "LT-7604" to TagBaseline(55.0, "%", 20.0, 85.0, 1.2),
      // ALK-6800 calibrated tags from 23 DTI sheets
      "PI-6801" to TagBaseline(148.0, "psig", 95.0, 165.0, 1.8),
      "LI-6801" to TagBaseline(54.0, "%", 20.0, 85.0, 1.2),
      "TI-6803" to TagBaseline(94.0, "°F", 70.0, 125.0, 1.1),
      "TI-6804" to TagBaseline(96.0, "°F", 70.0, 125.0, 1.0),
      "FI-6802" to TagBaseline(1470.0, "GPM", 1100.0, 1700.0, 12.0),
      "LT-6807" to TagBaseline(52.0, "%", 25.0, 80.0, 1.4),
      "DI-6807" to TagBaseline(0.89, "sg", 0.78, 0.96, 0.01),
      "LT-6808" to TagBaseline(50.0, "%", 25.0, 80.0, 1.3),
      "TI-6820" to TagBaseline(145.0, "°F", 110.0, 185.0, 1.5),
      "TI-6821" to TagBaseline(232.0, "°F", 190.0, 275.0, 1.6),
      "PI-6820" to TagBaseline(118.0, "psig", 85.0, 155.0, 1.4),
      "PI-6835" to TagBaseline(288.0, "psig", 220.0, 325.0, 2.0),
      "FI-6855" to TagBaseline(350.0, "GPM", 220.0, 440.0, 5.0),
      "AI-6829" to TagBaseline(11.4, "pH", 8.5, 13.5, 0.15),
    )

  fun generateSnapshot(
    registry: PlantRegistry,
    tick: Long,
    mode: SimulationMode,
    forcedAlarmEquipment: String?,
  ): Map<String, TelemetryTagValue> {
    val now = nowIso()
    val result = LinkedHashMap<String, TelemetryTagValue>()

    registry.equipments.forEachIndexed { eqIdx, eq ->
      val isForcedAlarm = forcedAlarmEquipment == eq.tagDti
      eq.instruments.forEachIndexed { instIdx, tag ->
        val base = baselineFor(tag, registry.unit)
        val phase = tick * 0.45 + eqIdx * 0.7 + instIdx * 1.1
        var value = base.nominal + sin(phase) * base.amp

        if (registry.unit == PlantUnit.HDT_2500 && mode == SimulationMode.DEMO_REGEN) {
          when (tag) {
            "PIC-283A" -> value = 0.0
            "PIC-283B" -> value = 42.0 + sin(phase) * 3.0
            "PT-283" -> value = 445.0 + sin(phase) * 4.0
            "TI-2504" -> value = 365.0 + sin(phase) * 2.0
          }
        }

        val isAlarm =
          if (isForcedAlarm && instIdx == 0) {
            value = base.maxAlarm * 1.07
            true
          } else {
            value < base.minAlarm || value > base.maxAlarm
          }

        result[tag] =
          TelemetryTagValue(
            tag = tag,
            value = (value * 10.0).toInt() / 10.0,
            unit = base.unit,
            quality = if (isAlarm) "alarm" else "good",
            alarm = isAlarm,
            minAlarm = base.minAlarm,
            maxAlarm = base.maxAlarm,
            timestamp = now,
          )
      }
    }
    return result
  }

  private fun baselineFor(tag: String, unit: PlantUnit): TagBaseline {
    calibratedBaselines[tag]?.let { return it }
    val upper = tag.uppercase(Locale.US)
    val isAlk = unit == PlantUnit.ALK_6800
    return when {
      upper.startsWith("PSV") || upper.startsWith("XOV") ->
        TagBaseline(0.0, "Cerrada", -1.0, 1.0, 0.0)
      upper.startsWith("PDIT") -> TagBaseline(14.5, "psi", 2.0, 30.0, 0.4)
      upper.startsWith("PT") || upper.startsWith("PI") || upper.startsWith("PIC") ->
        if (isAlk) TagBaseline(152.0, "psig", 80.0, 280.0, 1.5)
        else TagBaseline(465.0, "psig", 180.0, 750.0, 2.5)
      upper.startsWith("TG") -> TagBaseline(695.0, "°C", 350.0, 830.0, 3.0)
      upper.startsWith("TI") || upper.startsWith("TIC") ->
        if (isAlk) TagBaseline(145.0, "°F", 60.0, 320.0, 1.4)
        else TagBaseline(210.0, "°C", 60.0, 390.0, 1.5)
      upper.startsWith("LT") || upper.startsWith("LI") || upper.startsWith("LIC") ||
        upper.startsWith("LG") || upper.startsWith("LA") ->
        TagBaseline(55.0, "%", 20.0, 85.0, 1.2)
      upper.startsWith("FT") || upper.startsWith("FI") || upper.startsWith("FC") ->
        if (isAlk) TagBaseline(260.0, "GPM", 80.0, 900.0, 4.0)
        else TagBaseline(18500.0, "kg/h", 6000.0, 45000.0, 180.0)
      upper.startsWith("DI") -> TagBaseline(0.88, "sg", 0.72, 0.98, 0.01)
      upper.startsWith("AI") -> TagBaseline(10.8, "pH", 7.5, 13.5, 0.1)
      else -> TagBaseline(1.0, "OK", 0.0, 2.0, 0.0)
    }
  }
}
