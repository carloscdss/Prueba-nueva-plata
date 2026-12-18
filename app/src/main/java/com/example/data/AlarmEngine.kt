package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

private val Context.alarmDataStore by preferencesDataStore(name = "dti_alarms_prefs")
private val KEY_ALARM_EVENTS_JSON = stringPreferencesKey("alarm_events_json")

data class AlarmEvaluationResult(
  val events: List<AlarmEventRecord>,
  val newlyActivatedCount: Int,
  val activeEquipmentTags: Set<String>,
)

/**
 * Motor determinístico de alarmas alineado a ISA-18.2 (sin shelving ni silenciado permanente).
 */
object AlarmEngine {

  private const val MAX_HISTORY = 200

  fun evaluate(
    unit: PlantUnit,
    registry: PlantRegistry,
    telemetry: Map<String, TelemetryTagValue>,
    existingEvents: List<AlarmEventRecord>,
    nowIso: String,
    nowEpochMs: Long,
    usePayloadFlagsOnly: Boolean,
  ): AlarmEvaluationResult {
    val eqByInstrument = HashMap<String, EquipmentItem>()
    registry.equipments.forEach { eq ->
      eq.instruments.forEach { inst -> eqByInstrument[inst] = eq }
    }

    val mutable = existingEvents.toMutableList()
    var newlyActivated = 0

    telemetry.values.forEach { tv ->
      val isBadQuality = tv.quality.equals("bad", ignoreCase = true)
      val isPayloadAlarm = tv.alarm || tv.quality.equals("alarm", ignoreCase = true)
      val isOutOfLimits =
        if (usePayloadFlagsOnly) false
        else tv.value < tv.minAlarm || tv.value > tv.maxAlarm

      val inAlarm = isBadQuality || isPayloadAlarm || isOutOfLimits
      val eq = eqByInstrument[tv.tag]
      val eqTag = eq?.tagDti ?: "SISTEMA"
      val zone = eq?.zone ?: "GENERAL"
      val lamina = eq?.lamina ?: ""

      // Último evento de este tag en esta unidad
      val existingIdx =
        mutable.indexOfFirst { it.unit == unit && it.tag == tv.tag }

      if (inAlarm) {
        val priority = computePriority(tv, isBadQuality)
        val current = existingIdx.takeIf { it >= 0 }?.let { mutable[it] }

        if (current != null &&
          (current.state == AlarmState.ACTIVA ||
            (current.state == AlarmState.RECONOCIDA && current.rtnAtIso == null))
        ) {
          val escalatedPriority =
            if (current.priority == AlarmPriority.ALTA || priority == AlarmPriority.ALTA) {
              AlarmPriority.ALTA
            } else {
              AlarmPriority.MEDIA
            }
          mutable[existingIdx] =
            current.copy(
              value = tv.value,
              priority = escalatedPriority,
            )
        } else {
          newlyActivated++
          val record =
            AlarmEventRecord(
              id = "${unit.name}_${tv.tag}_$nowEpochMs",
              unit = unit,
              tag = tv.tag,
              equipmentTag = eqTag,
              zone = zone,
              lamina = lamina,
              value = tv.value,
              unitStr = tv.unit,
              minAlarm = tv.minAlarm,
              maxAlarm = tv.maxAlarm,
              priority = priority,
              state = AlarmState.ACTIVA,
              activatedAtIso = nowIso,
              activatedAtEpochMs = nowEpochMs,
            )
          mutable.add(0, record)
        }
      } else if (existingIdx >= 0) {
        val current = mutable[existingIdx]
        if (current.state == AlarmState.ACTIVA) {
          mutable[existingIdx] =
            current.copy(
              state = AlarmState.RTN,
              value = tv.value,
              rtnAtIso = nowIso,
            )
        } else if (current.state == AlarmState.RECONOCIDA && current.rtnAtIso == null) {
          mutable[existingIdx] =
            current.copy(
              value = tv.value,
              rtnAtIso = nowIso,
            )
        }
      }
    }

    val trimmed = sortForDisplay(mutable).take(MAX_HISTORY)
    val activeEquipments =
      trimmed
        .filter { it.unit == unit && it.state == AlarmState.ACTIVA }
        .map { it.equipmentTag }
        .toSet()

    return AlarmEvaluationResult(
      events = trimmed,
      newlyActivatedCount = newlyActivated,
      activeEquipmentTags = activeEquipments,
    )
  }

