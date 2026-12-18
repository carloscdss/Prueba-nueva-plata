package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.EquipmentItem
import com.example.data.PipeLine
import com.example.data.PlantRegistry
import com.example.data.PlantUnit
import com.example.data.SimulationMode
import com.example.ui.PlantTwinUiState
import com.example.ui.PlantTwinViewModel
import com.example.ui.components.formatZoneShortLabel
import com.example.ui.theme.AlarmRed
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PipingAmber
import com.example.ui.theme.ProcessCyan
import com.example.ui.theme.PumpEmerald
import kotlin.math.hypot
import kotlinx.coroutines.delay

private data class SynopticNode(
  val equipment: EquipmentItem,
  val col: Int,
  val x: Float,
  val y: Float,
  val w: Float,
  val h: Float,
)

private val HDT_ZONE_COLUMNS =
  mapOf(
    "Z1_BOMBEO" to 0,
    "Z2_PRECALENTAMIENTO" to 1,
    "Z3_HORNO_REACTOR" to 2,
    "Z4_CONDENSACION_FLASH" to 3,
    "Z5_FRACCIONAMIENTO" to 4,
    "Z6_RECICLO_H2" to 2, // Rama inferior de reciclo bajo reactor/flash
  )

private val ALK_ZONE_COLUMNS =
  mapOf(
    "Z1_ALMACENAMIENTO_ACIDO" to 0,
    "Z2_REACCION_TREN_A" to 1,
    "Z3_REACCION_TREN_B" to 1,
    "Z4_REGENERACION_KOH" to 2,
    "Z5_DESPOJADOR_ISOBUTANO" to 3,
    "Z6_DEPROPANIZADORA" to 4,
    "Z7_NEUTRALIZACION_ALIVIO" to 5,
    "Z8_SERVICIOS_PURGA" to 5,
  )

