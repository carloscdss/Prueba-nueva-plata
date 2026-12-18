package com.example.data

import android.content.Context
import android.util.Base64
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.net.URI
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

private val Context.securityDataStore by preferencesDataStore(name = "dti_security_prefs")

private val KEY_LAST_MQTT_URL = stringPreferencesKey("last_mqtt_url")
private val KEY_LAST_MQTT_USER = stringPreferencesKey("last_mqtt_username")
private val KEY_REST_BASE_URL = stringPreferencesKey("rest_base_url")
private val KEY_CERT_SHA256_PIN = stringPreferencesKey("cert_sha256_pin")
private val KEY_ALARM_SOUND_ENABLED = booleanPreferencesKey("alarm_sound_enabled")
private val KEY_PDF_CONSENT_GRANTED = booleanPreferencesKey("pdf_consent_granted")
private val KEY_AUDIT_LOG_JSON = stringPreferencesKey("audit_log_json")

data class SecuritySettings(
  val lastMqttUrl: String = "wss://192.168.1.50:9001/mqtt",
  val lastMqttUsername: String = "app_read",
  val restBaseUrl: String = "https://192.168.1.50",
  val certSha256Pin: String = "",
  val alarmSoundEnabled: Boolean = true,
  val pdfUploadConsentGranted: Boolean = false,
  val auditLog: List<AuditEventRecord> = emptyList(),
)

/**
 * Validadores puros IEC 62443 (URLs MQTT ws/wss, HTTPS REST y anclaje SHA-256).
 */
object SecurityValidator {

  fun validateBrokerUrl(raw: String): Result<String> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) {
      return Result.failure(IllegalArgumentException("La URL del broker no puede estar vacía."))
    }
    if (trimmed.any { it.isWhitespace() }) {
      return Result.failure(IllegalArgumentException("La URL no debe contener espacios."))
    }
    val uri =
      runCatching { URI(trimmed) }.getOrNull()
        ?: return Result.failure(IllegalArgumentException("URL malformada."))
    val scheme = uri.scheme?.lowercase()
    if (scheme != "wss" && scheme != "ws") {
      return Result.failure(IllegalArgumentException("Usa esquema wss:// (recomendado) o ws://."))
    }
    val host = uri.host
    if (host.isNullOrBlank()) {
      return Result.failure(IllegalArgumentException("Falta el host o dirección IP del broker."))
    }
    if (uri.port != -1 && uri.port !in 1..65535) {
      return Result.failure(IllegalArgumentException("Puerto inválido (debe ser 1..65535)."))
    }
    return Result.success(trimmed)
  }

  fun isUnencryptedWs(raw: String): Boolean = raw.trim().startsWith("ws://", ignoreCase = true)

  fun validateRestUrl(raw: String): Result<String> {
    val trimmed = raw.trim().trimEnd('/')
    if (trimmed.isEmpty()) {
      return Result.failure(IllegalArgumentException("La URL base REST está vacía."))
    }
    val uri =
      runCatching { URI(trimmed) }.getOrNull()
        ?: return Result.failure(IllegalArgumentException("URL REST malformada."))
    val scheme = uri.scheme?.lowercase()
    if (scheme != "https" && scheme != "http") {
      return Result.failure(IllegalArgumentException("La URL REST debe usar https:// o http://."))
    }
    if (uri.host.isNullOrBlank()) {
      return Result.failure(IllegalArgumentException("Falta el host del servidor backend."))
    }
    if (uri.port != -1 && uri.port !in 1..65535) {
      return Result.failure(IllegalArgumentException("Puerto REST inválido."))
    }
    return Result.success(trimmed)
  }

  fun extractHost(raw: String): String? = runCatching { URI(raw.trim()).host }.getOrNull()

  fun normalizeSha256Pin(raw: String): String? {
    val clean = raw.trim()
    if (clean.isEmpty()) return null
    if (clean.startsWith("sha256/", ignoreCase = true)) {
      val b64 = clean.substringAfter('/')
      return if (b64.length in 43..45) "sha256/$b64" else null
    }
    val hexOnly = clean.replace(":", "")
    if (hexOnly.length == 64 && hexOnly.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
      val bytes = ByteArray(32) { i -> hexOnly.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
      val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
      return "sha256/$b64"
    }
    return null
  }
}

