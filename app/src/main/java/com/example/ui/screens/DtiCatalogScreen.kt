package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ControlLoop
import com.example.data.DtiSheet
import com.example.data.EquipmentItem
import com.example.data.PlantUnit
import com.example.data.SafetyInterlock
import com.example.ui.PlantTwinUiState
import com.example.ui.PlantTwinViewModel
import com.example.ui.theme.AlarmRed
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PipingAmber
import com.example.ui.theme.ProcessCyan
import com.example.ui.theme.PumpEmerald

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.runtime.remember
import com.example.data.AlarmState
import com.example.data.TelemetrySample
import com.example.ui.components.TelemetrySparkline

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DtiCatalogScreen(
  uiState: PlantTwinUiState,
  viewModel: PlantTwinViewModel,
  onOpenIn3D: (String) -> Unit,
  onAskGemini: (String) -> Unit,
  onOpenTrends: (String) -> Unit,
  onOpenAlarmsForEquipment: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedTab by rememberSaveable { mutableIntStateOf(0) }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var zoneFilter by rememberSaveable { mutableStateOf<String?>(null) }

  val registry = uiState.registry
  val q = searchQuery.trim().lowercase()

  Column(modifier = modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
    // Header + Unit Switcher (clean 2-line layout so portrait never truncates mid-word)
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = "Catálogo DTI",
        style = MaterialTheme.typography.titleLarge,
        maxLines = 1,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PlantUnit.entries.forEach { unit ->
          FilterChip(
            selected = uiState.currentUnit == unit,
            onClick = {
              zoneFilter = null
              viewModel.loadUnit(unit)
            },
            label = { Text(unit.code, style = MaterialTheme.typography.labelMedium) },
            modifier = Modifier.testTag("catalog_unit_${unit.code}"),
          )
        }
      }
    }
    Text(
      text = "${uiState.currentUnit.displayName} · ${uiState.currentUnit.subtitle}",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )

    Spacer(Modifier.height(8.dp))

    // Search field
    OutlinedTextField(
      value = searchQuery,
      onValueChange = { searchQuery = it },
      placeholder = { Text(stringResource(R.string.catalog_search_hint)) },
      leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Buscar") },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { searchQuery = "" }) {
            Icon(Icons.Filled.Clear, contentDescription = "Limpiar búsqueda")
          }
        }
      },
      singleLine = true,
      modifier = Modifier.fillMaxWidth().testTag("catalog_search_input"),
    )

    Spacer(Modifier.height(8.dp))

    val eqCount = registry?.equipments?.size ?: 0
    val sheetCount = registry?.laminas?.size ?: 0
    val loopCount = (registry?.controlLoops?.size ?: 0) + (registry?.interlocks?.size ?: 0)

    SecondaryTabRow(selectedTabIndex = selectedTab) {
      Tab(
        selected = selectedTab == 0,
        onClick = { selectedTab = 0 },
        text = { Text("Equipos ($eqCount)") },
        modifier = Modifier.testTag("catalog_tab_equipments"),
      )
      Tab(
        selected = selectedTab == 1,
        onClick = { selectedTab = 1 },
        text = { Text("Láminas ($sheetCount)") },
        modifier = Modifier.testTag("catalog_tab_sheets"),
      )
      Tab(
        selected = selectedTab == 2,
        onClick = { selectedTab = 2 },
        text = { Text("Lazos / S/D ($loopCount)") },
        modifier = Modifier.testTag("catalog_tab_loops"),
      )
    }

    Spacer(Modifier.height(8.dp))

    when (selectedTab) {
      0 -> {
        // Zone filter row
        val zones = registry?.zones.orEmpty()
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          FilterChip(
            selected = zoneFilter == null,
            onClick = { zoneFilter = null },
            label = { Text("Todas (${zones.size})", style = MaterialTheme.typography.labelSmall) },
          )
          zones.forEach { z ->
            FilterChip(
              selected = zoneFilter == z.id,
              onClick = { zoneFilter = if (zoneFilter == z.id) null else z.id },
              label = { Text(z.id.substringBefore('_'), style = MaterialTheme.typography.labelSmall) },
            )
          }
        }
        Spacer(Modifier.height(8.dp))

        val filtered =
          registry?.equipments.orEmpty().filter { eq ->
            val matchesZone = zoneFilter == null || eq.zone == zoneFilter
            val matchesQuery =
              q.isEmpty() ||
                eq.tagDti.lowercase().contains(q) ||
                (eq.alias?.lowercase()?.contains(q) == true) ||
                eq.function.lowercase().contains(q) ||
                eq.lamina.lowercase().contains(q) ||
                eq.instruments.any { it.lowercase().contains(q) }
            matchesZone && matchesQuery
          }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
          val columns = if (maxWidth >= 680.dp) 2 else 1
          LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
          ) {
            items(filtered, key = { it.tagDti }) { eq ->
              val eqAlarmsCount =
                uiState.alarmEvents.count {
                  it.unit == uiState.currentUnit &&
                    it.equipmentTag == eq.tagDti &&
                    it.state == AlarmState.ACTIVA
                }
              val primaryInst = eq.instruments.firstOrNull()
              val sparkSamples =
                remember(uiState.historyVersion, primaryInst) {
                  if (primaryInst != null) viewModel.getSparkline(primaryInst) else emptyList()
                }
              val primaryAlarm = primaryInst?.let { uiState.telemetry[it]?.alarm == true } == true

              EquipmentCatalogCard(
                eq = eq,
                activeAlarmCount = eqAlarmsCount,
                primaryInstrument = primaryInst,
                sparklineSamples = sparkSamples,
                primaryInAlarm = primaryAlarm,
                onOpenIn3D = { onOpenIn3D(eq.tagDti) },
                onAskGemini = { onAskGemini(eq.tagDti) },
                onOpenTrends = {
                  onOpenTrends(primaryInst ?: eq.instruments.firstOrNull().orEmpty())
                },
                onOpenAlarms = { onOpenAlarmsForEquipment(eq.tagDti) },
              )
            }
          }
        }
      }

      1 -> {
        val sheets =
          registry?.laminas.orEmpty().filter { s ->
            q.isEmpty() ||
              s.code.lowercase().contains(q) ||
              s.title.lowercase().contains(q) ||
              s.equipments.any { it.lowercase().contains(q) }
          }
        LazyColumn(
          verticalArrangement = Arrangement.spacedBy(10.dp),
          contentPadding = PaddingValues(bottom = 16.dp),
        ) {
          items(sheets, key = { it.code }) { sheet ->
            DtiSheetCard(
              sheet = sheet,
              onEquipmentClick = { eqRef ->
                val cleanTag = eqRef.substringBefore('/').substringBefore(' ')
                onOpenIn3D(cleanTag)
              },
            )
          }
        }
      }

      else -> {
        val loops =
          registry?.controlLoops.orEmpty().filter {
            q.isEmpty() ||
              it.tag.lowercase().contains(q) ||
              it.equipment.lowercase().contains(q) ||
              it.description.lowercase().contains(q)
          }
        val interlocks =
          registry?.interlocks.orEmpty().filter {
            q.isEmpty() ||
              it.tag.lowercase().contains(q) ||
              it.trigger.lowercase().contains(q) ||
              it.action.lowercase().contains(q)
          }
        LazyColumn(
          verticalArrangement = Arrangement.spacedBy(10.dp),
          contentPadding = PaddingValues(bottom = 16.dp),
        ) {
          item {
            Iec62443ComplianceCard()
          }
          item {
            Text(
              text = "Lazos de Control Críticos",
              style = MaterialTheme.typography.titleMedium,
            )
          }
          items(loops, key = { it.tag }) { loop ->
            ControlLoopCard(loop = loop, onOpenIn3D = onOpenIn3D)
          }
          item {
            Spacer(Modifier.height(4.dp))
            Text(
              text = "Enclavamientos Shutdown (S/D) & Car-Seal Open",
              style = MaterialTheme.typography.titleMedium,
            )
          }
          items(interlocks, key = { it.tag }) { sd ->
            InterlockCard(interlock = sd)
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EquipmentCatalogCard(
  eq: EquipmentItem,
  activeAlarmCount: Int,
  primaryInstrument: String?,
  sparklineSamples: List<TelemetrySample>,
  primaryInAlarm: Boolean,
  onOpenIn3D: () -> Unit,
  onAskGemini: () -> Unit,
  onOpenTrends: () -> Unit,
  onOpenAlarms: () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    border =
      BorderStroke(
        width = 1.dp,
        color =
          if (activeAlarmCount > 0) AlarmRed.copy(alpha = 0.75f)
          else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
      ),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          Text(
            text = eq.tagDti,
            style = MaterialTheme.typography.titleMedium,
            fontFamily = MonoFontFamily,
            color = if (activeAlarmCount > 0) AlarmRed else ProcessCyan,
          )
          if (!eq.alias.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
              text = eq.alias,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Text(
          text = eq.lamina,
          style = MaterialTheme.typography.labelSmall,
          color = PipingAmber,
        )
      }

      if (activeAlarmCount > 0) {
        Surface(
          color = AlarmRed.copy(alpha = 0.16f),
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, AlarmRed.copy(alpha = 0.6f)),
          modifier = Modifier.clickable(onClick = onOpenAlarms).testTag("catalog_alarm_chip_${eq.tagDti}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = AlarmRed, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(
              text = "$activeAlarmCount alarmas activas",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = AlarmRed,
            )
          }
        }
      }

      Text(
        text = eq.function,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
      )

      if (primaryInstrument != null && sparklineSamples.isNotEmpty()) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clickable(onClick = onOpenTrends),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = primaryInstrument,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = MonoFontFamily,
            color = if (primaryInAlarm) AlarmRed else ProcessCyan,
          )
          TelemetrySparkline(
            samples = sparklineSamples,
            isAlarm = primaryInAlarm,
            modifier = Modifier.weight(1f),
          )
          IconButton(onClick = onOpenTrends) {
            Icon(
              imageVector = Icons.Filled.ShowChart,
              contentDescription = "Ver tendencias de $primaryInstrument",
              tint = ProcessCyan,
            )
          }
        }
      }

      if (eq.instruments.isNotEmpty()) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          eq.instruments.take(6).forEach { inst ->
            Text(
              text = inst,
              style = MaterialTheme.typography.labelSmall,
              modifier =
                Modifier.clip(RoundedCornerShape(6.dp))
                  .background(MaterialTheme.colorScheme.surface)
                  .padding(horizontal = 7.dp, vertical = 3.dp),
            )
          }
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
          onClick = onOpenIn3D,
          modifier = Modifier.weight(1f).testTag("catalog_view3d_${eq.tagDti}"),
        ) {
          Icon(Icons.Filled.ViewInAr, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.action_view_in_3d))
        }
        OutlinedButton(
          onClick = onAskGemini,
          modifier = Modifier.weight(1f).testTag("catalog_ask_ai_${eq.tagDti}"),
        ) {
          Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Analizar IA")
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DtiSheetCard(
  sheet: DtiSheet,
  onEquipmentClick: (String) -> Unit,
) {
  val statusColor =
    when (sheet.status.lowercase()) {
      "ok" -> PumpEmerald
      "missing" -> AlarmRed
      else -> PipingAmber
    }
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.Description,
            contentDescription = "Lámina DTI",
            tint = ProcessCyan,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(8.dp))
          Text(
            text = sheet.code,
            style = MaterialTheme.typography.titleSmall,
            color = ProcessCyan,
          )
        }
        Text(
          text = sheet.status.uppercase(),
          style = MaterialTheme.typography.labelSmall,
          color = statusColor,
          fontWeight = FontWeight.Bold,
        )
      }

      Text(text = sheet.title, style = MaterialTheme.typography.bodyMedium)

      if (sheet.equipments.isNotEmpty()) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          sheet.equipments.forEach { eqName ->
            AssistChip(
              onClick = { onEquipmentClick(eqName) },
              label = { Text(eqName, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ControlLoopCard(loop: ControlLoop, onOpenIn3D: (String) -> Unit) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(loop.tag, style = MaterialTheme.typography.titleMedium, fontFamily = MonoFontFamily, color = ProcessCyan)
        Text("Lámina ${loop.lamina}", style = MaterialTheme.typography.labelSmall, color = PipingAmber)
      }
      Text(loop.description, style = MaterialTheme.typography.bodyMedium)
      OutlinedButton(onClick = { onOpenIn3D(loop.equipment.substringBefore(' ').substringBefore('/')) }) {
        Text("Ver ${loop.equipment} en 3D")
      }
    }
  }
}

