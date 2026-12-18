package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AlarmEventRecord
import com.example.data.AlarmPriority
import com.example.data.AlarmState
import com.example.data.PlantUnit
import com.example.ui.PlantTwinUiState
import com.example.ui.PlantTwinViewModel
import com.example.ui.components.formatZoneShortLabel
import com.example.ui.theme.AlarmRed
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PipingAmber
import com.example.ui.theme.ProcessCyan
import com.example.ui.theme.PumpEmerald

@Composable
fun AlarmsScreen(
  uiState: PlantTwinUiState,
  viewModel: PlantTwinViewModel,
  initialEquipmentFilter: String?,
  onConsumeEquipmentFilter: () -> Unit,
  onOpenIn3D: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var unitFilterAll by rememberSaveable { mutableStateOf(false) }
  var zoneFilter by rememberSaveable { mutableStateOf<String?>(null) }
  var stateFilter by rememberSaveable { mutableStateOf<String>("TODAS") }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var confirmAckAll by remember { mutableStateOf(false) }

  if (!initialEquipmentFilter.isNullOrBlank()) {
    searchQuery = initialEquipmentFilter
    unitFilterAll = false
    zoneFilter = null
    onConsumeEquipmentFilter()
  }

  val nowMs = System.currentTimeMillis()
  val silenceRemainingSec = ((uiState.silenceUntilEpochMs - nowMs) / 1000L).coerceAtLeast(0L)
  val q = searchQuery.trim().lowercase()

  val filteredEvents =
    uiState.alarmEvents.filter { ev ->
      val matchUnit = unitFilterAll || ev.unit == uiState.currentUnit
      val matchZone = zoneFilter == null || ev.zone == zoneFilter
      val matchState =
        when (stateFilter) {
          "ACTIVAS" -> ev.state == AlarmState.ACTIVA
          "RTN" -> ev.state == AlarmState.RTN
          "ACK" -> ev.state == AlarmState.RECONOCIDA
          else -> true
        }
      val matchQuery =
        q.isEmpty() ||
          ev.tag.lowercase().contains(q) ||
          ev.equipmentTag.lowercase().contains(q) ||
          ev.lamina.lowercase().contains(q)
      matchUnit && matchZone && matchState && matchQuery
    }

  val unackedVisibleCount = filteredEvents.count { it.state != AlarmState.RECONOCIDA }

  Column(modifier = modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
    // Encabezado + selector unidad / todas
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Centro de Alarmas (ISA-18.2)",
          style = MaterialTheme.typography.titleLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${uiState.activeUnackedCount} activas sin reconocer · historial persistente",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
          selected = !unitFilterAll && uiState.currentUnit == PlantUnit.ALK_6800,
          onClick = {
            unitFilterAll = false
            zoneFilter = null
            if (uiState.currentUnit != PlantUnit.ALK_6800) viewModel.loadUnit(PlantUnit.ALK_6800)
          },
          label = { Text("ALK", style = MaterialTheme.typography.labelMedium) },
          modifier = Modifier.testTag("alarms_unit_alk"),
        )
        FilterChip(
          selected = !unitFilterAll && uiState.currentUnit == PlantUnit.HDT_2500,
          onClick = {
            unitFilterAll = false
            zoneFilter = null
            if (uiState.currentUnit != PlantUnit.HDT_2500) viewModel.loadUnit(PlantUnit.HDT_2500)
          },
          label = { Text("HDT", style = MaterialTheme.typography.labelMedium) },
          modifier = Modifier.testTag("alarms_unit_hdt"),
        )
        FilterChip(
          selected = unitFilterAll,
          onClick = {
            unitFilterAll = !unitFilterAll
            zoneFilter = null
          },
          label = { Text("Todas", style = MaterialTheme.typography.labelMedium) },
          modifier = Modifier.testTag("alarms_unit_all"),
        )
      }
    }

    Spacer(Modifier.height(8.dp))

    // Barra de acciones ISA-18.2: Reconocer todo + Silencio temporal 5 min
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Button(
        onClick = { confirmAckAll = true },
        enabled = unackedVisibleCount > 0,
        modifier = Modifier.weight(1f).testTag("alarms_ack_all_button"),
      ) {
        Icon(Icons.Filled.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.alarms_ack_all),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      OutlinedButton(
        onClick = viewModel::silenceAudio5Min,
        modifier = Modifier.weight(1f).testTag("alarms_silence_5m_button"),
      ) {
        Icon(Icons.Filled.VolumeOff, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
          text =
            if (silenceRemainingSec > 0L) "Silenciado (${silenceRemainingSec / 60}m${silenceRemainingSec % 60}s)"
            else stringResource(R.string.alarms_silence_5m),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Spacer(Modifier.height(8.dp))

    // Búsqueda por tag / equipo
    OutlinedTextField(
      value = searchQuery,
      onValueChange = { searchQuery = it },
      placeholder = { Text("Buscar alarma por tag, equipo o lámina…") },
      leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Buscar alarma") },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { searchQuery = "" }) {
            Icon(Icons.Filled.Clear, contentDescription = "Limpiar filtro")
          }
        }
      },
      singleLine = true,
      modifier = Modifier.fillMaxWidth().testTag("alarms_search_input"),
    )

    Spacer(Modifier.height(6.dp))

    // Filtro por estado ISA-18.2
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      listOf("TODAS", "ACTIVAS", "RTN", "ACK").forEach { st ->
        FilterChip(
          selected = stateFilter == st,
          onClick = { stateFilter = st },
          label = { Text(st, style = MaterialTheme.typography.labelSmall) },
          modifier = Modifier.testTag("alarms_state_$st"),
        )
      }
    }

    // Filtro por zona del registry
    val zones = uiState.registry?.zones.orEmpty()
    if (!unitFilterAll && zones.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        FilterChip(
          selected = zoneFilter == null,
          onClick = { zoneFilter = null },
          label = { Text("Todas las zonas", style = MaterialTheme.typography.labelSmall) },
        )
        zones.forEach { z ->
          FilterChip(
            selected = zoneFilter == z.id,
            onClick = { zoneFilter = if (zoneFilter == z.id) null else z.id },
            label = { Text(formatZoneShortLabel(z.id), style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.testTag("alarms_zone_${z.id}"),
          )
        }
      }
    }

    Spacer(Modifier.height(8.dp))

    if (filteredEvents.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.NotificationsOff,
            contentDescription = stringResource(R.string.alarms_empty),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(36.dp),
          )
          Text(
            text = stringResource(R.string.alarms_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    } else {
      LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
        modifier = Modifier.testTag("alarms_list"),
      ) {
        items(filteredEvents, key = { it.id }) { ev ->
          AlarmEventCard(
            event = ev,
            nowMs = nowMs,
            onAck = { viewModel.acknowledgeAlarm(ev.id) },
            onOpenIn3D = {
              if (ev.unit != uiState.currentUnit) viewModel.loadUnit(ev.unit)
              onOpenIn3D(ev.equipmentTag)
            },
          )
        }
      }
    }
  }

  if (confirmAckAll) {
    AlertDialog(
      onDismissRequest = { confirmAckAll = false },
      title = { Text("Confirmar reconocimiento masivo") },
      text = {
        Text(
          "¿Deseas reconocer todas las alarmas pendientes (${if (unitFilterAll) "ambas unidades" else uiState.currentUnit.code})? Esta acción queda trazada en el historial ISA-18.2."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            confirmAckAll = false
            viewModel.acknowledgeAllAlarms(if (unitFilterAll) null else uiState.currentUnit)
          },
          modifier = Modifier.testTag("alarms_ack_all_confirm"),
        ) {
          Text("Reconocer todo")
        }
      },
      dismissButton = {
        TextButton(onClick = { confirmAckAll = false }) {
          Text("Cancelar")
        }
      },
    )
  }
}