/**
 * Sinóptico 2D interactivo estilo mímico de sala de control en Canvas puro de Compose
 * (sin WebView adicional, reutilizando directamente los registros JSON y telemetría StateFlow).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Synoptic2DScreen(
  uiState: PlantTwinUiState,
  viewModel: PlantTwinViewModel,
  onOpenIn3D: (String) -> Unit,
  onAskGemini: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var flowAnimated by rememberSaveable { mutableStateOf(true) }
  var scale by remember { mutableFloatStateOf(1f) }
  var panX by remember { mutableFloatStateOf(0f) }
  var panY by remember { mutableFloatStateOf(0f) }
  var dashPhase by remember { mutableFloatStateOf(0f) }

  LaunchedEffect(flowAnimated) {
    while (flowAnimated) {
      dashPhase = (dashPhase + 2.5f) % 28f
      delay(60L)
    }
  }

  val registry = uiState.registry
  val layoutNodes = remember(registry) { buildSynopticLayout(registry) }
  val nodeByTag = remember(layoutNodes) { layoutNodes.associateBy { it.equipment.tagDti } }
  val selectedEq = uiState.selectedEquipment

  Column(modifier = modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
    // Header + selector unidad
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Sinóptico 2D de Proceso",
          style = MaterialTheme.typography.titleLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${uiState.currentUnit.displayName} · Flujo P&ID interactivo",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PlantUnit.entries.forEach { unit ->
          FilterChip(
            selected = uiState.currentUnit == unit,
            onClick = {
              scale = 1f
              panX = 0f
              panY = 0f
              viewModel.loadUnit(unit)
            },
            label = { Text(unit.code, style = MaterialTheme.typography.labelMedium) },
            modifier = Modifier.testTag("synoptic_unit_${unit.code}"),
          )
        }
      }
    }

    Spacer(Modifier.height(6.dp))

    // Barra de herramientas del sinóptico
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilterChip(
        selected = flowAnimated,
        onClick = { flowAnimated = !flowAnimated },
        leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp)) },
        label = { Text("Flujo", style = MaterialTheme.typography.labelSmall) },
        modifier = Modifier.testTag("synoptic_flow_toggle"),
      )

      if (uiState.currentUnit == PlantUnit.HDT_2500 && uiState.simulationMode != SimulationMode.MQTT_LIVE) {
        FilterChip(
          selected = uiState.simulationMode == SimulationMode.DEMO_REGEN,
          onClick = {
            val next =
              if (uiState.simulationMode == SimulationMode.DEMO_REGEN) SimulationMode.DEMO_NORMAL
              else SimulationMode.DEMO_REGEN
            viewModel.setSimulationMode(next)
          },
          label = { Text("Regeneración PIC-283B", style = MaterialTheme.typography.labelSmall) },
          modifier = Modifier.testTag("synoptic_regen_toggle"),
        )
      }

      Spacer(Modifier.weight(1f))

      OutlinedButton(
        onClick = {
          scale = 1f
          panX = 0f
          panY = 0f
        },
        modifier = Modifier.testTag("synoptic_fit_button"),
      ) {
        Icon(Icons.Filled.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("Ajustar", style = MaterialTheme.typography.labelSmall)
      }
    }

    Spacer(Modifier.height(6.dp))

    // Lienzo 2D interactivo
    Surface(
      color = Color(0xFF09131F),
      shape = RoundedCornerShape(12.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
      modifier = Modifier.weight(1f).fillMaxWidth(),
    ) {
      Canvas(
        modifier =
          Modifier.fillMaxSize()
            .pointerInput(layoutNodes, scale, panX, panY) {
              detectTransformGestures { _, pan, zoom, _ ->
                scale = (scale * zoom).coerceIn(0.65f, 3.2f)
                panX += pan.x
                panY += pan.y
              }
            }
            .pointerInput(layoutNodes, scale, panX, panY) {
              detectTapGestures { offset ->
                val hit = findTappedNode(offset, size.width.toFloat(), size.height.toFloat(), layoutNodes, scale, panX, panY)
                if (hit != null) {
                  viewModel.selectEquipmentByTag(hit.equipment.tagDti, focusCamera = false)
                }
              }
            }
            .testTag("synoptic_2d_canvas"),
      ) {
        if (layoutNodes.isEmpty()) return@Canvas

        val worldW = layoutNodes.maxOf { it.x + it.w } + 80f
        val worldH = layoutNodes.maxOf { it.y + it.h } + 90f
        val baseScale = minOf(size.width / worldW, size.height / worldH) * 0.94f
        val effScale = baseScale * scale
        val originX = (size.width - worldW * effScale) * 0.5f + panX
        val originY = (size.height - worldH * effScale) * 0.5f + panY

        fun toScreen(wx: Float, wy: Float): Offset =
          Offset(originX + wx * effScale, originY + wy * effScale)

        val isRegenHdt =
          uiState.currentUnit == PlantUnit.HDT_2500 &&
            uiState.simulationMode == SimulationMode.DEMO_REGEN

        // Dibujar tuberías / líneas de flujo
        registry?.pipes.orEmpty().forEach { pipe ->
          val src = resolvePipeNode(pipe.from, nodeByTag) ?: return@forEach
          val dst = resolvePipeNode(pipe.to, nodeByTag) ?: return@forEach
          val p1 = toScreen(src.x + src.w, src.y + src.h * 0.5f)
          val p2 = toScreen(dst.x, dst.y + dst.h * 0.5f)

          val isRecycleLine =
            pipe.from.contains("D-2502") && pipe.to.contains("D-2506") ||
              pipe.to.contains("G-2510") || pipe.service.contains("H2", ignoreCase = true) &&
              (pipe.from == "D-2502" || pipe.from == "D-2506")
          val isFlarePurge =
            pipe.isCarSealOpen ||
              pipe.service.contains("HP-31X", ignoreCase = true) ||
              pipe.service.contains("antorcha", ignoreCase = true) ||
              pipe.service.contains("mechurrio", ignoreCase = true)

          val pipeColor =
            when {
              isRegenHdt && isFlarePurge -> PipingAmber
              isRegenHdt && isRecycleLine -> Color(0xFF475569).copy(alpha = 0.30f)
              pipe.isCarSealOpen -> PipingAmber.copy(alpha = 0.85f)
              else -> ProcessCyan.copy(alpha = 0.72f)
            }
          val strokePx = ((pipe.diameterIn / 6f).coerceIn(1.6f, 4.5f)).dp.toPx()
          val dashEffect =
            if (flowAnimated && !(isRegenHdt && isRecycleLine)) {
              PathEffect.dashPathEffect(floatArrayOf(18f, 10f), -dashPhase)
            } else {
              null
            }

          val midX = (p1.x + p2.x) * 0.5f
          val path =
            Path().apply {
              moveTo(p1.x, p1.y)
              lineTo(midX, p1.y)
              lineTo(midX, p2.y)
              lineTo(p2.x, p2.y)
            }
          drawPath(
            path = path,
            color = pipeColor,
            style = Stroke(width = strokePx, pathEffect = dashEffect),
          )
          // Punta de flecha en destino
          drawCircle(color = pipeColor, radius = 3.2.dp.toPx(), center = p2)

          // Etiqueta de candado en car-seal open o servicio principal
          if (pipe.isCarSealOpen || (isRegenHdt && isFlarePurge)) {
            val midPt = Offset(midX, (p1.y + p2.y) * 0.5f)
            drawCircle(color = PipingAmber, radius = 5.dp.toPx(), center = midPt)
          }
        }

        // Rama de purga explícita D-2502 → antorcha HP-31X cuando HDT-2500 está en Regeneración
        if (uiState.currentUnit == PlantUnit.HDT_2500) {
          val flashNode = nodeByTag["D-2502"]
          if (flashNode != null) {
            val start = toScreen(flashNode.x + flashNode.w * 0.5f, flashNode.y)
            val end = toScreen(flashNode.x + flashNode.w * 0.5f, (flashNode.y - 46f).coerceAtLeast(12f))
            val purgeColor = if (isRegenHdt) PipingAmber else Color(0xFF475569).copy(alpha = 0.45f)
            val dashEffect =
              if (flowAnimated && isRegenHdt) PathEffect.dashPathEffect(floatArrayOf(16f, 8f), -dashPhase) else null
            drawLine(
              color = purgeColor,
              start = start,
              end = end,
              strokeWidth = if (isRegenHdt) 3.4.dp.toPx() else 1.5.dp.toPx(),
              pathEffect = dashEffect,
            )
            val flarePaint =
              android.graphics.Paint().apply {
                color = if (isRegenHdt) android.graphics.Color.parseColor("#F59E0B") else android.graphics.Color.parseColor("#64748B")
                textSize = (9f * scale).coerceIn(8f, 13f).dp.toPx()
                isAntiAlias = true
              }
            drawContext.canvas.nativeCanvas.drawText(
              if (isRegenHdt) "PURGA HP-31X (PIC-283B 42%)" else "HP-31X (CSO)",
              end.x - 42.dp.toPx(),
              end.y - 4.dp.toPx(),
              flarePaint,
            )
          }
        }

        val tagPaint =
          android.graphics.Paint().apply {
            textSize = (10f * scale).coerceIn(8f, 14f).dp.toPx()
            isFakeBoldText = true
            isAntiAlias = true
          }
        val valPaint =
          android.graphics.Paint().apply {
            textSize = (8.8f * scale).coerceIn(7f, 12f).dp.toPx()
            isAntiAlias = true
          }

        // Dibujar nodos ISA-5.1
        layoutNodes.forEach { node ->
          val eq = node.equipment
          val topLeft = toScreen(node.x, node.y)
          val nW = node.w * effScale
          val nH = node.h * effScale
          val isSelected = selectedEq?.tagDti == eq.tagDti
          val isAlarmEq =
            uiState.activeAlarmEquipments.contains(eq.tagDti) ||
              uiState.forcedAlarmEquipment == eq.tagDti ||
              eq.instruments.any { uiState.telemetry[it]?.alarm == true }

          val borderColor =
            when {
              isAlarmEq -> AlarmRed
              isSelected -> PipingAmber
              else -> ProcessCyan.copy(alpha = 0.8f)
            }
          val fillColor =
            when {
              isAlarmEq -> AlarmRed.copy(alpha = 0.22f)
              isSelected -> ProcessCyan.copy(alpha = 0.20f)
              else -> Color(0xFF132235)
            }

          drawEquipmentSymbol(
            eqType = eq.type,
            topLeft = topLeft,
            boxSize = Size(nW, nH),
            fillColor = fillColor,
            borderColor = borderColor,
            isSelected = isSelected,
          )

          tagPaint.color =
            when {
              isAlarmEq -> android.graphics.Color.parseColor("#EF4444")
              isSelected -> android.graphics.Color.parseColor("#F59E0B")
              else -> android.graphics.Color.parseColor("#F1F5F9")
            }
          drawContext.canvas.nativeCanvas.drawText(
            eq.tagDti,
            topLeft.x + 2.dp.toPx(),
            topLeft.y + nH + 11.dp.toPx(),
            tagPaint,
          )

          val mainInst = eq.instruments.firstOrNull()
          val tv = mainInst?.let { uiState.telemetry[it] }
          if (tv != null) {
            valPaint.color =
              if (tv.alarm) android.graphics.Color.parseColor("#EF4444")
              else android.graphics.Color.parseColor("#38BDF8")
            drawContext.canvas.nativeCanvas.drawText(
              "${tv.value} ${tv.unit}",
              topLeft.x + 2.dp.toPx(),
              topLeft.y + nH + 22.dp.toPx(),
              valPaint,
            )
          }
        }
      }
    }

    // Panel inferior del equipo seleccionado en Sinóptico
    if (selectedEq != null) {
      Spacer(Modifier.height(8.dp))
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "${selectedEq.tagDti} · Lámina ${selectedEq.lamina}",
              style = MaterialTheme.typography.titleSmall,
              fontFamily = MonoFontFamily,
              color = ProcessCyan,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = formatZoneShortLabel(selectedEq.zone),
              style = MaterialTheme.typography.labelSmall,
              color = PipingAmber,
            )
          }
          Text(
            text = selectedEq.function,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (selectedEq.instruments.isNotEmpty()) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              selectedEq.instruments.take(4).forEach { inst ->
                val tv = uiState.telemetry[inst]
                val txt = if (tv != null) "$inst: ${tv.value} ${tv.unit}" else inst
                Text(
                  text = txt,
                  style = MaterialTheme.typography.labelSmall,
                  fontFamily = MonoFontFamily,
                  color = if (tv?.alarm == true) AlarmRed else PumpEmerald,
                )
              }
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = { onOpenIn3D(selectedEq.tagDti) },
              modifier = Modifier.weight(1f).testTag("synoptic_open_3d_button"),
            ) {
              Icon(Icons.Filled.ViewInAr, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.action_view_in_3d), maxLines = 1)
            }
            OutlinedButton(
              onClick = { onAskGemini(selectedEq.tagDti) },
              modifier = Modifier.weight(1f).testTag("synoptic_ask_ai_button"),
            ) {
              Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.action_ask_gemini), maxLines = 1)
            }
          }
        }
      }
    }
  }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawEquipmentSymbol(
  eqType: String,
  topLeft: Offset,
  boxSize: Size,
  fillColor: Color,
  borderColor: Color,
  isSelected: Boolean,
) {
  val stroke = Stroke(width = if (isSelected) 2.5.dp.toPx() else 1.5.dp.toPx())
  val cx = topLeft.x + boxSize.width * 0.5f
  val cy = topLeft.y + boxSize.height * 0.5f

  when {
    eqType.contains("pump") -> {
      val r = minOf(boxSize.width, boxSize.height) * 0.44f
      drawCircle(color = fillColor, radius = r, center = Offset(cx, cy))
      drawCircle(color = borderColor, radius = r, center = Offset(cx, cy), style = stroke)
      val tri =
        Path().apply {
          moveTo(cx - r * 0.45f, cy - r * 0.5f)
          lineTo(cx + r * 0.55f, cy)
          lineTo(cx - r * 0.45f, cy + r * 0.5f)
          close()
        }
      drawPath(tri, color = borderColor, style = Stroke(width = 1.4.dp.toPx()))
    }

    eqType.contains("exchanger") -> {
      val r = minOf(boxSize.width, boxSize.height) * 0.44f
      drawCircle(color = fillColor, radius = r, center = Offset(cx, cy))
      drawCircle(color = borderColor, radius = r, center = Offset(cx, cy), style = stroke)
      val zig =
        Path().apply {
          moveTo(cx - r * 0.7f, cy)
          lineTo(cx - r * 0.25f, cy - r * 0.45f)
          lineTo(cx + r * 0.25f, cy + r * 0.45f)
          lineTo(cx + r * 0.7f, cy)
        }
      drawPath(zig, color = borderColor, style = Stroke(width = 1.4.dp.toPx()))
    }

    eqType.contains("furnace") -> {
      drawRoundRect(
        color = fillColor,
        topLeft = topLeft,
        size = boxSize,
        cornerRadius = CornerRadius(4.dp.toPx()),
      )
      drawRoundRect(
        color = borderColor,
        topLeft = topLeft,
        size = boxSize,
        cornerRadius = CornerRadius(4.dp.toPx()),
        style = stroke,
      )
      val flame =
        Path().apply {
          moveTo(cx, topLeft.y + boxSize.height * 0.22f)
          lineTo(cx + boxSize.width * 0.22f, topLeft.y + boxSize.height * 0.75f)
          lineTo(cx - boxSize.width * 0.22f, topLeft.y + boxSize.height * 0.75f)
          close()
        }
      drawPath(flame, color = PipingAmber, style = Stroke(width = 1.5.dp.toPx()))
    }

    eqType.contains("compressor") -> {
      val trap =
        Path().apply {
          moveTo(topLeft.x, topLeft.y)
          lineTo(topLeft.x + boxSize.width, topLeft.y + boxSize.height * 0.22f)
          lineTo(topLeft.x + boxSize.width, topLeft.y + boxSize.height * 0.78f)
          lineTo(topLeft.x, topLeft.y + boxSize.height)
          close()
        }
      drawPath(trap, color = fillColor)
      drawPath(trap, color = borderColor, style = stroke)
    }

    eqType.contains("tower") -> {
      drawRoundRect(
        color = fillColor,
        topLeft = topLeft,
        size = boxSize,
        cornerRadius = CornerRadius(12.dp.toPx()),
      )
      drawRoundRect(
        color = borderColor,
        topLeft = topLeft,
        size = boxSize,
        cornerRadius = CornerRadius(12.dp.toPx()),
        style = stroke,
      )
      for (i in 1..3) {
        val ty = topLeft.y + boxSize.height * (i / 4f)
        drawLine(
          color = borderColor.copy(alpha = 0.7f),
          start = Offset(topLeft.x + 3.dp.toPx(), ty),
          end = Offset(topLeft.x + boxSize.width - 3.dp.toPx(), ty),
          strokeWidth = 1.dp.toPx(),
        )
      }
    }

    else -> {
      drawRoundRect(
        color = fillColor,
        topLeft = topLeft,
        size = boxSize,
        cornerRadius = CornerRadius(8.dp.toPx()),
      )
      drawRoundRect(
        color = borderColor,
        topLeft = topLeft,
        size = boxSize,
        cornerRadius = CornerRadius(8.dp.toPx()),
        style = stroke,
      )
    }
  }
}

private fun buildSynopticLayout(registry: PlantRegistry?): List<SynopticNode> {
  if (registry == null) return emptyList()
  val colMap =
    if (registry.unit == PlantUnit.HDT_2500) HDT_ZONE_COLUMNS else ALK_ZONE_COLUMNS

  val grouped = LinkedHashMap<Int, MutableList<EquipmentItem>>()
  registry.equipments.forEach { eq ->
    val c = colMap[eq.zone] ?: 0
    grouped.getOrPut(c) { mutableListOf() }.add(eq)
  }

  val nodes = mutableListOf<SynopticNode>()
  val colSpacing = 175f
  val rowSpacing = 98f
  grouped.keys.sorted().forEach { col ->
    val items = grouped[col].orEmpty()
    items.forEachIndexed { idx, eq ->
      val isTower = eq.type.contains("tower") || eq.type.contains("reactor")
      val w = if (isTower) 54f else 66f
      val h = if (isTower) 64f else 44f
      val x = 44f + col * colSpacing
      val extraY = if (registry.unit == PlantUnit.HDT_2500 && eq.zone == "Z6_RECICLO_H2") 140f else 0f
      val y = 60f + idx * rowSpacing + extraY
      nodes.add(SynopticNode(eq, col, x, y, w, h))
    }
  }
  return nodes
}

private fun resolvePipeNode(ref: String, nodeByTag: Map<String, SynopticNode>): SynopticNode? {
  nodeByTag[ref]?.let { return it }
  val firstPart = ref.substringBefore(' ').substringBefore('/').trim()
  return nodeByTag[firstPart]
    ?: nodeByTag.entries.firstOrNull { it.key.startsWith(firstPart, ignoreCase = true) }?.value
}

private fun findTappedNode(
  tapOffset: Offset,
  viewW: Float,
  viewH: Float,
  nodes: List<SynopticNode>,
  scale: Float,
  panX: Float,
  panY: Float,
): SynopticNode? {
  if (nodes.isEmpty()) return null
  val worldW = nodes.maxOf { it.x + it.w } + 80f
  val worldH = nodes.maxOf { it.y + it.h } + 90f
  val effScale = minOf(viewW / worldW, viewH / worldH) * 0.94f * scale
  val originX = (viewW - worldW * effScale) * 0.5f + panX
  val originY = (viewH - worldH * effScale) * 0.5f + panY

  return nodes.minByOrNull { node ->
    val cx = originX + (node.x + node.w * 0.5f) * effScale
    val cy = originY + (node.y + node.h * 0.5f) * effScale
    val hitRadius = maxOf(node.w, node.h) * effScale * 0.72f
    val dist = hypot(tapOffset.x - cx, tapOffset.y - cy)
    if (dist <= hitRadius.coerceAtLeast(36f)) dist else Float.MAX_VALUE
  }?.takeIf { node ->
    val cx = originX + (node.x + node.w * 0.5f) * effScale
    val cy = originY + (node.y + node.h * 0.5f) * effScale
    val hitRadius = (maxOf(node.w, node.h) * effScale * 0.72f).coerceAtLeast(36f)
    hypot(tapOffset.x - cx, tapOffset.y - cy) <= hitRadius
  }
}
