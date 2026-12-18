package com.example.ai

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AlarmEventRecord
import com.example.data.AlarmState
import com.example.data.EquipmentItem
import com.example.data.PlantUnit
import com.example.data.SimulationMode
import com.example.data.TelemetryTagValue
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "ProcessAiViewModel"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val HIGH_THINKING_PRIMARY_TIMEOUT_MS = 45_000L
private const val HIGH_THINKING_FALLBACK_TIMEOUT_MS = 30_000L
private const val MAX_PDF_BYTES = 15 * 1024 * 1024

private val Context.aiChatDataStore by preferencesDataStore(name = "dti_ai_chat_prefs")
private val KEY_CHAT_MESSAGES = stringPreferencesKey("ai_chat_messages_json")

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES =
  listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
  )

data class AttachedPdfInfo(
  val id: String,
  val displayName: String,
  val sizeKb: Int,
)

data class ChatMessage(
  val id: String,
  val isUser: Boolean,
  val text: String,
  val isHighThinking: Boolean = false,
  val contextLabel: String? = null,
)

sealed interface AiStreamState {
  data object Idle : AiStreamState

  data object Loading : AiStreamState

  data class Streaming(val text: String) : AiStreamState

  data class Error(val message: String, val failedPrompt: String? = null) : AiStreamState
}

data class AiAssistantUiState(
  val messages: List<ChatMessage> = emptyList(),
  val streamState: AiStreamState = AiStreamState.Idle,
  val highThinkingEnabled: Boolean = false,
  val attachedPdfs: List<AttachedPdfInfo> = emptyList(),
  val attachError: String? = null,
)

class ProcessAiViewModel(application: Application) : AndroidViewModel(application) {

  private val attachedPdfBytes = LinkedHashMap<String, ByteArray>()

  // System prompt maestro (sincronizado con la PWA web en public/app.js)
  private val systemPromptText =
    """
    (a) ROL Y AUDIENCIA:
    Eres el Ingeniero Senior de Procesos, Instrumentación y Diagramas DTI (P&ID) del Complejo Refinador El Palito (PDVSA). Asesoras a ingenieros de automatización y operadores de planta mediante el gemelo digital DTI Twin 3D.

    (b) UNIDAD DE ALQUILACIÓN HF 6800-S (ALK-6800 · 23 láminas DTI 6800-1-50-0001 a 0034):
    - Z1 Almacenamiento Ácido: D-6801 (150 psig/120 °F), D-6801A, bombas G-6801A/B (100 GPM).
    - Z2/Z3 Reacción Tren A y Tren B: Reactores D-6803/D-6804 (Tren A, bomba G-6802 1470 GPM, asentador D-6807 10'x35') y D-6805/D-6806 (Tren B, bombas G-6803A/B, asentador D-6808). Control interfase ácido/HC con LIC-6807/LIC-6808 y densímetro DI-6807.
    - Z4 Regeneración Ácido y KOH: D-6809, E-6801, D-6812 (alquilato KOH), D-6811 (butano KOH).
    - Z5 Despojador Isobutano: Torre D-6810 (78 platos, lámina 0009), rehervidores E-6802A/B, desobrecalentador M-6801, condensadores E-6805/E-6806, recibidor D-6813, bombas G-6806A/B.
    - Z6 Depropanizadora: D-6814, aeroenfriador E-6808, torre D-6815, rehervidor E-6811, recibidor D-6816, despojador ácido D-6817, tratadores alúmina D-6819/D-6820, KOH propano D-6818.
    - Z7 Neutralización y Alivio: D-6821/D-6822 (polímeros), tambor KOH D-6823, lavador gases alivio ácido D-6824 (cabezal 30" R-1804 A car-seal open, cabezal no ácido 16" R-1811 M), regenerador cal D-6826, tanquilla D-6829 (AI-6829 pH).
    - Z8 Servicios y Purga: D-6827/D-6828, M-6802 A/B, casetas emergencia HF S-6801..S-6803.

    (c) UNIDAD DE HIDROTRATAMIENTO DE NAFTA HDT-2500 (Complejo BTX · 15 láminas DTI 2500-1-50-0001 a 0015):
    - Tags auditados OBLIGATORIOS: la unidad es HDT-2500 (NUNCA HDT-2501). D-2501 = reactor de hidrotratamiento (alias R-2501, lámina 0003, PT-2501A 2510 psig, TI-2504 340 °C -> TI-2505 378 °C, XT-2573, PDIT-2502). B-2501 = horno de carga (lámina 0003, 8 quemadores, TG-5011 720 °C, corte SD-B2501 > 850 °C en lámina 0014). B-2502 = horno rehervidor de D-2503 en lámina 2500-1-50-0007 (NO es M-2501; TG-5012 680 °C, corte SD-B2502 > 800 °C). M-2500 = filtro/tambor de carga (lámina 0002). D-2502 = tambor flash HP (lámina 0004, PT-283 480 psig, LT-7603 62 %) con lazo split-range PIC-283A/B: en modo Normal PIC-283A recircula H2 vía D-2506 y compresores G-2510A/B (lámina 0005); en modo Regeneración PIC-283B purga a antorcha por cabezal 24" HP-31X (válvulas car-seal open, lámina 0009). D-2503 = torre despojadora (lámina 0006, TI-2510 165 °C cima / TI-2511 235 °C fondo). G-2510A/B = compresores reciclo H2 (láminas 0005/0010/0011).

    (d) REGLA DE SEGURIDAD OT (IEC 62443):
    El gemelo digital opera estrictamente en DMZ de solo lectura (Zona 3). NUNCA envía comandos de escritura ni modifica setpoints o válvulas en PLCs de campo. Toda maniobra real debe ejecutarse únicamente en el HMI certificado de sala de control.

    (e) ESTILO Y ESTRUCTURA DE RESPUESTA:
    Responde SIEMPRE en español técnico, citando los tags de equipo/instrumento y los códigos de lámina DTI exactos. Estructura la respuesta usando el formato:
    - **Hallazgo**: diagnóstico claro (causa -> efecto).
    - **Evidencia**: tags, valores actuales, límites o detalles de la lámina PDF adjunta.
    - **Acción recomendada**: verificación o procedimiento operativo en sala de control.
    En modo estándar usa máximo 250 palabras. Cuando el usuario active Pensamiento Profundo o solicite análisis detallado, puedes extenderte hasta 600 palabras e incluir un Árbol de Causas estructurado.
    """.trimIndent()

