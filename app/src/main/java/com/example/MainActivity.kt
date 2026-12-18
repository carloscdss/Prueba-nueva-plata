package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.ProcessAiViewModel
import com.example.ai.configureAppCheck
import com.example.ui.PlantTwinViewModel
import com.example.ui.components.AlarmSummaryBanner
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.AlarmsScreen
import com.example.ui.screens.DtiCatalogScreen
import com.example.ui.screens.SecurityAboutScreen
import com.example.ui.screens.Synoptic2DScreen
import com.example.ui.screens.TrendsScreen
import com.example.ui.screens.Viewer3DScreen
import com.example.ui.theme.DtiTwinTheme
import com.example.ui.theme.ProcessCyan

const val ROUTE_VIEWER_3D = "viewer_3d"
const val ROUTE_SYNOPTIC_2D = "synoptic_2d"
const val ROUTE_CATALOG_DTI = "catalog_dti"
const val ROUTE_ALARMS = "alarms"
const val ROUTE_TRENDS = "trends"
const val ROUTE_AI_ASSISTANT = "ai_assistant"
const val ROUTE_SECURITY = "security_about"

private data class NavDestination(
  val route: String,
  val labelRes: Int,
  val icon: ImageVector,
  val testTag: String,
)

private val PRIMARY_PHONE_DESTINATIONS =
  listOf(
    NavDestination(
      route = ROUTE_VIEWER_3D,
      labelRes = R.string.nav_viewer_3d,
      icon = Icons.Filled.ViewInAr,
      testTag = "nav_viewer_3d",
    ),
    NavDestination(
      route = ROUTE_SYNOPTIC_2D,
      labelRes = R.string.nav_synoptic_2d,
      icon = Icons.Filled.AccountTree,
      testTag = "nav_synoptic_2d",
    ),
    NavDestination(
      route = ROUTE_CATALOG_DTI,
      labelRes = R.string.nav_catalog_dti,
      icon = Icons.Filled.ListAlt,
      testTag = "nav_catalog_dti",
    ),
    NavDestination(
      route = ROUTE_ALARMS,
      labelRes = R.string.nav_alarms,
      icon = Icons.Filled.NotificationsActive,
      testTag = "nav_alarms",
    ),
    NavDestination(
      route = ROUTE_AI_ASSISTANT,
      labelRes = R.string.nav_ai_assistant,
      icon = Icons.Filled.AutoAwesome,
      testTag = "nav_ai_assistant",
    ),
  )

private val ALL_DESTINATIONS =
  listOf(
    NavDestination(ROUTE_VIEWER_3D, R.string.nav_viewer_3d, Icons.Filled.ViewInAr, "nav_viewer_3d"),
    NavDestination(ROUTE_SYNOPTIC_2D, R.string.nav_synoptic_2d, Icons.Filled.AccountTree, "nav_synoptic_2d"),
    NavDestination(ROUTE_CATALOG_DTI, R.string.nav_catalog_dti, Icons.Filled.ListAlt, "nav_catalog_dti"),
    NavDestination(ROUTE_ALARMS, R.string.nav_alarms, Icons.Filled.NotificationsActive, "nav_alarms"),
    NavDestination(ROUTE_TRENDS, R.string.nav_trends, Icons.Filled.ShowChart, "nav_trends"),
    NavDestination(ROUTE_AI_ASSISTANT, R.string.nav_ai_assistant, Icons.Filled.AutoAwesome, "nav_ai_assistant"),
    NavDestination(ROUTE_SECURITY, R.string.nav_security, Icons.Filled.Security, "nav_security"),
  )

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // Must run before setContent, ViewModels, or any Firebase call
    configureAppCheck(this, intent)

    enableEdgeToEdge()
    setContent {
      DtiTwinTheme {
        DtiTwinApp()
      }
    }
  }
}

