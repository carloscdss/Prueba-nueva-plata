package com.example.ai

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.EquipmentItem
import com.example.data.PlantUnit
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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "ProcessAiViewModel"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val HIGH_THINKING_PRIMARY_TIMEOUT_MS = 45_000L
private const val HIGH_THINKING_FALLBACK_TIMEOUT_MS = 30_000L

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
)

class ProcessAiViewModel(application: Application) : AndroidViewModel(application) {

  private val systemPrompt =
    content {
      text(
        """
        Eres el Ingeniero Senior de Procesos, Instrumentación y DTI (P&ID) del Complejo Refinador El Palito (PDVSA).
        Dominas dos unidades modeladas en el gemelo digital 3D:

        1) UNIDAD DE ALQUILACIÓN HF 6800-S (ALK-6800) - 23 láminas DTI (6800-1-50-0001 a 0034):
        - Z1 Almacenamiento Ácido: D-6801 (150 psig/120°F), D-6801A, bombas G-6801A/B (100 GPM).
        - Z2/Z3 Reacción Tren A y Tren B: Reactores de alquilación D-6803/D-6804 (Tren A, bomba G-6802 1470 GPM, asentador D-6807 10'x35') y D-6805/D-6806 (Tren B, bombas G-6803A/B, asentador D-6808). Relación HC/Ácido y control de interfase LIC-6807/6808 + DI-6807.
        - Z4 Regeneración Ácido & KOH: D-6809, E-6801, D-6812 (Alquilato KOH), D-6811 (Butano KOH).
        - Z5 Despojador Isobutano: Torre D-6810 (78 platos), rehervidores E-6802A/B, desobrecalentador M-6801, condensadores E-6805/E-6806, recibidor D-6813, bombas G-6806A/B.
        - Z6 Depropanizadora: D-6814, aeroenfriador E-6808, torre D-6815, rehervidor E-6811, recibidor D-6816, despojador ácido D-6817, tratadores alúmina D-6819/D-6820, KOH propano D-6818.
        - Z7 Neutralización & Alivio: D-6821/D-6822 (polímeros), tambor KOH D-6823, lavador gases alivio ácido D-6824 (cabezal 30" R 1804 A car-seal open, cabezal no ácido 16" R 1811 M), regenerador cal D-6826, tanquilla concreto D-6829 (AI-6829 pH).
        - Z8 Servicios & Purga: Tambores condensado D-6827/28, alquilato lavado M-6802 A/B, casetas emergencia HF S-6801..S-6803.

        2) UNIDAD DE HIDROTRATAMIENTO DE NAFTA HDT-2500 - 15 láminas DTI (2500-1-50-0001 a 0015):
        - Tags auditados obligatorios: D-2501 (reactor HDT, alias R-2501, PT-2501A 2510 psig, TI-2504 340°C -> TI-2505 378°C), B-2502 (horno rehervidor en lámina 0007, NO M-2501), M-2500 (filtro carga en lámina 0002), unidad HDT-2500 (NO HDT-2501).
        - Lazo crítico split-range PIC-283A/B en tambor flash HP D-2502 (480 psig, LT-7603 62%): modo Normal recircula H2 con PIC-283A vía D-2506 y compresores G-2510A/B; modo Regeneración purga a antorcha con PIC-283B por cabezal 24" HP-31X (válvulas car-seal open).
        - Horno de carga B-2501 (TG-5011 720°C, corte SD-B2501 >850°C), torre despojadora D-2503 (TI-2510 165°C cima / TI-2511 235°C fondo), rehervidor B-2502 (TG-5012 680°C, corte SD-B2502 >800°C).

        REGLA DE SEGURIDAD OT (IEC 62443):
        El gemelo digital opera estrictamente en DMZ de solo lectura (Zona 3). NUNCA envía comandos de escritura ni cambia setpoints en PLCs de campo. Cualquier maniobra se realiza en el HMI certificado de sala de control.

        Responde en español técnico claro, conciso y accionable, citando siempre tags DTI y números de lámina exactos.
        """.trimIndent()
      )
    }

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

