package com.example.data

import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray

/**
 * Buffer circular local de 300 muestras por tag + cliente REST opcional para backend F6.
 */
class HistoryTelemetryRepository(private val capacityPerTag: Int = 300) {

  private val lock = Any()
  private val buffers = LinkedHashMap<String, ArrayDeque<TelemetrySample>>()

  fun recordSnapshot(telemetry: Map<String, TelemetryTagValue>, epochMs: Long) {
    synchronized(lock) {
      telemetry.values.forEach { tv ->
        appendSampleLocked(
          TelemetrySample(
            tag = tv.tag,
            timestampIso = tv.timestamp.ifBlank { DemoTelemetryGenerator.formatIso(epochMs) },
            timestampEpochMs = epochMs,
            value = tv.value,
            unit = tv.unit,
            alarm = tv.alarm,
          )
        )
      }
    }
  }

  fun recordSingle(tv: TelemetryTagValue, epochMs: Long) {
    synchronized(lock) {
      val parsedEpoch =
        DemoTelemetryGenerator.parseIsoToEpochMs(tv.timestamp) ?: epochMs
      appendSampleLocked(
        TelemetrySample(
          tag = tv.tag,
          timestampIso = tv.timestamp.ifBlank { DemoTelemetryGenerator.formatIso(parsedEpoch) },
          timestampEpochMs = parsedEpoch,
          value = tv.value,
          unit = tv.unit,
          alarm = tv.alarm,
        )
      )
    }
  }

  private fun appendSampleLocked(sample: TelemetrySample) {
    val deque = buffers.getOrPut(sample.tag) { ArrayDeque(capacityPerTag) }
    if (deque.size >= capacityPerTag) {
      deque.removeFirst()
    }
    deque.addLast(sample)
  }

  fun getSamples(tag: String, windowMinutes: Int? = null, nowEpochMs: Long = System.currentTimeMillis()): List<TelemetrySample> {
    synchronized(lock) {
      val list = buffers[tag]?.toList().orEmpty()
      if (windowMinutes == null) return list
      val cutoff = nowEpochMs - windowMinutes * 60_000L
      val filtered = list.filter { it.timestampEpochMs >= cutoff }
      return filtered.ifEmpty { list }
    }
  }

  fun getSparkline(tag: String, maxPoints: Int = 60): List<TelemetrySample> {
    synchronized(lock) {
      val list = buffers[tag]?.toList().orEmpty()
      return if (list.size <= maxPoints) list else list.takeLast(maxPoints)
    }
  }

  fun snapshotMap(tags: List<String>, windowMinutes: Int?): Map<String, List<TelemetrySample>> {
    val now = System.currentTimeMillis()
    return tags.associateWith { getSamples(it, windowMinutes, now) }
  }

  fun buildCsv(tags: List<String>, windowMinutes: Int?): String {
    val sb = StringBuilder("tag,ts,val,unit\n")
    val map = snapshotMap(tags, windowMinutes)
    tags.forEach { tag ->
      map[tag].orEmpty().forEach { sample ->
        val safeUnit = sample.unit.replace(",", " ")
        sb.append(sample.tag)
          .append(',')
          .append(sample.timestampIso)
          .append(',')
          .append(sample.value)
          .append(',')
          .append(safeUnit)
          .append('\n')
      }
    }
    return sb.toString()
  }
}

/**
 * Cliente REST opcional hacia el simulador/historiador del backend F6.
 *
 * Formato JSON esperado de GET /api/telemetry/history?tag=...&from=...&to=...:
 *   [{"ts": "2026-12-18T14:03:00Z", "val": 2510.0, "unit": "psig"}, ...]
 */
object TelemetryRestClient {

  fun buildHttpClient(baseUrl: String, certSha256Pin: String): OkHttpClient {
    val builder =
      OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
    val pin = SecurityValidator.normalizeSha256Pin(certSha256Pin)
    val host = SecurityValidator.extractHost(baseUrl)
    if (pin != null && host != null && baseUrl.startsWith("https://", ignoreCase = true)) {
      builder.certificatePinner(CertificatePinner.Builder().add(host, pin).build())
    }
    return builder.build()
  }

  suspend fun fetchHistory(
    baseUrl: String,
    certSha256Pin: String,
    tag: String,
    fromIso: String,
    toIso: String,
  ): Result<List<TelemetrySample>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val qTag = URLEncoder.encode(tag, "UTF-8")
        val qFrom = URLEncoder.encode(fromIso, "UTF-8")
        val qTo = URLEncoder.encode(toIso, "UTF-8")
        val url = "$cleanBase/api/telemetry/history?tag=$qTag&from=$qFrom&to=$qTo"
        val client = buildHttpClient(cleanBase, certSha256Pin)
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) {
            error("HTTP ${resp.code}: ${resp.message}")
          }
          val body = resp.body?.string().orEmpty()
          val arr = JSONArray(body)
          (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val ts = o.optString("ts", "")
            val valNum = o.optDouble("val", Double.NaN)
            if (valNum.isNaN()) return@mapNotNull null
            TelemetrySample(
              tag = tag,
              timestampIso = ts,
              timestampEpochMs =
                DemoTelemetryGenerator.parseIsoToEpochMs(ts) ?: System.currentTimeMillis(),
              value = valNum,
              unit = o.optString("unit", ""),
              alarm = o.optBoolean("alarm", false),
            )
          }
        }
      }
    }

  suspend fun checkHealth(baseUrl: String, certSha256Pin: String): Result<Long> =
    withContext(Dispatchers.IO) {
      runCatching {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val client = buildHttpClient(cleanBase, certSha256Pin)
        val req = Request.Builder().url("$cleanBase/health").get().build()
        val start = System.currentTimeMillis()
        client.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) error("HTTP ${resp.code}")
          System.currentTimeMillis() - start
        }
      }
    }
}