@Composable
fun DtiTwinApp() {
  val plantViewModel: PlantTwinViewModel = viewModel()
  val aiViewModel: ProcessAiViewModel = viewModel()

  val plantState by plantViewModel.uiState.collectAsStateWithLifecycle()
  val aiState by aiViewModel.uiState.collectAsStateWithLifecycle()

  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: ROUTE_VIEWER_3D
  var pendingAiPrompt by rememberSaveable { mutableStateOf<String?>(null) }
  var pendingAlarmEqFilter by rememberSaveable { mutableStateOf<String?>(null) }
  var pendingTrendsTag by rememberSaveable { mutableStateOf<String?>(null) }

  fun navigateTo(route: String) {
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavRail = maxWidth >= 600.dp

    Scaffold(
      modifier = Modifier.fillMaxSize(),
      contentWindowInsets = WindowInsets.safeDrawing,
      bottomBar = {
        if (!useNavRail) {
          NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
            PRIMARY_PHONE_DESTINATIONS.forEach { dest ->
              val label = stringResource(dest.labelRes)
              NavigationBarItem(
                selected = currentRoute == dest.route,
                onClick = { navigateTo(dest.route) },
                icon = {
                  if (dest.route == ROUTE_ALARMS && plantState.activeUnackedCount > 0) {
                    BadgedBox(
                      badge = {
                        Badge { Text(plantState.activeUnackedCount.toString()) }
                      }
                    ) {
                      Icon(dest.icon, contentDescription = label)
                    }
                  } else {
                    Icon(dest.icon, contentDescription = label)
                  }
                },
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag(dest.testTag),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (useNavRail) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surface,
            modifier =
              Modifier.fillMaxHeight()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)),
          ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
              ALL_DESTINATIONS.forEach { dest ->
                val label = stringResource(dest.labelRes)
                NavigationRailItem(
                  selected = currentRoute == dest.route,
                  onClick = { navigateTo(dest.route) },
                  icon = {
                    if (dest.route == ROUTE_ALARMS && plantState.activeUnackedCount > 0) {
                      BadgedBox(
                        badge = {
                          Badge { Text(plantState.activeUnackedCount.toString()) }
                        }
                      ) {
                        Icon(dest.icon, contentDescription = label)
                      }
                    } else {
                      Icon(dest.icon, contentDescription = label)
                    }
                  },
                  label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  modifier = Modifier.testTag(dest.testTag),
                )
              }
            }
          }
        }

        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
          // Barra superior compacta en teléfono para Tendencias y Seguridad OT (siempre accesibles en 1 toque)
          if (!useNavRail) {
            Surface(color = MaterialTheme.colorScheme.surface) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "DTI Twin 3D · ${plantState.currentUnit.code}",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = ProcessCyan,
                  maxLines = 1,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  FilterChip(
                    selected = currentRoute == ROUTE_TRENDS,
                    onClick = { navigateTo(ROUTE_TRENDS) },
                    leadingIcon = { Icon(Icons.Filled.ShowChart, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text(stringResource(R.string.nav_trends), style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("nav_trends"),
                  )
                  FilterChip(
                    selected = currentRoute == ROUTE_SECURITY,
                    onClick = { navigateTo(ROUTE_SECURITY) },
                    leadingIcon = { Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text(stringResource(R.string.nav_security), style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("nav_security"),
                  )
                }
              }
            }
          }

          if (currentRoute != ROUTE_ALARMS) {
            AlarmSummaryBanner(
              currentUnit = plantState.currentUnit,
              alarmEvents = plantState.alarmEvents,
              onOpenAlarms = { navigateTo(ROUTE_ALARMS) },
            )
          }

          NavHost(
            navController = navController,
            startDestination = ROUTE_VIEWER_3D,
            modifier = Modifier.weight(1f).fillMaxWidth(),
          ) {
            composable(ROUTE_VIEWER_3D) {
              Viewer3DScreen(
                uiState = plantState,
                viewModel = plantViewModel,
                onAskGeminiAboutEquipment = {
                  val eq = plantState.selectedEquipment
                  pendingAiPrompt =
                    if (eq != null) {
                      "Analiza el equipo ${eq.tagDti} (lámina ${eq.lamina}), su función de proceso, instrumentos actuales y posibles modos de falla o enclavamientos asociados."
                    } else {
                      "Resume la arquitectura de proceso de la unidad ${plantState.currentUnit.code}."
                    }
                  navigateTo(ROUTE_AI_ASSISTANT)
                },
                onOpenAlarmsForEquipment = { eqTag ->
                  pendingAlarmEqFilter = eqTag
                  navigateTo(ROUTE_ALARMS)
                },
                onOpenTrends = { tag ->
                  pendingTrendsTag = tag
                  navigateTo(ROUTE_TRENDS)
                },
              )
            }

            composable(ROUTE_SYNOPTIC_2D) {
              Synoptic2DScreen(
                uiState = plantState,
                viewModel = plantViewModel,
                onOpenIn3D = { tagDti ->
                  plantViewModel.selectEquipmentByTag(tagDti, focusCamera = true)
                  navigateTo(ROUTE_VIEWER_3D)
                },
                onAskGemini = { tagDti ->
                  plantViewModel.selectEquipmentByTag(tagDti, focusCamera = false)
                  pendingAiPrompt =
                    "Analiza el equipo $tagDti de ${plantState.currentUnit.code}: parámetros DTI, lazos de control y seguridad."
                  navigateTo(ROUTE_AI_ASSISTANT)
                },
              )
            }

            composable(ROUTE_CATALOG_DTI) {
              DtiCatalogScreen(
                uiState = plantState,
                viewModel = plantViewModel,
                onOpenIn3D = { tagDti ->
                  plantViewModel.selectEquipmentByTag(tagDti, focusCamera = true)
                  navigateTo(ROUTE_VIEWER_3D)
                },
                onAskGemini = { tagDti ->
                  plantViewModel.selectEquipmentByTag(tagDti, focusCamera = false)
                  pendingAiPrompt =
                    "Analiza en detalle el equipo $tagDti de ${plantState.currentUnit.code}: parámetros DTI, lazos de control y seguridad."
                  navigateTo(ROUTE_AI_ASSISTANT)
                },
                onOpenTrends = { tag ->
                  pendingTrendsTag = tag
                  navigateTo(ROUTE_TRENDS)
                },
                onOpenAlarmsForEquipment = { eqTag ->
                  pendingAlarmEqFilter = eqTag
                  navigateTo(ROUTE_ALARMS)
                },
              )
            }

            composable(ROUTE_ALARMS) {
              AlarmsScreen(
                uiState = plantState,
                viewModel = plantViewModel,
                initialEquipmentFilter = pendingAlarmEqFilter,
                onConsumeEquipmentFilter = { pendingAlarmEqFilter = null },
                onOpenIn3D = { tagDti ->
                  plantViewModel.selectEquipmentByTag(tagDti, focusCamera = true)
                  navigateTo(ROUTE_VIEWER_3D)
                },
              )
            }

            composable(ROUTE_TRENDS) {
              TrendsScreen(
                uiState = plantState,
                viewModel = plantViewModel,
                initialTag = pendingTrendsTag,
                onConsumeInitialTag = { pendingTrendsTag = null },
                onOpenSecurity = { navigateTo(ROUTE_SECURITY) },
              )
            }

            composable(ROUTE_AI_ASSISTANT) {
              AiAssistantScreen(
                plantState = plantState,
                plantViewModel = plantViewModel,
                aiState = aiState,
                aiViewModel = aiViewModel,
                pendingPrompt = pendingAiPrompt,
                onConsumePendingPrompt = { pendingAiPrompt = null },
              )
            }

            composable(ROUTE_SECURITY) {
              SecurityAboutScreen(
                uiState = plantState,
                viewModel = plantViewModel,
              )
            }
          }
        }
      }
    }
  }
}
