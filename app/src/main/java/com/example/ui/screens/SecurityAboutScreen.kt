package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SecurityValidator
import com.example.ui.PlantTwinUiState
import com.example.ui.PlantTwinViewModel
import com.example.ui.theme.AlarmRed
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PipingAmber
import com.example.ui.theme.ProcessCyan
import com.example.ui.theme.PumpEmerald

private data class RiskMatrixRow(
  val threat: String,
  val control: String,
  val status: String,
)

private val IEC_RISK_MATRIX =
  listOf(
    RiskMatrixRow(
      threat = "Escritura inadvertida hacia PLCs",
      control = "Broker DMZ con ACL read-only + app sin método publish()",
      status = "Mitigado",
    ),
    RiskMatrixRow(
      threat = "Robo de credenciales MQTT en dispositivo",
      control = "Contraseña solo en RAM; borrada al desconectar",
      status = "Mitigado",
    ),
    RiskMatrixRow(
      threat = "Tráfico sin cifrar / MITM en LAN",
      control = "WSS TLS preformateado + aviso ws:// + pinning SHA-256",
      status = "Activo",
    ),
    RiskMatrixRow(
      threat = "Abuso de cuota Gemini / App clonada",
      control = "Firebase AI Logic sin API key + Play Integrity App Check",
      status = "Activo",
    ),
    RiskMatrixRow(
      threat = "Envío accidental de PDFs DTI confidenciales",
      control = "Diálogo de consentimiento explícito antes del primer adjunto",
      status = "Activo",
    ),
  )