@Composable
private fun AlarmEventCard(
  event: AlarmEventRecord,
  nowMs: Long,
  onAck: () -> Unit,
  onOpenIn3D: () -> Unit,
) {
  val accentColor =
    when {
      event.state == AlarmState.ACTIVA && event.priority == AlarmPriority.ALTA -> AlarmRed
      event.state == AlarmState.ACTIVA -> PipingAmber
      event.state == AlarmState.RTN -> MaterialTheme.colorScheme.onSurfaceVariant
      else -> PumpEmerald
    }

  val containerAlpha = if (event.state == AlarmState.RECONOCIDA) 0.45f else 0.92f
  val elapsedSec = ((nowMs - event.activatedAtEpochMs) / 1000L).coerceAtLeast(0L)
  val elapsedStr =
    when {
      elapsedSec < 60L -> "hace ${elapsedSec}s"
      elapsedSec < 3600L -> "hace ${elapsedSec / 60L}m"
      else -> "hace ${elapsedSec / 3600L}h"
    }

  Card(
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = containerAlpha)
      ),
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          Icon(
            imageVector =
              if (event.state == AlarmState.RECONOCIDA) Icons.Filled.CheckCircle
              else Icons.Filled.Warning,
            contentDescription = event.state.label,
            tint = accentColor,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(8.dp))
          Text(
            text = "${event.tag} · ${event.equipmentTag}",
            style = MaterialTheme.typography.titleSmall,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Bold,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Surface(
          color = accentColor.copy(alpha = 0.18f),
          shape = RoundedCornerShape(6.dp),
        ) {
          Text(
            text = "${event.priority.label} · ${event.state.label}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = accentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Text(
        text = "Valor: ${event.value} ${event.unitStr}  |  Límites: ${event.minAlarm}..${event.maxAlarm} ${event.unitStr}",
        style = MaterialTheme.typography.bodySmall,
        fontFamily = MonoFontFamily,
      )

      Text(
        text = "${event.unit.code} · Lámina ${event.lamina.ifBlank { "—" }} · ${formatZoneShortLabel(event.zone)} · Activada $elapsedStr (${event.activatedAtIso})",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (event.rtnAtIso != null || event.ackAtIso != null) {
        Text(
          text =
            buildString {
              if (event.rtnAtIso != null) append("RTN: ${event.rtnAtIso}  ")
              if (event.ackAtIso != null) append("ACK: ${event.ackAtIso}")
            },
          style = MaterialTheme.typography.labelSmall,
          fontFamily = MonoFontFamily,
          color = PumpEmerald,
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (event.state != AlarmState.RECONOCIDA) {
          Button(
            onClick = onAck,
            colors = ButtonDefaults.buttonColors(containerColor = accentColor),
            modifier = Modifier.weight(1f).testTag("ack_alarm_${event.tag}"),
          ) {
            Text("Reconocer", maxLines = 1)
          }
        }
        OutlinedButton(
          onClick = onOpenIn3D,
          modifier = Modifier.weight(1f).testTag("alarm_view3d_${event.equipmentTag}"),
        ) {
          Icon(Icons.Filled.ViewInAr, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.action_view_in_3d), maxLines = 1)
        }
      }
    }
  }
}
