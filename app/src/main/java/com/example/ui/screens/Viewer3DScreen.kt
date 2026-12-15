package com.example.ui.screens

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.EquipmentItem
import com.example.data.MqttConnectionState
import com.example.data.PlantUnit
import com.example.data.SimulationMode
import com.example.data.TelemetryTagValue
import com.example.ui.PlantTwinUiState
import com.example.ui.PlantTwinViewModel
import com.example.ui.theme.AlarmRed
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PipingAmber
import com.example.ui.theme.ProcessCyan
import com.example.ui.theme.PumpEmerald
import org.json.JSONObject

private const val VIRTUAL_HOST = "https://local.dti.app"

@Composable
fun Viewer3DScreen(
  uiState: PlantTwinUiState,
  viewModel: PlantTwinViewModel,
  onAskGeminiAboutEquipment: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var loadedUnitInWeb by remember { mutableStateOf<PlantUnit?>(null) }
  var isSceneReady by remember { mutableStateOf(false) }
  var showRotationBanner by rememberSaveable { mutableStateOf(true) }
  var showLayersBar by rememberSaveable { mutableStateOf(false) }
  var showInspector by rememberSaveable { mutableStateOf(true) }

  // Synchronize WebView when state updates
  LaunchedEffect(uiState.currentUnit, isSceneReady, webViewRef) {
    val wv = webViewRef ?: return@LaunchedEffect
    if (isSceneReady && loadedUnitInWeb != uiState.currentUnit) {
      loadedUnitInWeb = uiState.currentUnit
      wv.evaluateJavascript("window.Plant3D?.loadUnit('${uiState.currentUnit.name}');", null)
    }
  }

  LaunchedEffect(uiState.selectedZoneId, isSceneReady, webViewRef) {
    val wv = webViewRef ?: return@LaunchedEffect
    if (isSceneReady) {
      val zone = uiState.selectedZoneId ?: "ALL"
      wv.evaluateJavascript("window.Plant3D?.setZoneFilter(${JSONObject.quote(zone)});", null)
    }
  }

  LaunchedEffect(uiState.layers, isSceneReady, webViewRef) {
    val wv = webViewRef ?: return@LaunchedEffect
    if (isSceneReady) {
      val l = uiState.layers
      wv.evaluateJavascript(
        "window.Plant3D?.setLayerVisibility(${l.showPipes}, ${l.showLabels}, ${l.showRacks}, ${l.showFlow});",
        null,
      )
    }
  }

  LaunchedEffect(uiState.simulationMode, uiState.forcedAlarmEquipment, isSceneReady, webViewRef) {
    val wv = webViewRef ?: return@LaunchedEffect
    if (isSceneReady) {
      val alarmArg = uiState.forcedAlarmEquipment?.let { JSONObject.quote(it) } ?: "null"
      wv.evaluateJavascript(
        "window.Plant3D?.setSimulationState('${uiState.simulationMode.name}', $alarmArg);",
        null,
      )
    }
  }

  LaunchedEffect(uiState.pendingFocusTag, isSceneReady, webViewRef) {
    val tag = uiState.pendingFocusTag ?: return@LaunchedEffect
    val wv = webViewRef ?: return@LaunchedEffect
    if (isSceneReady) {
      wv.evaluateJavascript("window.Plant3D?.focusEquipment(${JSONObject.quote(tag)});", null)
      viewModel.clearPendingFocus()
      showInspector = true
    }
  }

  LaunchedEffect(uiState.pendingMqttCommand, isSceneReady, webViewRef) {
    val cmd = uiState.pendingMqttCommand ?: return@LaunchedEffect
    val wv = webViewRef ?: return@LaunchedEffect
    if (isSceneReady) {
      wv.evaluateJavascript(
        "window.Plant3D?.connectMqtt(${JSONObject.quote(cmd.wsUrl)}, ${JSONObject.quote(cmd.username)}, ${JSONObject.quote(cmd.password)});",
        null,
      )
      viewModel.clearPendingMqttCommand()
    }
  }

  LaunchedEffect(uiState.disconnectMqttSignal, isSceneReady, webViewRef) {
    val wv = webViewRef ?: return@LaunchedEffect
    if (isSceneReady && uiState.disconnectMqttSignal > 0L) {
      wv.evaluateJavascript("window.Plant3D?.disconnectMqtt();", null)
    }
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val isLandscapeWide = maxWidth >= 600.dp

    if (isLandscapeWide) {
      // Wide / Landscape Control Room Split View
      Row(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
          Plant3DWebView(
            onWebViewReady = { webViewRef = it },
            onSceneReady = { unitKey ->
              isSceneReady = true
              loadedUnitInWeb = runCatching { PlantUnit.valueOf(unitKey) }.getOrNull()
            },
            onEquipmentSelected = { tag ->
              viewModel.selectEquipmentByTag(tag, focusCamera = false)
              showInspector = true
            },
            onMqttStatus = viewModel::onMqttStatusFromWeb,
            onMqttMessage = viewModel::onMqttMessageFromWeb,
            modifier = Modifier.fillMaxSize(),
          )

          ViewerTopHud(
            uiState = uiState,
            showLayersBar = showLayersBar,
            onToggleLayersBar = { showLayersBar = !showLayersBar },
            onSwitchUnit = { viewModel.loadUnit(it) },
            onSelectZone = { viewModel.selectZone(it) },
            onCameraPreset = { preset ->
              viewModel.setCameraPreset(preset)
              webViewRef?.evaluateJavascript("window.Plant3D?.setCameraPreset('$preset');", null)
            },
            onTogglePipes = viewModel::toggleLayerPipes,
            onToggleLabels = viewModel::toggleLayerLabels,
            onToggleRacks = viewModel::toggleLayerRacks,
            onToggleFlow = viewModel::toggleLayerFlow,
            onOpenMqtt = {
              if (uiState.mqttState == MqttConnectionState.CONNECTED) viewModel.disconnectMqtt()
              else viewModel.openMqttDialog(true)
            },
            onToggleAlarm = viewModel::toggleForcedAlarm,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
          )
        }

        // Right Control-Room Inspector Pane
        Surface(
          modifier = Modifier.width(340.dp).fillMaxHeight(),
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 2.dp,
        ) {
          EquipmentInspectorPanel(
            uiState = uiState,
            onSwitchSimMode = viewModel::setSimulationMode,
            onFocusIn3D = { tag ->
              webViewRef?.evaluateJavascript("window.Plant3D?.focusEquipment(${JSONObject.quote(tag)});", null)
            },
            onAskGemini = onAskGeminiAboutEquipment,
            onClose = null,
          )
        }
      }
    } else {
      // Portrait Handheld View + Rotation Tip + Bottom Inspector Sheet
      Box(modifier = Modifier.fillMaxSize()) {
        Plant3DWebView(
          onWebViewReady = { webViewRef = it },
          onSceneReady = { unitKey ->
            isSceneReady = true
            loadedUnitInWeb = runCatching { PlantUnit.valueOf(unitKey) }.getOrNull()
          },
          onEquipmentSelected = { tag ->
            viewModel.selectEquipmentByTag(tag, focusCamera = false)
            showInspector = true
          },
          onMqttStatus = viewModel::onMqttStatusFromWeb,
          onMqttMessage = viewModel::onMqttMessageFromWeb,
          modifier = Modifier.fillMaxSize(),
        )

        Column(
          modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding(10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          ViewerTopHud(
            uiState = uiState,
            showLayersBar = showLayersBar,
            onToggleLayersBar = { showLayersBar = !showLayersBar },
            onSwitchUnit = { viewModel.loadUnit(it) },
            onSelectZone = { viewModel.selectZone(it) },
            onCameraPreset = { preset ->
              viewModel.setCameraPreset(preset)
              webViewRef?.evaluateJavascript("window.Plant3D?.setCameraPreset('$preset');", null)
            },
            onTogglePipes = viewModel::toggleLayerPipes,
            onToggleLabels = viewModel::toggleLayerLabels,
            onToggleRacks = viewModel::toggleLayerRacks,
            onToggleFlow = viewModel::toggleLayerFlow,
            onOpenMqtt = {
              if (uiState.mqttState == MqttConnectionState.CONNECTED) viewModel.disconnectMqtt()
              else viewModel.openMqttDialog(true)
            },
            onToggleAlarm = viewModel::toggleForcedAlarm,
          )

          AnimatedVisibility(visible = showRotationBanner) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f),
              shape = RoundedCornerShape(10.dp),
              border = androidx.compose.foundation.BorderStroke(1.dp, ProcessCyan.copy(alpha = 0.45f)),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Filled.ScreenRotation,
                  contentDescription = stringResource(R.string.hint_landscape_mode),
                  tint = ProcessCyan,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                  text = stringResource(R.string.hint_landscape_mode),
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.weight(1f),
                )
                IconButton(
                  onClick = { showRotationBanner = false },
                  modifier = Modifier.size(36.dp).testTag("dismiss_rotation_hint_button"),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Cerrar aviso",
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
            }
          }
        }

        if (showInspector && uiState.selectedEquipment != null) {
          Card(
            modifier =
              Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = 285.dp)
                .padding(10.dp),
            colors =
              CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
              ),
            border =
              androidx.compose.foundation.BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
              ),
          ) {
            EquipmentInspectorPanel(
              uiState = uiState,
              onSwitchSimMode = viewModel::setSimulationMode,
              onFocusIn3D = { tag ->
                webViewRef?.evaluateJavascript("window.Plant3D?.focusEquipment(${JSONObject.quote(tag)});", null)
              },
              onAskGemini = onAskGeminiAboutEquipment,
              onClose = { showInspector = false },
            )
          }
        } else if (uiState.selectedEquipment != null) {
          Button(
            onClick = { showInspector = true },
            modifier =
              Modifier.align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("reopen_inspector_button"),
          ) {
            Text(uiState.selectedEquipment.tagDti)
          }
        }
      }
    }
  }

  if (uiState.showMqttDialog) {
    MqttLoginDialog(
      onDismiss = { viewModel.openMqttDialog(false) },
      onConnect = { url, user, pass -> viewModel.connectMqtt(url, user, pass) },
    )
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Plant3DWebView(
  onWebViewReady: (WebView) -> Unit,
  onSceneReady: (String) -> Unit,
  onEquipmentSelected: (String) -> Unit,
  onMqttStatus: (String) -> Unit,
  onMqttMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val mainHandler = remember { Handler(Looper.getMainLooper()) }

  val webView = remember {
    WebView(context).apply {
      layoutParams =
        android.view.ViewGroup.LayoutParams(
          android.view.ViewGroup.LayoutParams.MATCH_PARENT,
          android.view.ViewGroup.LayoutParams.MATCH_PARENT,
        )
      setBackgroundColor(android.graphics.Color.parseColor("#08101A"))

      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
      }

      webChromeClient =
        object : android.webkit.WebChromeClient() {
          override fun onConsoleMessage(
            consoleMessage: android.webkit.ConsoleMessage?
          ): Boolean {
            if (consoleMessage != null) {
              android.util.Log.d(
                "Plant3DWebView",
                "${consoleMessage.messageLevel()}: ${consoleMessage.message()} (${consoleMessage.lineNumber()})",
              )
            }
            return true
          }
        }

      addJavascriptInterface(
        object {
          @JavascriptInterface
          fun onSceneReady(unitKey: String) {
            mainHandler.post { onSceneReady(unitKey) }
          }

          @JavascriptInterface
          fun onEquipmentSelected(tagDti: String) {
            mainHandler.post { onEquipmentSelected(tagDti) }
          }

          @JavascriptInterface
          fun onMqttStatus(status: String) {
            mainHandler.post { onMqttStatus(status) }
          }

          @JavascriptInterface
          fun onMqttMessage(json: String) {
            mainHandler.post { onMqttMessage(json) }
          }
        },
        "AndroidBridge",
      )

      webViewClient =
        object : WebViewClient() {
          override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?,
          ): WebResourceResponse? {
            val uri = request?.url ?: return null
            if (uri.scheme == "https" && uri.host == "local.dti.app") {
              val corsHeaders =
                mapOf(
                  "Access-Control-Allow-Origin" to "*",
                  "Access-Control-Allow-Methods" to "GET, OPTIONS",
                  "Access-Control-Allow-Headers" to "*",
                  "Cache-Control" to "no-cache",
                )
              if (request.method.equals("OPTIONS", ignoreCase = true)) {
                return WebResourceResponse(
                  "text/plain",
                  "UTF-8",
                  204,
                  "No Content",
                  corsHeaders,
                  java.io.ByteArrayInputStream(ByteArray(0)),
                )
              }
              val path = uri.path?.removePrefix("/") ?: return WebResourceResponse(
                "text/plain",
                "UTF-8",
                404,
                "Not Found",
                corsHeaders,
                java.io.ByteArrayInputStream(ByteArray(0)),
              )
              if (path == "favicon.ico") {
                return WebResourceResponse(
                  "image/x-icon",
                  "UTF-8",
                  204,
                  "No Content",
                  corsHeaders,
                  java.io.ByteArrayInputStream(ByteArray(0)),
                )
              }
              val mimeType =
                when {
                  path.endsWith(".html") -> "text/html"
                  path.endsWith(".js") || path.endsWith(".mjs") -> "application/javascript"
                  path.endsWith(".json") -> "application/json"
                  path.endsWith(".css") -> "text/css"
                  else -> "application/octet-stream"
                }
              return try {
                val stream = context.assets.open(path)
                WebResourceResponse(mimeType, "UTF-8", 200, "OK", corsHeaders, stream)
              } catch (_: Exception) {
                WebResourceResponse(
                  "text/plain",
                  "UTF-8",
                  404,
                  "Not Found",
                  corsHeaders,
                  java.io.ByteArrayInputStream(ByteArray(0)),
                )
              }
            }
            return null
          }
        }

      loadUrl("$VIRTUAL_HOST/plant_viewer_3d.html")
    }
  }

  DisposableEffect(webView) {
    onWebViewReady(webView)
    onDispose {
      webView.destroy()
    }
  }

  AndroidView(
    factory = { webView },
    modifier = modifier.testTag("plant_3d_webview"),
  )
}

