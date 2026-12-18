package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AlarmEventRecord
import com.example.data.AlarmPriority
import com.example.data.AlarmState
import com.example.data.PlantUnit
import com.example.data.SecurityValidator
import com.example.data.TelemetrySample
import com.example.ui.theme.AlarmRed
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PipingAmber
import com.example.ui.theme.ProcessCyan
import com.example.ui.theme.PumpEmerald

/**
 * Franja superior de resumen de alarmas activas (ISA-18.2).
 * Se oculta automáticamente cuando no hay alarmas activas o sin reconocer.
 */
@Composable
fun AlarmSummaryBanner(
  currentUnit: PlantUnit,
  alarmEvents: List<AlarmEventRecord>,
  onOpenAlarms: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val activeEvents = alarmEvents.filter { it.state == AlarmState.ACTIVA }
  val rtnUnacked = alarmEvents.count { it.state == AlarmState.RTN }
  if (activeEvents.isEmpty() && rtnUnacked == 0) return

  val hdtActive = activeEvents.count { it.unit == PlantUnit.HDT_2500 }
  val alkActive = activeEvents.count { it.unit == PlantUnit.ALK_6800 }
  val hasHigh = activeEvents.any { it.priority == AlarmPriority.ALTA }
  val accentColor =
    when {
      hasHigh -> AlarmRed
      activeEvents.isNotEmpty() -> PipingAmber
      else -> MaterialTheme.colorScheme.outline
    }

  val summaryText =
    buildString {
      if (activeEvents.isNotEmpty()) {
        append("${activeEvents.size} alarmas activas")
        val unitParts = mutableListOf<String>()
        if (alkActive > 0) unitParts.add("ALK: $alkActive")
        if (hdtActive > 0) unitParts.add("HDT: $hdtActive")
        if (unitParts.isNotEmpty()) {
          append(" (${unitParts.joinToString(" · ")})")
        }
      } else {
        append("$rtnUnacked RTN sin reconocer")
      }
      val unitFirst = activeEvents.firstOrNull { it.unit == currentUnit } ?: activeEvents.firstOrNull()
      if (unitFirst != null) {
        append(" · ${unitFirst.tag} en ${unitFirst.equipmentTag}")
      }
    }

  Surface(
    color = accentColor.copy(alpha = 0.16f),
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
    modifier =
      modifier
        .fillMaxWidth()
        .clickable(onClick = onOpenAlarms)
        .testTag("alarm_summary_banner"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Filled.NotificationsActive,
        contentDescription = "Resumen de alarmas",
        tint = accentColor,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text = summaryText,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = accentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = "Ver →",
        style = MaterialTheme.typography.labelSmall,
        fontFamily = MonoFontFamily,
        color = accentColor,
      )
    }
  }
}

/**
 * Mini gráfica sparkline (máximo 60 puntos) en Canvas puro de Compose.
 */
@Composable
fun TelemetrySparkline(
  samples: List<TelemetrySample>,
  isAlarm: Boolean,
  modifier: Modifier = Modifier,
) {
  val lineColor = if (isAlarm) AlarmRed else ProcessCyan
  val fillTop = lineColor.copy(alpha = 0.28f)
  val fillBottom = lineColor.copy(alpha = 0.02f)

  Box(
    modifier =
      modifier
        .background(
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
          shape = RoundedCornerShape(6.dp),
        )
        .padding(horizontal = 4.dp, vertical = 3.dp)
  ) {
    Canvas(modifier = Modifier.fillMaxWidth().height(26.dp)) {
      if (samples.isEmpty()) return@Canvas
      val pts = samples.takeLast(60)
      val minV = pts.minOf { it.value }
      val maxV = pts.maxOf { it.value }
      val span = (maxV - minV).takeIf { it > 1e-6 } ?: 1.0

      if (pts.size == 1) {
        val yMid = size.height * 0.5f
        drawLine(
          color = lineColor,
          start = Offset(0f, yMid),
          end = Offset(size.width, yMid),
          strokeWidth = 2.dp.toPx(),
        )
        drawCircle(color = lineColor, radius = 3.dp.toPx(), center = Offset(size.width, yMid))
        return@Canvas
      }

      val stepX = size.width / (pts.size - 1).coerceAtLeast(1)
      val padY = 2.dp.toPx()
      val usableH = (size.height - padY * 2f).coerceAtLeast(1f)

      val strokePath = Path()
      val fillPath = Path()
      pts.forEachIndexed { idx, s ->
        val x = idx * stepX
        val norm = ((s.value - minV) / span).toFloat().coerceIn(0f, 1f)
        val y = padY + (1f - norm) * usableH
        if (idx == 0) {
          strokePath.moveTo(x, y)
          fillPath.moveTo(x, size.height)
          fillPath.lineTo(x, y)
        } else {
          strokePath.lineTo(x, y)
          fillPath.lineTo(x, y)
        }
      }
      fillPath.lineTo(size.width, size.height)
      fillPath.close()

      drawPath(
        path = fillPath,
        brush = Brush.verticalGradient(listOf(fillTop, fillBottom)),
      )
      drawPath(
        path = strokePath,
        color = lineColor,
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
      )
    }
  }
}