  private val _uiState =
    MutableStateFlow(
      AiAssistantUiState(
        messages =
          listOf(
            ChatMessage(
              id = "welcome",
              isUser = false,
              text =
                "Asistente de Procesos DTI listo. Puedo analizar lazos de control, enclavamientos S/D, balances y fallas de ALK-6800 (23 láminas) y HDT-2500. Activa el modo Pensamiento Profundo para diagnósticos complejos de causa raíz.",
            )
          )
      )
    )
  val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

  fun setHighThinking(enabled: Boolean) {
    _uiState.update { it.copy(highThinkingEnabled = enabled) }
  }

  fun clearChat() {
    history.clear()
    _uiState.update {
      AiAssistantUiState(
        highThinkingEnabled = it.highThinkingEnabled,
        messages =
          listOf(
            ChatMessage(
              id = "welcome_${++messageSeq}",
              isUser = false,
              text =
                "Conversación reiniciada. Selecciona un equipo en el visor 3D o escribe tu consulta técnica sobre ALK-6800 o HDT-2500.",
            )
          ),
      )
    }
  }

  fun sendMessage(
    userPrompt: String,
    unit: PlantUnit,
    selectedEquipment: EquipmentItem?,
    telemetry: Map<String, TelemetryTagValue>,
  ) {
    val cleanPrompt = userPrompt.trim()
    if (cleanPrompt.isBlank()) return
    if (_uiState.value.streamState is AiStreamState.Loading ||
      _uiState.value.streamState is AiStreamState.Streaming
    ) {
      return
    }

    val useHighThinking = _uiState.value.highThinkingEnabled
    val contextSummary = buildPlantContextHeader(unit, selectedEquipment, telemetry)
    val contextLabel =
      if (selectedEquipment != null) "${unit.code} · ${selectedEquipment.tagDti}" else unit.code

    val userMsg =
      ChatMessage(
        id = "u_${++messageSeq}",
        isUser = true,
        text = cleanPrompt,
        isHighThinking = useHighThinking,
        contextLabel = contextLabel,
      )

    _uiState.update {
      it.copy(
        messages = it.messages + userMsg,
        streamState = AiStreamState.Loading,
      )
    }

    val enrichedPrompt = "$contextSummary\n\nConsulta del ingeniero: $cleanPrompt"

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
                    "Firebase no está inicializado en este APK (falta app/google-services.json al compilar en GitHub). Exporta el proyecto completo o configura el secreto GOOGLE_SERVICES_JSON_B64 en GitHub Actions.",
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
            chat.sendMessageStream(enrichedPrompt).collect { chunk ->
              val delta = chunk.text
              if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
                _uiState.update { it.copy(streamState = AiStreamState.Streaming(buffer.toString())) }
              }
            }
            buffer.toString()
          }

        if (replyText.isNotBlank()) {
          history.add(content("user") { text(enrichedPrompt) })
          history.add(content("model") { text(replyText) })
          if (BuildConfig.DEBUG) {
            Log.d(TAG, "Gemini reply received (${replyText.length} chars, highThinking=$useHighThinking)")
          }
          val modelMsg =
            ChatMessage(
              id = "m_${++messageSeq}",
              isUser = false,
              text = replyText,
              isHighThinking = useHighThinking,
              contextLabel = contextLabel,
            )
          _uiState.update {
            it.copy(
              messages = it.messages + modelMsg,
              streamState = AiStreamState.Idle,
            )
          }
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
  ): String {
    val sb = StringBuilder()
    sb.append("[Contexto activo del Gemelo Digital: Unidad ${unit.code} (${unit.displayName})]")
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
              val alarmFlag = if (v.alarm) " [ALARMA]" else ""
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