@Composable
private fun InterlockCard(interlock: SafetyInterlock) {
  Card(
    colors = CardDefaults.cardColors(containerColor = AlarmRed.copy(alpha = 0.12f)),
    border = androidx.compose.foundation.BorderStroke(1.dp, AlarmRed.copy(alpha = 0.5f)),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.WarningAmber, contentDescription = "Enclavamiento", tint = AlarmRed, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(interlock.tag, style = MaterialTheme.typography.titleMedium, fontFamily = MonoFontFamily, color = AlarmRed)
      }
      Text("Disparo: ${interlock.trigger}", style = MaterialTheme.typography.bodySmall)
      Text("Acción: ${interlock.action}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
      Text("Referencia DTI: ${interlock.lamina}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

@Composable
private fun Iec62443ComplianceCard() {
  Surface(
    color = PumpEmerald.copy(alpha = 0.12f),
    shape = RoundedCornerShape(12.dp),
    border = androidx.compose.foundation.BorderStroke(1.dp, PumpEmerald.copy(alpha = 0.45f)),
  ) {
    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(Icons.Filled.Security, contentDescription = "IEC 62443", tint = PumpEmerald, modifier = Modifier.size(22.dp))
      Spacer(Modifier.width(10.dp))
      Column {
        Text("Aislamiento OT/IT — IEC 62443 (DMZ Solo Lectura)", style = MaterialTheme.typography.titleMedium, color = PumpEmerald)
        Text(
          "Zona 3 Gemelo Digital: nunca escribe en PLCs de campo. Cambios de setpoint solo desde el HMI certificado en sala de control.",
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }
  }
}