/**
 * Diálogo de conexión MQTT WebSocket IEC 62443:
 * - Preformatea wss:// y recuerda solo URL + usuario.
 * - Alerta explícitamente si se usa ws:// sin cifrado TLS.
 * - Jamás guarda ni prellena contraseña.
 */
@Composable
fun MqttLoginDialog(
  initialUrl: String,
  initialUser: String,
  onDismiss: () -> Unit,
  onConnect: (String, String, String) -> Unit,
) {
  var wsUrl by rememberSaveable(initialUrl) {
    mutableStateOf(initialUrl.ifBlank { "wss://192.168.1.50:9001/mqtt" })
  }
  var username by rememberSaveable(initialUser) {
    mutableStateOf(initialUser.ifBlank { "app_read" })
  }
  var password by remember { mutableStateOf("") }

  val validation = SecurityValidator.validateBrokerUrl(wsUrl)
  val isWsUnencrypted = SecurityValidator.isUnencryptedWs(wsUrl)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.mqtt_dialog_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
          color = PumpEmerald.copy(alpha = 0.12f),
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, PumpEmerald.copy(alpha = 0.45f)),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Filled.Lock,
              contentDescription = "Solo lectura",
              tint = PumpEmerald,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.mqtt_iec_notice),
              style = MaterialTheme.typography.bodySmall,
              color = PumpEmerald,
            )
          }
        }

        if (isWsUnencrypted) {
          Surface(
            color = PipingAmber.copy(alpha = 0.16f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, PipingAmber.copy(alpha = 0.7f)),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Advertencia TLS",
                tint = PipingAmber,
                modifier = Modifier.size(16.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = stringResource(R.string.mqtt_unencrypted_warning),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = PipingAmber,
                modifier = Modifier.testTag("mqtt_unencrypted_warning"),
              )
            }
          }
        }

        OutlinedTextField(
          value = wsUrl,
          onValueChange = { wsUrl = it },
          label = { Text(stringResource(R.string.mqtt_url_label)) },
          singleLine = true,
          isError = validation.isFailure,
          supportingText = {
            validation.exceptionOrNull()?.message?.let { err ->
              Text(err, color = AlarmRed)
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("mqtt_url_input"),
        )
        OutlinedTextField(
          value = username,
          onValueChange = { username = it },
          label = { Text(stringResource(R.string.mqtt_user_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("mqtt_user_input"),
        )
        OutlinedTextField(
          value = password,
          onValueChange = { password = it },
          label = { Text(stringResource(R.string.mqtt_pass_label)) },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          modifier = Modifier.fillMaxWidth().testTag("mqtt_pass_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onConnect(wsUrl.trim(), username.trim(), password) },
        enabled = validation.isSuccess,
        modifier = Modifier.testTag("mqtt_connect_confirm_button"),
      ) {
        Text(stringResource(R.string.action_connect_mqtt))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )
}

fun formatZoneShortLabel(zoneId: String): String =
  when (zoneId) {
    "Z1_ALMACENAMIENTO_ACIDO" -> "Z1 Almacén HF"
    "Z2_REACCION_TREN_A" -> "Z2 Tren A"
    "Z3_REACCION_TREN_B" -> "Z3 Tren B"
    "Z4_REGENERACION_KOH", "Z4_REGEN_ACIDO_KOH" -> "Z4 Regen/KOH"
    "Z5_DESPOJADOR_ISOBUTANO", "Z5_DESPOJADOR_IC4" -> "Z5 Despoj. iC4"
    "Z6_DEPROPANIZADORA" -> "Z6 Deprop."
    "Z7_NEUTRALIZACION_ALIVIO" -> "Z7 Alivio"
    "Z8_SERVICIOS_PURGA" -> "Z8 Servicios"
    "Z1_BOMBEO", "Z1_CARGA_BOMBAS" -> "Z1 Bombeo"
    "Z2_PRECALENTAMIENTO" -> "Z2 Precalent."
    "Z3_HORNO_REACTOR" -> "Z3 Horno/React."
    "Z4_CONDENSACION_FLASH" -> "Z4 Flash HP"
    "Z5_FRACCIONAMIENTO" -> "Z5 Despojadora"
    "Z6_RECICLO_H2", "Z5_RECICLO_H2" -> "Z6 Reciclo H2"
    else -> {
      val prefix = zoneId.substringBefore('_')
      val body =
        zoneId.substringAfter('_', "")
          .replace('_', ' ')
          .lowercase()
          .replaceFirstChar { it.uppercase() }
          .take(14)
      if (body.isBlank()) prefix else "$prefix $body"
    }
  }
