package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.DtiCatalogScreen
import com.example.ui.screens.Viewer3DScreen
import com.example.ui.theme.DtiTwinTheme

const val ROUTE_VIEWER_3D = "viewer_3d"
const val ROUTE_CATALOG_DTI = "catalog_dti"
const val ROUTE_AI_ASSISTANT = "ai_assistant"

private data class NavDestination(
  val route: String,
  val labelRes: Int,
  val icon: ImageVector,
  val testTag: String,
)

private val DESTINATIONS =
  listOf(
    NavDestination(
      route = ROUTE_VIEWER_3D,
      labelRes = R.string.nav_viewer_3d,
      icon = Icons.Filled.ViewInAr,
      testTag = "nav_viewer_3d",
    ),
    NavDestination(
      route = ROUTE_CATALOG_DTI,
      labelRes = R.string.nav_catalog_dti,
      icon = Icons.Filled.ListAlt,
      testTag = "nav_catalog_dti",
    ),
    NavDestination(
      route = ROUTE_AI_ASSISTANT,
      labelRes = R.string.nav_ai_assistant,
      icon = Icons.Filled.AutoAwesome,
      testTag = "nav_ai_assistant",
    ),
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
            DESTINATIONS.forEach { dest ->
              val label = stringResource(dest.labelRes)
              NavigationBarItem(
                selected = currentRoute == dest.route,
                onClick = { navigateTo(dest.route) },
                icon = { Icon(dest.icon, contentDescription = label) },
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
            DESTINATIONS.forEach { dest ->
              val label = stringResource(dest.labelRes)
              NavigationRailItem(
                selected = currentRoute == dest.route,
                onClick = { navigateTo(dest.route) },
                icon = { Icon(dest.icon, contentDescription = label) },
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag(dest.testTag),
              )
            }
          }
        }

        NavHost(
          navController = navController,
          startDestination = ROUTE_VIEWER_3D,
          modifier = Modifier.weight(1f).fillMaxHeight(),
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
            )
          }

          composable(ROUTE_AI_ASSISTANT) {
            AiAssistantScreen(
              plantState = plantState,
              aiState = aiState,
              aiViewModel = aiViewModel,
              pendingPrompt = pendingAiPrompt,
              onConsumePendingPrompt = { pendingAiPrompt = null },
            )
          }
        }
      }
    }
  }
}