  private val systemPrompt = content { text(systemPromptText) }

  private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
    Firebase.ai.generativeModel(
      modelName = modelName,
      systemInstruction = systemPrompt,
      generationConfig =
        generationConfig {
          thinkingConfig = thinkingConfig { thinkingLevel = level }
        },
    )

  private val standardPrimaryModel by lazy {
    createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
  }

  private val standardFallbackModel by lazy {
    createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
  }

  private val deepThinkingPrimaryModel by lazy {
    createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.HIGH)
  }

  private val deepThinkingFallbackModel by lazy {
    createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MEDIUM)
  }

  private val history = mutableListOf<Content>()
  private var messageSeq = 0

  private val defaultWelcomeMessage =
    ChatMessage(
      id = "welcome",
      isUser = false,
      text =
        "Asistente de Procesos DTI listo. Puedes adjuntar láminas DTI en PDF, consultar por equipos o revisar las alarmas activas de ALK-6800 (23 láminas) y HDT-2500 (15 láminas).",
    )

  private val _uiState =
    MutableStateFlow(AiAssistantUiState(messages = listOf(defaultWelcomeMessage)))
  val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      val saved = loadSavedMessages()
      if (saved.isNotEmpty()) {
        history.clear()
        saved.drop(1).forEach { msg ->
          val role = if (msg.isUser) "user" else "model"
          history.add(content(role) { text(msg.text) })
        }
        messageSeq = saved.size + 1
        _uiState.update { it.copy(messages = saved) }
      }
    }
  }

  fun setHighThinking(enabled: Boolean) {
    _uiState.update { it.copy(highThinkingEnabled = enabled) }
  }

  fun clearAttachError() {
    _uiState.update { it.copy(attachError = null) }
  }

  fun attachPdf(
    uri: Uri,
    onAttachedAudit: (String) -> Unit = {},
  ) {
    viewModelScope.launch {
      val ctx = getApplication<Application>()
      val loaded =
        withContext(Dispatchers.IO) {
          runCatching {
            val resolver = ctx.contentResolver
            var displayName = "lamina_dti.pdf"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
              if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) displayName = c.getString(idx) ?: displayName
              }
            }
            val bytes =
              resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("No se pudo leer el archivo PDF seleccionado.")
            if (bytes.isEmpty()) error("El archivo PDF está vacío.")
            if (bytes.size > MAX_PDF_BYTES) {
              error("La lámina supera el límite de 15 MB (${bytes.size / (1024 * 1024)} MB).")
            }
            displayName to bytes
          }
        }
      loaded.onSuccess { (name, bytes) ->
        val id = "pdf_${++messageSeq}"
        attachedPdfBytes[id] = bytes
        val info =
          AttachedPdfInfo(
            id = id,
            displayName = name,
            sizeKb = (bytes.size / 1024).coerceAtLeast(1),
          )
        _uiState.update {
          it.copy(
            attachedPdfs = it.attachedPdfs + info,
            attachError = null,
          )
        }
        onAttachedAudit("$name (${info.sizeKb} KB)")
      }.onFailure { err ->
        _uiState.update {
          it.copy(attachError = err.localizedMessage ?: "Error al adjuntar lámina PDF.")
        }
      }
    }
  }

  fun removeAttachedPdf(pdfId: String) {
    attachedPdfBytes.remove(pdfId)
    _uiState.update { state ->
      state.copy(attachedPdfs = state.attachedPdfs.filterNot { it.id == pdfId })
    }
  }

  fun clearChat() {
    history.clear()
    val resetList =
      listOf(
        ChatMessage(
          id = "welcome_${++messageSeq}",
          isUser = false,
          text =
            "Conversación reiniciada. Selecciona un equipo, adjunta una lámina PDF o escribe tu consulta técnica sobre ALK-6800 o HDT-2500.",
        )
      )
    _uiState.update {
      it.copy(
        messages = resetList,
        streamState = AiStreamState.Idle,
      )
    }
    saveMessagesAsync(resetList)
  }

  fun sendMessage(
    userPrompt: String,
    unit: PlantUnit,
    selectedEquipment: EquipmentItem?,
    telemetry: Map<String, TelemetryTagValue>,
    simulationMode: SimulationMode = SimulationMode.DEMO_NORMAL,
    alarms: List<AlarmEventRecord> = emptyList(),
    onResponseAudit: (String) -> Unit = {},
  ) {
    val cleanPrompt = userPrompt.trim()
    if (cleanPrompt.isBlank()) return
    if (_uiState.value.streamState is AiStreamState.Loading ||
      _uiState.value.streamState is AiStreamState.Streaming
    ) {
      return
    }

    val useHighThinking = _uiState.value.highThinkingEnabled
    val pdfNames = _uiState.value.attachedPdfs.map { it.displayName }
    val contextSummary =
      buildPlantContextHeader(
        unit = unit,
        eq = selectedEquipment,
        telemetry = telemetry,
        simulationMode = simulationMode,
        alarms = alarms,
        attachedPdfNames = pdfNames,
      )
    val contextLabel =
      buildString {
        append(unit.code)
        if (selectedEquipment != null) append(" · ${selectedEquipment.tagDti}")
        if (pdfNames.isNotEmpty()) append(" · ${pdfNames.size} PDF")
      }

    val userMsg =
      ChatMessage(
        id = "u_${++messageSeq}",
        isUser = true,
        text = cleanPrompt,
        isHighThinking = useHighThinking,
        contextLabel = contextLabel,
      )

    val updatedBeforeSend = _uiState.value.messages + userMsg
    _uiState.update {
      it.copy(
        messages = updatedBeforeSend,
        streamState = AiStreamState.Loading,
      )
    }
    saveMessagesAsync(updatedBeforeSend)

    val depthInstruction =
      if (useHighThinking) {
        "Modo Pensamiento Profundo activo: máximo 600 palabras, incluye Hallazgo, Evidencia, Acción recomendada y un Árbol de Causas."
      } else {
        "Modo estándar: máximo 250 palabras usando Hallazgo / Evidencia / Acción recomendada."
      }
    val enrichedPrompt =
      "$contextSummary\n$depthInstruction\n\nConsulta del ingeniero: $cleanPrompt"

    val pdfPayloads = attachedPdfBytes.values.toList()
    val userContent =
      content("user") {
        pdfPayloads.forEach { pdfBytes ->
          inlineData(pdfBytes, "application/pdf")
        }
        text(enrichedPrompt)
      }

    viewModelScope.launch {
      try {
        val ctx = getApplication<Application>()
        val firebaseApp =
          FirebaseApp.getApps(ctx).firstOrNull() ?: FirebaseApp.initializeApp(ctx)
        if (firebaseApp == null) {
          _uiState.update {
            it.copy(
              streamState =
                AiStreamState.Error(
                  message =
                    "Firebase no está inicializado en este APK (falta app/google-services.json al compilar en GitHub). Configura el secreto GOOGLE_SERVICES_JSON_B64 en GitHub Actions.",
                  failedPrompt = cleanPrompt,
                )
            )
          }
          return@launch
        }
        val replyText =
          runWithFallback(useHighThinking = useHighThinking) { model ->
            val chat = model.startChat(history = history.toList())
            val buffer = StringBuilder()
            chat.sendMessageStream(userContent).collect { chunk ->
              val delta = chunk.text
              if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
                _uiState.update { it.copy(streamState = AiStreamState.Streaming(buffer.toString())) }
              }
            }
            buffer.toString()
          }

        if (replyText.isNotBlank()) {
          // Guardamos solo la parte textual en el historial de turnos para evitar reenviar MBs en cada mensaje
          history.add(content("user") { text(enrichedPrompt) })
          history.add(content("model") { text(replyText) })
          if (BuildConfig.DEBUG) {
            Log.d(TAG, "Gemini reply (${replyText.length} chars, highThinking=$useHighThinking, pdfs=${pdfPayloads.size})")
          }
          if (replyText.length >= 400 || useHighThinking) {
            onResponseAudit("Consulta IA (${unit.code}, ${replyText.length} chars, high=$useHighThinking)")
          }
          val modelMsg =
            ChatMessage(
              id = "m_${++messageSeq}",
              isUser = false,
              text = replyText,
              isHighThinking = useHighThinking,
              contextLabel = contextLabel,
            )
          val finalMessages = _uiState.value.messages + modelMsg
          _uiState.update {
            it.copy(
              messages = finalMessages,
              streamState = AiStreamState.Idle,
            )
          }
          saveMessagesAsync(finalMessages)
        } else {
          _uiState.update {
            it.copy(
              streamState =
                AiStreamState.Error(
                  message = "El modelo devolvió una respuesta vacía.",
                  failedPrompt = cleanPrompt,
                )
            )
          }
        }
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "AI inference timed out after fallback", e)
        _uiState.update {
          it.copy(
            streamState =
              AiStreamState.Error(
                message = "Tiempo de espera agotado al consultar Gemini. Intenta de nuevo.",
                failedPrompt = cleanPrompt,
              )
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Gemini inference failed", e)
        _uiState.update {
          it.copy(
            streamState =
              AiStreamState.Error(
                message = e.localizedMessage ?: "Error al consultar Firebase AI Logic.",
                failedPrompt = cleanPrompt,
              )
          )
        }
      }
    }
  }

  private fun buildPlantContextHeader(
    unit: PlantUnit,
    eq: EquipmentItem?,
    telemetry: Map<String, TelemetryTagValue>,
    simulationMode: SimulationMode,
    alarms: List<AlarmEventRecord>,
    attachedPdfNames: List<String>,
  ): String {
    val sb = StringBuilder()
    sb.append(
      "[Contexto activo del Gemelo Digital: Unidad ${unit.code} (${unit.displayName}) | Modo: ${simulationMode.label}]"
    )

    val unitAlarms = alarms.filter { it.unit == unit }
    val activeAlarms = unitAlarms.filter { it.state == AlarmState.ACTIVA }
    if (activeAlarms.isNotEmpty()) {
      val activeSummary =
        activeAlarms.take(6).joinToString("; ") { al ->
          "${al.tag} en ${al.equipmentTag} [${al.priority.label}] = ${al.value} ${al.unitStr} (lím ${al.minAlarm}..${al.maxAlarm})"
        }
      sb.append("\nAlarmas ACTIVAS (${activeAlarms.size}): $activeSummary")
    } else {
      sb.append("\nAlarmas ACTIVAS: ninguna")
    }

    val recentEvents = unitAlarms.take(5)
    if (recentEvents.isNotEmpty()) {
      val recentStr =
        recentEvents.joinToString("; ") { al ->
          "${al.tag}(${al.equipmentTag}): ${al.state.label}/${al.priority.label} @ ${al.activatedAtIso}"
        }
      sb.append("\nÚltimos 5 eventos: $recentStr")
    }

    if (attachedPdfNames.isNotEmpty()) {
      sb.append("\nLáminas DTI adjuntas (PDF inline): ${attachedPdfNames.joinToString(", ")}")
    }

    if (eq != null) {
      sb.append("\nEquipo seleccionado: ${eq.tagDti}")
      if (!eq.alias.isNullOrBlank()) sb.append(" (${eq.alias})")
      sb.append(" | Lámina DTI: ${eq.lamina} | Zona: ${eq.zone}")
      sb.append("\nFunción: ${eq.function}")
      if (eq.instruments.isNotEmpty()) {
        val readings =
          eq.instruments.joinToString(", ") { inst ->
            val v = telemetry[inst]
            if (v != null) {
              val alarmFlag = if (v.alarm) " [ALARMA ${v.minAlarm}..${v.maxAlarm}]" else ""
              "$inst=${v.value} ${v.unit}$alarmFlag"
            } else {
              inst
            }
          }
        sb.append("\nInstrumentos y telemetría actual: $readings")
      }
    }
    return sb.toString()
  }

  private fun saveMessagesAsync(messages: List<ChatMessage>) {
    viewModelScope.launch(Dispatchers.IO) {
      runCatching {
        val arr = JSONArray()
        messages.takeLast(40).forEach { msg ->
          arr.put(
            JSONObject().apply {
              put("id", msg.id)
              put("isUser", msg.isUser)
              put("text", msg.text)
              put("isHighThinking", msg.isHighThinking)
              put("contextLabel", msg.contextLabel ?: JSONObject.NULL)
            }
          )
        }
        getApplication<Application>().aiChatDataStore.edit { prefs ->
          prefs[KEY_CHAT_MESSAGES] = arr.toString()
        }
      }
    }
  }

  private suspend fun loadSavedMessages(): List<ChatMessage> =
    withContext(Dispatchers.IO) {
      runCatching {
        val raw =
          getApplication<Application>().aiChatDataStore.data.first()[KEY_CHAT_MESSAGES]
            ?: return@runCatching emptyList()
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
          val o = arr.optJSONObject(i) ?: return@mapNotNull null
          val ctxLbl = o.optString("contextLabel").takeIf { it.isNotBlank() && it != "null" }
          ChatMessage(
            id = o.getString("id"),
            isUser = o.optBoolean("isUser", false),
            text = o.optString("text", ""),
            isHighThinking = o.optBoolean("isHighThinking", false),
            contextLabel = ctxLbl,
          )
        }
      }.getOrDefault(emptyList())
    }

  private fun isTransientAiFailure(e: Exception): Boolean {
    if (e is RequestTimeoutException || e is QuotaExceededException) {
      return true
    }
    if (e is ServerException) {
      val message = e.message.orEmpty().lowercase()
      if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
        return false
      }
      return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
        TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
    }
    return false
  }

  private suspend fun <T> runWithFallback(
    useHighThinking: Boolean,
    block: suspend (GenerativeModel) -> T,
  ): T {
    val primary = if (useHighThinking) deepThinkingPrimaryModel else standardPrimaryModel
    val fallback = if (useHighThinking) deepThinkingFallbackModel else standardFallbackModel
    val primaryTimeout = if (useHighThinking) HIGH_THINKING_PRIMARY_TIMEOUT_MS else PRIMARY_TIMEOUT_MS
    val fallbackTimeout =
      if (useHighThinking) HIGH_THINKING_FALLBACK_TIMEOUT_MS else FALLBACK_TIMEOUT_MS

    try {
      return withTimeout(primaryTimeout) { block(primary) }
    } catch (e: TimeoutCancellationException) {
      currentCoroutineContext().ensureActive()
      Log.w(TAG, "Primary model timed out after ${primaryTimeout}ms; falling back", e)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!isTransientAiFailure(e)) {
        throw e
      }
      Log.w(TAG, "Primary model hit transient error; falling back", e)
    }
    return withTimeout(fallbackTimeout) { block(fallback) }
  }
}