/**
 * Almacén de preferencias de seguridad y bitácora de auditoría append-only.
 * Prohibido almacenar contraseñas MQTT: solo host y usuario.
 */
class SecurityPreferencesStore(private val context: Context) {

  suspend fun load(): SecuritySettings =
    runCatching {
      val p = context.securityDataStore.data.first()
      val auditRaw = p[KEY_AUDIT_LOG_JSON]
      val auditList = parseAuditJson(auditRaw)
      SecuritySettings(
        lastMqttUrl = p[KEY_LAST_MQTT_URL] ?: "wss://192.168.1.50:9001/mqtt",
        lastMqttUsername = p[KEY_LAST_MQTT_USER] ?: "app_read",
        restBaseUrl = p[KEY_REST_BASE_URL] ?: "https://192.168.1.50",
        certSha256Pin = p[KEY_CERT_SHA256_PIN] ?: "",
        alarmSoundEnabled = p[KEY_ALARM_SOUND_ENABLED] ?: true,
        pdfUploadConsentGranted = p[KEY_PDF_CONSENT_GRANTED] ?: false,
        auditLog = auditList,
      )
    }.getOrDefault(SecuritySettings())

  suspend fun saveMqttEndpoint(url: String, username: String) {
    context.securityDataStore.edit { p ->
      p[KEY_LAST_MQTT_URL] = url
      p[KEY_LAST_MQTT_USER] = username
    }
  }

  suspend fun saveBackendConfig(restBaseUrl: String, certSha256Pin: String) {
    context.securityDataStore.edit { p ->
      p[KEY_REST_BASE_URL] = restBaseUrl
      p[KEY_CERT_SHA256_PIN] = certSha256Pin
    }
  }

  suspend fun saveAlarmSoundEnabled(enabled: Boolean) {
    context.securityDataStore.edit { p -> p[KEY_ALARM_SOUND_ENABLED] = enabled }
  }

  suspend fun grantPdfConsent() {
    context.securityDataStore.edit { p -> p[KEY_PDF_CONSENT_GRANTED] = true }
  }

  suspend fun appendAuditEvent(event: AuditEventRecord): List<AuditEventRecord> {
    var updated: List<AuditEventRecord> = emptyList()
    context.securityDataStore.edit { p ->
      val current = parseAuditJson(p[KEY_AUDIT_LOG_JSON])
      // Append-only con retención circular de los 300 eventos más recientes
      updated = (current + event).takeLast(300)
      p[KEY_AUDIT_LOG_JSON] = serializeAuditJson(updated)
    }
    return updated
  }

  fun exportAuditCsv(events: List<AuditEventRecord>): String {
    val sb = StringBuilder("id,ts,category,actor,detail\n")
    events.forEach { ev ->
      val safeDetail = ev.detail.replace("\"", "\"\"")
      sb.append(ev.id)
        .append(',')
        .append(ev.timestampIso)
        .append(',')
        .append(ev.category)
        .append(',')
        .append(ev.actor)
        .append(',')
        .append('"')
        .append(safeDetail)
        .append('"')
        .append('\n')
    }
    return sb.toString()
  }

  private fun parseAuditJson(raw: String?): List<AuditEventRecord> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
      val arr = JSONArray(raw)
      (0 until arr.length()).mapNotNull { idx ->
        val o = arr.optJSONObject(idx) ?: return@mapNotNull null
        AuditEventRecord(
          id = o.getString("id"),
          timestampIso = o.optString("timestampIso", ""),
          category = o.optString("category", "INFO"),
          actor = o.optString("actor", "Operador"),
          detail = o.optString("detail", ""),
        )
      }
    }.getOrDefault(emptyList())
  }

  private fun serializeAuditJson(events: List<AuditEventRecord>): String {
    val arr = JSONArray()
    events.forEach { ev ->
      arr.put(
        JSONObject().apply {
          put("id", ev.id)
          put("timestampIso", ev.timestampIso)
          put("category", ev.category)
          put("actor", ev.actor)
          put("detail", ev.detail)
        }
      )
    }
    return arr.toString()
  }
}