@Composable
fun SecurityAboutScreen(
  uiState: PlantTwinUiState,
  viewModel: PlantTwinViewModel,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val settings = uiState.securitySettings

  var restUrlInput by rememberSaveable(settings.restBaseUrl) {
    mutableStateOf(settings.restBaseUrl)
  }
  var certPinInput by rememberSaveable(settings.certSha256Pin) {
    mutableStateOf(settings.certSha256Pin)
  }

  val restValidation = SecurityValidator.validateRestUrl(restUrlInput)

  LazyColumn(
    modifier = modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    contentPadding = PaddingValues(bottom = 20.dp),
  ) {
    item {
      Column {
        Text("Seguridad OT y Acerca de", style = MaterialTheme.typography.titleLarge)
        Text(
          text = "Cumplimiento IEC 62443-3-3 (SL 1-2 · DMZ Solo Lectura)",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    // Declaración de política obligatoria
    item {
      Surface(
        color = PumpEmerald.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, PumpEmerald.copy(alpha = 0.6f)),
      ) {
        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Top) {
          Icon(
            imageVector = Icons.Filled.Security,
            contentDescription = "Política IEC 62443",
            tint = PumpEmerald,
            modifier = Modifier.size(22.dp),
          )
          Spacer(Modifier.width(10.dp))
          Text(
            text = stringResource(R.string.security_policy_statement),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("security_policy_text"),
          )
        }
      }
    }

    // Configuración Backend F6 + Certificados + Sonido
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text("Backend REST (F6), TLS Pinning y Alertas", style = MaterialTheme.typography.titleMedium)

          OutlinedTextField(
            value = restUrlInput,
            onValueChange = { restUrlInput = it },
            label = { Text("URL base REST (https://)") },
            singleLine = true,
            isError = restValidation.isFailure,
            supportingText = {
              restValidation.exceptionOrNull()?.message?.let { Text(it, color = AlarmRed) }
            },
            modifier = Modifier.fillMaxWidth().testTag("security_rest_url_input"),
          )

          OutlinedTextField(
            value = certPinInput,
            onValueChange = { certPinInput = it },
            label = { Text("Pin certificado SHA-256 (opcional: sha256/... o hex)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("security_cert_pin_input"),
          )

          Text(
            text = "Último broker MQTT: ${settings.lastMqttUrl} (usuario: ${settings.lastMqttUsername}, clave nunca guardada)",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = MonoFontFamily,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = { viewModel.saveBackendConfig(restUrlInput, certPinInput) },
              enabled = restValidation.isSuccess,
              modifier = Modifier.weight(1f).testTag("security_save_config_button"),
            ) {
              Text("Guardar")
            }
            OutlinedButton(
              onClick = {
                viewModel.saveBackendConfig(restUrlInput, certPinInput)
                viewModel.testBackendHealth()
              },
              enabled = restValidation.isSuccess,
              modifier = Modifier.weight(1f).testTag("security_test_health_button"),
            ) {
              Text("Probar /health")
            }
          }

          uiState.healthCheckMessage?.let { msg ->
            Text(
              text = msg,
              style = MaterialTheme.typography.labelSmall,
              fontFamily = MonoFontFamily,
              color = if (uiState.healthCheckLatencyMs != null) PumpEmerald else PipingAmber,
              modifier = Modifier.testTag("security_health_status"),
            )
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              Icon(
                imageVector = Icons.Filled.NotificationsActive,
                contentDescription = null,
                tint = ProcessCyan,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(8.dp))
              Column {
                Text("Tono corto en nuevas alarmas", style = MaterialTheme.typography.bodyMedium)
                Text(
                  "Respeta siempre el modo silencioso del teléfono.",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Switch(
              checked = settings.alarmSoundEnabled,
              onCheckedChange = viewModel::toggleAlarmSound,
              modifier = Modifier.testTag("security_alarm_sound_switch"),
            )
          }
        }
      }
    }

    // Matriz de Riesgos IEC 62443
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text("Matriz de Riesgos OT / IT", style = MaterialTheme.typography.titleMedium)
          IEC_RISK_MATRIX.forEachIndexed { idx, row ->
            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = row.threat,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.weight(1f),
                )
                Text(
                  text = row.status,
                  style = MaterialTheme.typography.labelSmall,
                  color = PumpEmerald,
                  fontWeight = FontWeight.Bold,
                )
              }
              Text(
                text = row.control,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }

    // Versiones de componentes
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = ProcessCyan, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Versiones del Gemelo Digital", style = MaterialTheme.typography.titleMedium)
          }
          Text("• App Android / PWA: v0.9.0 (IEC 62443 Solo Lectura)", style = MaterialTheme.typography.bodySmall)
          Text("• Registro ALK-6800: v1.0.0 (50 equipos · 23 láminas DTI)", style = MaterialTheme.typography.bodySmall)
          Text("• Registro HDT-2500: v2.1.0 (35 equipos · 15 láminas DTI)", style = MaterialTheme.typography.bodySmall)
          Text("• Motor 3D local: Three.js r160 + WebView offline", style = MaterialTheme.typography.bodySmall)
          Text("• Asistente IA: Firebase AI Logic + App Check", style = MaterialTheme.typography.bodySmall)
        }
      }
    }

    // Bitácora local append-only + exportar CSV
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Bitácora de Auditoría (${settings.auditLog.size})",
          style = MaterialTheme.typography.titleMedium,
        )
        OutlinedButton(
          onClick = {
            val csv = viewModel.exportAuditCsv()
            val intent =
              Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_SUBJECT, "DTI_Twin_Auditoria_IEC62443.csv")
                putExtra(Intent.EXTRA_TEXT, csv)
              }
            context.startActivity(Intent.createChooser(intent, "Exportar bitácora CSV"))
          },
          modifier = Modifier.testTag("security_export_audit_csv_button"),
        ) {
          Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("Exportar CSV")
        }
      }
    }

    if (settings.auditLog.isEmpty()) {
      item {
        Text(
          text = "Sin eventos registrados todavía. Las conexiones MQTT, adjuntos de láminas PDF y consultas largas quedarán auditados aquí.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      items(settings.auditLog.reversed().take(40), key = { it.id }) { ev ->
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
          shape = RoundedCornerShape(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Filled.CheckCircle,
              contentDescription = null,
              tint = ProcessCyan,
              modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "${ev.category} · ${ev.actor}",
                style = MaterialTheme.typography.labelMedium,
                fontFamily = MonoFontFamily,
                color = ProcessCyan,
              )
              Text(text = ev.detail, style = MaterialTheme.typography.bodySmall)
              Text(
                text = ev.timestampIso,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}
