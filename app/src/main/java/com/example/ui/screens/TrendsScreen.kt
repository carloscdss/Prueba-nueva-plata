package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.HistorySource
import com.example.data.PlantUnit
import com.example.data.SimulationMode
import com.example.data.TelemetrySample
import com.example.ui.PlantTwinUiState
import com.example.ui.PlantTwinViewModel
import com.example.ui.theme.AlarmRed
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PipingAmber
import com.example.ui.theme.ProcessCyan
import com.example.ui.theme.PumpEmerald
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val SERIES_COLORS =
  listOf(
    ProcessCyan,
    PipingAmber,
    PumpEmerald,
    Color(0xFFA855F7),
  )

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrendsScreen(
  uiState: PlantTwinUiState,
  viewModel: PlantTwinViewModel,
  initialTag: String?,
  onConsumeInitialTag: () -> Unit,
  onOpenSecurity: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val selectedTags = remember { mutableStateListOf<String>() }
  var windowMinutes by rememberSaveable { mutableStateOf<Int?>(15) }
  var showTagPicker by remember { mutableStateOf(false) }
  var tagQuery by rememberSaveable { mutableStateOf("") }
  var zoomX by rememberFloatStateOfCompat(1f)
  var panRatio by rememberFloatStateOfCompat(1f)

  val allAvailableTags =
    remember(uiState.registry, uiState.telemetry) {
      val fromReg = uiState.registry?.equipments.orEmpty().flatMap { it.instruments }
      (fromReg + uiState.telemetry.keys).distinct().sorted()
    }

  LaunchedEffect(uiState.currentUnit) {
    if (selectedTags.isEmpty() || selectedTags.none { allAvailableTags.contains(it) }) {
      selectedTags.clear()
      val defaults =
        if (uiState.currentUnit == PlantUnit.HDT_2500) {
          listOf("PIC-283A", "PIC-283B", "PT-283")
        } else {
          listOf("LT-6807", "PI-6801", "FI-6802")
        }
      defaults.filter { allAvailableTags.contains(it) }.take(3).forEach { selectedTags.add(it) }
      if (selectedTags.isEmpty() && allAvailableTags.isNotEmpty()) {
        selectedTags.add(allAvailableTags.first())
      }
    }
  }

  LaunchedEffect(initialTag) {
    val t = initialTag?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
    onConsumeInitialTag()
    if (!selectedTags.contains(t)) {
      if (selectedTags.size >= 4) selectedTags.removeAt(selectedTags.lastIndex)
      selectedTags.add(0, t)
    }
  }

  val seriesData: Map<String, List<TelemetrySample>> =
    remember(uiState.historyVersion, uiState.historySource, uiState.serverHistorySamples, selectedTags.toList(), windowMinutes) {
      selectedTags.associateWith { tag -> viewModel.getTrendSamples(tag, windowMinutes) }
    }

  val primaryTag = selectedTags.firstOrNull()
  val primaryMeta = primaryTag?.let { uiState.telemetry[it] }

  Column(modifier = modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
    // Header + Fuente Local / Servidor
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Tendencias Históricas",
          style = MaterialTheme.typography.titleLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${uiState.currentUnit.code} · hasta 4 tags (buffer 300 muestras/tag)",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = if (uiState.historySource == HistorySource.SERVER) "Servidor" else "Local",
          style = MaterialTheme.typography.labelMedium,
          color =
            if (uiState.historySource == HistorySource.SERVER) PipingAmber
            else ProcessCyan,
        )
        Spacer(Modifier.width(6.dp))
        Switch(
          checked = uiState.historySource == HistorySource.SERVER,
          onCheckedChange = { useServer ->
            viewModel.setHistorySource(
              source = if (useServer) HistorySource.SERVER else HistorySource.LOCAL,
              selectedTags = selectedTags.toList(),
              windowMinutes = windowMinutes,
            )
          },
          modifier = Modifier.testTag("trends_source_switch"),
        )
      }
    }

    if (uiState.historySource == HistorySource.SERVER) {
      Spacer(Modifier.height(4.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        if (uiState.serverHistoryLoading) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(6.dp))
            Text("Consultando backend REST…", style = MaterialTheme.typography.labelSmall)
          }
        } else if (uiState.serverHistoryError != null) {
          Text(
            text = "REST: ${uiState.serverHistoryError}",
            style = MaterialTheme.typography.labelSmall,
            color = AlarmRed,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        } else {
          Text(
            text = "Fuente REST: ${uiState.securitySettings.restBaseUrl}",
            style = MaterialTheme.typography.labelSmall,
            color = PumpEmerald,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Row {
          TextButton(onClick = { viewModel.fetchServerHistory(selectedTags.toList(), windowMinutes) }) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("Recargar")
          }
          TextButton(onClick = onOpenSecurity) {
            Text("Config URL")
          }
        }
      }
    }

    Spacer(Modifier.height(6.dp))

    // Controles rápidos: ventana temporal + modo Regen (HDT) + selector tags + CSV
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      listOf(
        5 to "5 min",
        15 to "15 min",
        60 to "1 h",
        null to "Todo",
      ).forEach { (mins, label) ->
        FilterChip(
          selected = windowMinutes == mins,
          onClick = {
            windowMinutes = mins
            if (uiState.historySource == HistorySource.SERVER) {
              viewModel.fetchServerHistory(selectedTags.toList(), mins)
            }
          },
          label = { Text(label, style = MaterialTheme.typography.labelSmall) },
          modifier = Modifier.testTag("trends_window_${mins ?: "all"}"),
        )
      }

      if (uiState.currentUnit == PlantUnit.HDT_2500 && uiState.simulationMode != SimulationMode.MQTT_LIVE) {
        FilterChip(
          selected = uiState.simulationMode == SimulationMode.DEMO_REGEN,
          onClick = {
            val next =
              if (uiState.simulationMode == SimulationMode.DEMO_REGEN) SimulationMode.DEMO_NORMAL
              else SimulationMode.DEMO_REGEN
            viewModel.setSimulationMode(next)
          },
          label = { Text("Regeneración", style = MaterialTheme.typography.labelSmall) },
          modifier = Modifier.testTag("trends_toggle_regen"),
        )
      }

      OutlinedButton(
        onClick = { showTagPicker = true },
        modifier = Modifier.testTag("trends_pick_tags_button"),
      ) {
        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("Tags (${selectedTags.size}/4)", style = MaterialTheme.typography.labelSmall)
      }

      Button(
        onClick = {
          val csv = viewModel.buildTrendsCsv(selectedTags.toList(), windowMinutes)
          val sendIntent =
            Intent(Intent.ACTION_SEND).apply {
              type = "text/csv"
              putExtra(Intent.EXTRA_SUBJECT, "DTI_Twin_Tendencias_${uiState.currentUnit.code}.csv")
              putExtra(Intent.EXTRA_TEXT, csv)
            }
          context.startActivity(Intent.createChooser(sendIntent, "Exportar tendencias CSV"))
        },
        modifier = Modifier.testTag("trends_export_csv_button"),
      ) {
        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("CSV", style = MaterialTheme.typography.labelSmall)
      }
    }

    Spacer(Modifier.height(6.dp))

    // Leyenda interactiva con valores actuales
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      selectedTags.forEachIndexed { idx, tag ->
        val color = SERIES_COLORS[idx % SERIES_COLORS.size]
        val tv = uiState.telemetry[tag]
        Surface(
          color = color.copy(alpha = 0.14f),
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, color.copy(alpha = 0.65f)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(6.dp))
            Text(
              text =
                if (tv != null) "$tag: ${tv.value} ${tv.unit}"
                else tag,
              style = MaterialTheme.typography.labelSmall,
              fontFamily = MonoFontFamily,
              fontWeight = FontWeight.Bold,
              color = color,
            )
          }
        }
      }
    }

    Spacer(Modifier.height(8.dp))

    // Gráfica interactiva Canvas puro de Compose
    Surface(
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
      shape = RoundedCornerShape(12.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
      modifier = Modifier.weight(1f).fillMaxWidth(),
    ) {
      Box(modifier = Modifier.fillMaxSize().padding(10.dp)) {
        MultiSeriesTrendCanvas(
          seriesMap = seriesData,
          orderedTags = selectedTags.toList(),
          minAlarm = primaryMeta?.minAlarm,
          maxAlarm = primaryMeta?.maxAlarm,
          primaryUnit = primaryMeta?.unit.orEmpty(),
          zoomX = zoomX,
          panRatio = panRatio,
          onTransform = { zDelta, panPx, widthPx ->
            val nextZoom = (zoomX * zDelta).coerceIn(1f, 8f)
            val maxShift = (nextZoom - 1f).coerceAtLeast(0f)
            val deltaRatio = if (maxShift > 0f && widthPx > 0f) -panPx / widthPx else 0f
            zoomX = nextZoom
            panRatio = (panRatio + deltaRatio).coerceIn(0f, 1f)
          },
          modifier = Modifier.fillMaxSize().testTag("trends_canvas"),
        )

        if (zoomX > 1.05f) {
          OutlinedButton(
            onClick = {
              zoomX = 1f
              panRatio = 1f
            },
            modifier = Modifier.align(Alignment.TopEnd).testTag("trends_reset_zoom_button"),
          ) {
            Icon(Icons.Filled.ZoomOutMap, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("Restaurar zoom (${(zoomX * 10f).roundToInt() / 10f}x)", style = MaterialTheme.typography.labelSmall)
          }
        }
      }
    }
  }

  if (showTagPicker) {
    val filteredTags =
      allAvailableTags.filter { tagQuery.isBlank() || it.contains(tagQuery.trim(), ignoreCase = true) }
    AlertDialog(
      onDismissRequest = { showTagPicker = false },
      title = { Text("Seleccionar hasta 4 tags") },
      text = {
        Column(modifier = Modifier.fillMaxWidth()) {
          OutlinedTextField(
            value = tagQuery,
            onValueChange = { tagQuery = it },
            placeholder = { Text("Buscar tag (ej. PIC-283A, TI-2504)…") },
            trailingIcon = {
              if (tagQuery.isNotEmpty()) {
                IconButton(onClick = { tagQuery = "" }) {
                  Icon(Icons.Filled.Clear, contentDescription = "Limpiar")
                }
              }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Spacer(Modifier.height(8.dp))
          Column(modifier = Modifier.height(260.dp).verticalScroll(rememberScrollState())) {
            filteredTags.forEach { tag ->
              val checked = selectedTags.contains(tag)
              Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Checkbox(
                  checked = checked,
                  onCheckedChange = { isChecked ->
                    if (isChecked) {
                      if (!selectedTags.contains(tag) && selectedTags.size < 4) {
                        selectedTags.add(tag)
                      }
                    } else if (selectedTags.size > 1) {
                      selectedTags.remove(tag)
                    }
                  },
                )
                Text(
                  text =
                    uiState.telemetry[tag]?.let { "$tag (${it.value} ${it.unit})" } ?: tag,
                  style = MaterialTheme.typography.bodySmall,
                  fontFamily = MonoFontFamily,
                )
              }
            }
          }
        }
      },
      confirmButton = {
        Button(onClick = {
          showTagPicker = false
          if (uiState.historySource == HistorySource.SERVER) {
            viewModel.fetchServerHistory(selectedTags.toList(), windowMinutes)
          }
        }) {
          Text("Aplicar")
        }
      },
    )
  }
}

@Composable
private fun MultiSeriesTrendCanvas(
  seriesMap: Map<String, List<TelemetrySample>>,
  orderedTags: List<String>,
  minAlarm: Double?,
  maxAlarm: Double?,
  primaryUnit: String,
  zoomX: Float,
  panRatio: Float,
  onTransform: (zoomDelta: Float, panX: Float, widthPx: Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

  Canvas(
    modifier =
      modifier.pointerInput(Unit) {
        detectTransformGestures { _, pan, zoom, _ ->
          onTransform(zoom, pan.x, size.width.toFloat())
        }
      }
  ) {
    val leftPad = 56.dp.toPx()
    val rightPad = 14.dp.toPx()
    val topPad = 16.dp.toPx()
    val bottomPad = 26.dp.toPx()

    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(10f)
    val plotH = (size.height - topPad - bottomPad).coerceAtLeast(10f)

    val allSamples = orderedTags.flatMap { seriesMap[it].orEmpty() }
    if (allSamples.isEmpty()) return@Canvas

    val visibleMap =
      orderedTags.associateWith { tag ->
        val full = seriesMap[tag].orEmpty()
        if (full.size <= 2 || zoomX <= 1.01f) {
          full
        } else {
          val count = (full.size / zoomX).roundToInt().coerceIn(2, full.size)
          val maxStart = (full.size - count).coerceAtLeast(0)
          val startIdx = (maxStart * panRatio).roundToInt().coerceIn(0, maxStart)
          full.subList(startIdx, startIdx + count)
        }
      }

    val visibleValues = visibleMap.values.flatten().map { it.value }.toMutableList()
    if (orderedTags.size == 1 && minAlarm != null && maxAlarm != null) {
      visibleValues.add(minAlarm)
      visibleValues.add(maxAlarm)
    }

    val minY = visibleValues.minOrNull() ?: 0.0
    val maxY = visibleValues.maxOrNull() ?: 100.0
    val spanY = (maxY - minY).takeIf { it > 1e-6 } ?: 1.0
    val yMinPadded = minY - spanY * 0.08
    val yMaxPadded = maxY + spanY * 0.08
    val paddedSpan = (yMaxPadded - yMinPadded).takeIf { it > 1e-6 } ?: 1.0

    fun yFor(v: Double): Float {
      val norm = ((v - yMinPadded) / paddedSpan).toFloat().coerceIn(0f, 1f)
      return topPad + (1f - norm) * plotH
    }

    // Rejilla horizontal + etiquetas eje Y
    val textPaint =
      android.graphics.Paint().apply {
        color = android.graphics.Color.parseColor("#94A3B8")
        textSize = 10.dp.toPx()
        isAntiAlias = true
      }

    for (step in 0..4) {
      val frac = step / 4f
      val y = topPad + frac * plotH
      val valAtLine = yMaxPadded - frac * paddedSpan
      drawLine(
        color = Color(0xFF2B4159).copy(alpha = 0.55f),
        start = Offset(leftPad, y),
        end = Offset(leftPad + plotW, y),
        strokeWidth = 1.dp.toPx(),
      )
      val label =
        String.format(Locale.US, "%.1f", valAtLine) +
          if (step == 0 && primaryUnit.isNotBlank()) " $primaryUnit" else ""
      drawContext.canvas.nativeCanvas.drawText(label, 4.dp.toPx(), y + 3.dp.toPx(), textPaint)
    }

    // Líneas discontinuas de alarma (minAlarm / maxAlarm) para tag principal
    if (minAlarm != null && maxAlarm != null && maxAlarm > minAlarm) {
      val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
      listOf(minAlarm to PipingAmber, maxAlarm to AlarmRed).forEach { (lim, col) ->
        if (lim in yMinPadded..yMaxPadded) {
          val yLim = yFor(lim)
          drawLine(
            color = col.copy(alpha = 0.8f),
            start = Offset(leftPad, yLim),
            end = Offset(leftPad + plotW, yLim),
            strokeWidth = 1.4.dp.toPx(),
            pathEffect = dash,
          )
        }
      }
    }

    // Series de tiempo
    orderedTags.forEachIndexed { idx, tag ->
      val pts = visibleMap[tag].orEmpty()
      if (pts.isEmpty()) return@forEachIndexed
      val color = SERIES_COLORS[idx % SERIES_COLORS.size]
      if (pts.size == 1) {
        val y = yFor(pts.first().value)
        drawCircle(color = color, radius = 4.dp.toPx(), center = Offset(leftPad + plotW * 0.5f, y))
        return@forEachIndexed
      }
      val path = Path()
      val stepX = plotW / (pts.size - 1).coerceAtLeast(1)
      pts.forEachIndexed { pIdx, sample ->
        val x = leftPad + pIdx * stepX
        val y = yFor(sample.value)
        if (pIdx == 0) path.moveTo(x, y) else path.lineTo(x, y)
      }
      drawPath(
        path = path,
        color = color,
        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
      )
    }

    // Etiquetas eje X (hora local inicio / centro / fin)
    val refPts = orderedTags.firstNotNullOfOrNull { visibleMap[it]?.takeIf { l -> l.isNotEmpty() } }
    if (refPts != null) {
      val indices = listOf(0, refPts.size / 2, refPts.lastIndex).distinct()
      indices.forEach { i ->
        val x =
          if (refPts.size == 1) leftPad + plotW * 0.5f
          else leftPad + (i.toFloat() / (refPts.size - 1)) * plotW
        val tStr = timeFormatter.format(Date(refPts[i].timestampEpochMs))
        val alignedX = x.coerceIn(leftPad, leftPad + plotW - 44.dp.toPx())
        drawContext.canvas.nativeCanvas.drawText(
          tStr,
          alignedX,
          size.height - 6.dp.toPx(),
          textPaint,
        )
      }
    }
  }
}

@Composable
private fun rememberFloatStateOfCompat(initial: Float) =
  remember { androidx.compose.runtime.mutableFloatStateOf(initial) }