@Composable
private fun ViewerTopHud(
  uiState: PlantTwinUiState,
  showLayersBar: Boolean,
  onToggleLayersBar: () -> Unit,
  onSwitchUnit: (PlantUnit) -> Unit,
  onSelectZone: (String?) -> Unit,
  onCameraPreset: (String) -> Unit,
  onTogglePipes: () -> Unit,
  onToggleLabels: () -> Unit,
  onToggleRacks: () -> Unit,
  onToggleFlow: () -> Unit,
  onOpenMqtt: () -> Unit,
  onToggleAlarm: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    // Unit Switcher + Status Actions Row
    Row(
      modifier = Modifier.horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      PlantUnit.entries.forEach { unit ->
        val selected = uiState.currentUnit == unit
        FilterChip(
          selected = selected,
          onClick = { onSwitchUnit(unit) },
          label = {
            Text(
              text = if (unit == PlantUnit.ALK_6800) stringResource(R.string.unit_alk6800) else stringResource(R.string.unit_hdt2500),
              style = MaterialTheme.typography.labelMedium,
            )
          },
          modifier = Modifier.testTag("unit_chip_${unit.name.lowercase()}"),
        )
      }

      // MQTT Live Status Button
      val mqttConnected = uiState.mqttState == MqttConnectionState.CONNECTED
      FilterChip(
        selected = mqttConnected,
        onClick = onOpenMqtt,
        leadingIcon = {
          Icon(
            imageVector = Icons.Filled.Sensors,
            contentDescription = "Estado MQTT",
            tint = if (mqttConnected) PumpEmerald else ProcessCyan,
            modifier = Modifier.size(16.dp),
          )
        },
        label = {
          Text(
            text = if (mqttConnected) "MQTT LIVE" else "Demo / MQTT",
            style = MaterialTheme.typography.labelMedium,
          )
        },
        modifier = Modifier.testTag("mqtt_toggle_chip"),
      )

      // Inject Alarm Button
      val hasAlarm = uiState.forcedAlarmEquipment != null
      FilterChip(
        selected = hasAlarm,
        onClick = onToggleAlarm,
        leadingIcon = {
          Icon(
            imageVector = Icons.Filled.NotificationsActive,
            contentDescription = stringResource(R.string.action_inject_alarm),
            tint = if (hasAlarm) AlarmRed else PipingAmber,
            modifier = Modifier.size(16.dp),
          )
        },
        colors =
          FilterChipDefaults.filterChipColors(
            selectedContainerColor = AlarmRed.copy(alpha = 0.25f),
            selectedLabelColor = AlarmRed,
          ),
        label = {
          Text(
            text =
              if (hasAlarm) stringResource(R.string.action_clear_alarm)
              else stringResource(R.string.action_inject_alarm),
            style = MaterialTheme.typography.labelMedium,
          )
        },
        modifier = Modifier.testTag("inject_alarm_chip"),
      )

      // Toggle Camera/Layer Bar
      FilterChip(
        selected = showLayersBar,
        onClick = onToggleLayersBar,
        leadingIcon = {
          Icon(
            imageVector = Icons.Filled.Layers,
            contentDescription = "Capas y cámaras",
            modifier = Modifier.size(16.dp),
          )
        },
        label = { Text("Vistas / Capas", style = MaterialTheme.typography.labelMedium) },
        modifier = Modifier.testTag("layers_toggle_chip"),
      )
    }

    // Expandable Zones + Camera Presets + Layers Row
    AnimatedVisibility(visible = showLayersBar) {
      Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      ) {
        Column(
          modifier = Modifier.padding(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Filled.Videocam,
              contentDescription = "Cámara",
              tint = ProcessCyan,
              modifier = Modifier.size(16.dp),
            )
            listOf(
              "isometric" to "Isométrica",
              "top" to "Planta 2D",
              "rack" to "Rack E-O",
              "south" to "Vista Sur",
            ).forEach { (key, label) ->
              FilterChip(
                selected = uiState.cameraPreset == key,
                onClick = { onCameraPreset(key) },
                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("camera_preset_$key"),
              )
            }
          }

          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            FilterChip(
              selected = uiState.layers.showPipes,
              onClick = onTogglePipes,
              label = { Text("Tuberías", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("layer_pipes_chip"),
            )
            FilterChip(
              selected = uiState.layers.showRacks,
              onClick = onToggleRacks,
              label = { Text("Rack E-O", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("layer_racks_chip"),
            )
            FilterChip(
              selected = uiState.layers.showFlow,
              onClick = onToggleFlow,
              label = { Text("Flujo", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("layer_flow_chip"),
            )
            FilterChip(
              selected = uiState.layers.showLabels,
              onClick = onToggleLabels,
              label = { Text("Tags 3D", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("layer_labels_chip"),
            )
          }

          // Zone selector
          val zones = uiState.registry?.zones.orEmpty()
          if (zones.isNotEmpty()) {
            Row(
              modifier = Modifier.horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              FilterChip(
                selected = uiState.selectedZoneId == null,
                onClick = { onSelectZone(null) },
                label = { Text("Todas las zonas", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("zone_filter_all"),
              )
              zones.forEach { z ->
                FilterChip(
                  selected = uiState.selectedZoneId == z.id,
                  onClick = { onSelectZone(z.id) },
                  label = {
                    Text(
                      z.id.substringBefore('_') + " " + z.id.substringAfter('_').take(10),
                      style = MaterialTheme.typography.labelSmall,
                    )
                  },
                  modifier = Modifier.testTag("zone_filter_${z.id}"),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EquipmentInspectorPanel(
  uiState: PlantTwinUiState,
  onSwitchSimMode: (SimulationMode) -> Unit,
  onFocusIn3D: (String) -> Unit,
  onAskGemini: () -> Unit,
  onClose: (() -> Unit)?,
) {
  val eq = uiState.selectedEquipment
  if (eq == null) {
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
      Text(
        text = "Toca cualquier equipo en el modelo 3D para inspeccionar su lámina DTI y telemetría.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    return
  }

  val isAlarmEq =
    uiState.forcedAlarmEquipment == eq.tagDti ||
      eq.instruments.any { uiState.telemetry[it]?.alarm == true }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.size(10.dp)
              .clip(CircleShape)
              .background(if (isAlarmEq) AlarmRed else PumpEmerald)
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = eq.tagDti,
              style = MaterialTheme.typography.titleLarge,
              fontFamily = MonoFontFamily,
              color = if (isAlarmEq) AlarmRed else ProcessCyan,
            )
            if (!eq.alias.isNullOrBlank()) {
              Spacer(Modifier.width(8.dp))
              Text(
                text = "(${eq.alias})",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          Text(
            text = "Lámina ${eq.lamina} · ${eq.zone}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (onClose != null) {
          IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Ocultar inspector")
          }
        }
      }
    }

    item {
      Text(
        text = eq.function,
        style = MaterialTheme.typography.bodyMedium,
      )
    }

    // HDT-2500 Split-range PIC-283A/B toggle when inspecting D-2502 or HDT-2500
    if (uiState.currentUnit == PlantUnit.HDT_2500 &&
      uiState.mqttState != MqttConnectionState.CONNECTED
    ) {
      item {
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Lazo PIC-283A/B:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              FilterChip(
                selected = uiState.simulationMode == SimulationMode.DEMO_NORMAL,
                onClick = { onSwitchSimMode(SimulationMode.DEMO_NORMAL) },
                label = { Text("Normal", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("pic283_normal_chip"),
              )
              FilterChip(
                selected = uiState.simulationMode == SimulationMode.DEMO_REGEN,
                onClick = { onSwitchSimMode(SimulationMode.DEMO_REGEN) },
                label = { Text("Regen.", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("pic283_regen_chip"),
              )
            }
          }
        }
      }
    }

    // Car-Seal Open safety note if applicable
    val relatedPipes =
      uiState.registry?.pipes.orEmpty().filter {
        it.from.equals(eq.tagDti, true) || it.to.equals(eq.tagDti, true)
      }
    val hasCso = relatedPipes.any { it.isCarSealOpen }
    if (hasCso) {
      item {
        Surface(
          color = PipingAmber.copy(alpha = 0.16f),
          shape = RoundedCornerShape(10.dp),
          border = androidx.compose.foundation.BorderStroke(1.dp, PipingAmber.copy(alpha = 0.55f)),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Filled.Lock,
              contentDescription = "Car-Seal Open",
              tint = PipingAmber,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = "Conectado a cabezal de alivio con válvulas Car-Seal Open (CSO).",
              style = MaterialTheme.typography.bodySmall,
              color = PipingAmber,
            )
          }
        }
      }
    }

    // Telemetry Table
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Instrumentos & Telemetría (${eq.instruments.size})",
          style = MaterialTheme.typography.titleMedium,
        )
        Text(
          text = uiState.mqttStatusDetail,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    items(eq.instruments, key = { it }) { tag ->
      val tv = uiState.telemetry[tag]
      TelemetryRow(tag = tag, telemetry = tv)
    }

    item {
      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
      Spacer(Modifier.height(6.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = { onFocusIn3D(eq.tagDti) },
          modifier = Modifier.weight(1f).testTag("focus_equipment_3d_button"),
        ) {
          Text("Enfocar 3D", maxLines = 1)
        }
        Button(
          onClick = onAskGemini,
          modifier = Modifier.weight(1f).testTag("ask_gemini_equipment_button"),
          colors = ButtonDefaults.buttonColors(containerColor = ProcessCyan),
        ) {
          Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.action_ask_gemini), maxLines = 1)
        }
      }
    }
  }
}

@Composable
private fun TelemetryRow(tag: String, telemetry: TelemetryTagValue?) {
  val isAlarm = telemetry?.alarm == true
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .background(
          if (isAlarm) AlarmRed.copy(alpha = 0.18f)
          else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
        .border(
          width = 1.dp,
          color = if (isAlarm) AlarmRed else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
          shape = RoundedCornerShape(8.dp),
        )
        .padding(horizontal = 10.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (isAlarm) {
        Icon(
          imageVector = Icons.Filled.Warning,
          contentDescription = "Alarma activa",
          tint = AlarmRed,
          modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
      }
      Text(
        text = tag,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = if (isAlarm) AlarmRed else MaterialTheme.colorScheme.onSurface,
      )
    }

    Text(
      text =
        if (telemetry != null) "${telemetry.value} ${telemetry.unit}"
        else "—",
      style = MaterialTheme.typography.titleSmall,
      color = if (isAlarm) AlarmRed else ProcessCyan,
    )
  }
}

@Composable
private fun MqttLoginDialog(
  onDismiss: () -> Unit,
  onConnect: (String, String, String) -> Unit,
) {
  var wsUrl by rememberSaveable { mutableStateOf("ws://192.168.1.50:9001") }
  var username by rememberSaveable { mutableStateOf("hdt2500") }
  var password by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.mqtt_dialog_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = stringResource(R.string.mqtt_iec_notice),
          style = MaterialTheme.typography.bodySmall,
          color = PipingAmber,
        )
        OutlinedTextField(
          value = wsUrl,
          onValueChange = { wsUrl = it },
          label = { Text(stringResource(R.string.mqtt_url_label)) },
          singleLine = true,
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
        onClick = { onConnect(wsUrl, username, password) },
        enabled = wsUrl.isNotBlank(),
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