  fun computePriority(tv: TelemetryTagValue, isBadQuality: Boolean): AlarmPriority {
    if (isBadQuality) return AlarmPriority.ALTA
    val span = abs(tv.maxAlarm - tv.minAlarm).takeIf { it > 0.0 } ?: 1.0
    val deviation =
      when {
        tv.value > tv.maxAlarm -> tv.value - tv.maxAlarm
        tv.value < tv.minAlarm -> tv.minAlarm - tv.value
        else -> 0.0
      }
    return if ((deviation / span) >= 0.05) AlarmPriority.ALTA else AlarmPriority.MEDIA
  }

  fun acknowledge(
    events: List<AlarmEventRecord>,
    alarmId: String,
    nowIso: String,
  ): List<AlarmEventRecord> =
    sortForDisplay(
      events.map { ev ->
        if (ev.id == alarmId && ev.state != AlarmState.RECONOCIDA) {
          ev.copy(state = AlarmState.RECONOCIDA, ackAtIso = nowIso)
        } else {
          ev
        }
      }
    )

  fun acknowledgeAll(
    events: List<AlarmEventRecord>,
    unitFilter: PlantUnit?,
    nowIso: String,
  ): List<AlarmEventRecord> =
    sortForDisplay(
      events.map { ev ->
        val matchesUnit = unitFilter == null || ev.unit == unitFilter
        if (matchesUnit && ev.state != AlarmState.RECONOCIDA) {
          ev.copy(state = AlarmState.RECONOCIDA, ackAtIso = nowIso)
        } else {
          ev
        }
      }
    )

  fun sortForDisplay(events: List<AlarmEventRecord>): List<AlarmEventRecord> =
    events.sortedWith(
      compareBy<AlarmEventRecord>(
        {
          when (it.state) {
            AlarmState.ACTIVA -> 0
            AlarmState.RTN -> 1
            AlarmState.RECONOCIDA -> 2
          }
        },
        { it.priority.ordinal },
        { -it.activatedAtEpochMs },
      )
    )
}

class AlarmHistoryStore(private val context: Context) {

  suspend fun loadEvents(): List<AlarmEventRecord> =
    runCatching {
      val prefs = context.alarmDataStore.data.first()
      val raw = prefs[KEY_ALARM_EVENTS_JSON] ?: return emptyList()
      val arr = JSONArray(raw)
      (0 until arr.length()).mapNotNull { idx ->
        val o = arr.optJSONObject(idx) ?: return@mapNotNull null
        val unit = runCatching { PlantUnit.valueOf(o.getString("unit")) }.getOrNull()
          ?: return@mapNotNull null
        val priority = runCatching { AlarmPriority.valueOf(o.getString("priority")) }
          .getOrDefault(AlarmPriority.MEDIA)
        val state = runCatching { AlarmState.valueOf(o.getString("state")) }
          .getOrDefault(AlarmState.RECONOCIDA)
        AlarmEventRecord(
          id = o.getString("id"),
          unit = unit,
          tag = o.getString("tag"),
          equipmentTag = o.optString("equipmentTag", ""),
          zone = o.optString("zone", ""),
          lamina = o.optString("lamina", ""),
          value = o.optDouble("value", 0.0),
          unitStr = o.optString("unitStr", ""),
          minAlarm = o.optDouble("minAlarm", 0.0),
          maxAlarm = o.optDouble("maxAlarm", 0.0),
          priority = priority,
          state = state,
          activatedAtIso = o.optString("activatedAtIso", ""),
          activatedAtEpochMs = o.optLong("activatedAtEpochMs", 0L),
          rtnAtIso = o.optString("rtnAtIso").takeIf { it.isNotBlank() && it != "null" },
          ackAtIso = o.optString("ackAtIso").takeIf { it.isNotBlank() && it != "null" },
        )
      }
    }.getOrDefault(emptyList())

  suspend fun saveEvents(events: List<AlarmEventRecord>) {
    val arr = JSONArray()
    events.take(200).forEach { ev ->
      arr.put(
        JSONObject().apply {
          put("id", ev.id)
          put("unit", ev.unit.name)
          put("tag", ev.tag)
          put("equipmentTag", ev.equipmentTag)
          put("zone", ev.zone)
          put("lamina", ev.lamina)
          put("value", ev.value)
          put("unitStr", ev.unitStr)
          put("minAlarm", ev.minAlarm)
          put("maxAlarm", ev.maxAlarm)
          put("priority", ev.priority.name)
          put("state", ev.state.name)
          put("activatedAtIso", ev.activatedAtIso)
          put("activatedAtEpochMs", ev.activatedAtEpochMs)
          put("rtnAtIso", ev.rtnAtIso ?: JSONObject.NULL)
          put("ackAtIso", ev.ackAtIso ?: JSONObject.NULL)
        }
      )
    }
    context.alarmDataStore.edit { prefs ->
      prefs[KEY_ALARM_EVENTS_JSON] = arr.toString()
    }
  }
}
