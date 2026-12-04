package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.audio.AudioSwapService
import com.example.data.ThemePreference
import com.example.ui.AudioStudioViewModel
import com.example.ui.screens.AudioTestScreen
import com.example.ui.screens.CodecLatencyScreen
import com.example.ui.screens.RoutingDashboardScreen
import com.example.ui.theme.FlipAudioTheme
import com.example.ui.theme.LocalStudioAudioColors
import kotlinx.coroutines.launch

const val ROUTE_ROUTING = "routing_dashboard"
const val ROUTE_CODEC = "codec_latency"
const val ROUTE_TEST = "audio_test"

private data class StudioNavDestination(
  val route: String,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

private val studioDestinations =
  listOf(
    StudioNavDestination(
      route = ROUTE_ROUTING,
      labelRes = R.string.nav_routing,
      selectedIcon = Icons.Filled.SwapHoriz,
      unselectedIcon = Icons.Outlined.SwapHoriz,
      testTag = "nav_routing",
    ),
    StudioNavDestination(
      route = ROUTE_CODEC,
      labelRes = R.string.nav_codec,
      selectedIcon = Icons.Filled.Speed,
      unselectedIcon = Icons.Outlined.Speed,
      testTag = "nav_codec",
    ),
    StudioNavDestination(
      route = ROUTE_TEST,
      labelRes = R.string.nav_test,
      selectedIcon = Icons.Filled.GraphicEq,
      unselectedIcon = Icons.Outlined.GraphicEq,
      testTag = "nav_test",
    ),
  )

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val viewModel: AudioStudioViewModel = viewModel()
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()

      val isDark =
        when (uiState.settings.themePreference) {
          ThemePreference.SYSTEM -> isSystemInDarkTheme()
          ThemePreference.LIGHT -> false
          ThemePreference.DARK -> true
        }

      FlipAudioTheme(darkTheme = isDark) {
        FlipAudioApp(viewModel = viewModel)
      }
    }
  }

  override fun onResume() {
    super.onResume()
    volumeControlStream = AudioManager.STREAM_MUSIC
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlipAudioApp(viewModel: AudioStudioViewModel) {
  val context = LocalContext.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_ROUTING
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val studioColors = LocalStudioAudioColors.current

  val mediaProjectionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
      val data = result.data
      if (result.resultCode == Activity.RESULT_OK && data != null) {
        AudioSwapService.startCapture(context, result.resultCode, data)
      } else {
        scope.launch {
          snackbarHostState.showSnackbar("Audio capture cancelled. Use Audio Test to verify headset L/R.")
        }
      }
    }

  val launchCaptureConsent = {
    val projectionManager =
      context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
  }

  val enginePermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
      val audioGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
          PackageManager.PERMISSION_GRANTED
      if (audioGranted) {
        launchCaptureConsent()
      } else {
        scope.launch {
          snackbarHostState.showSnackbar("Audio capture permission is required to intercept game audio.")
        }
      }
    }

  val bluetoothPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
      viewModel.refreshHardwareMonitor()
      if (!granted) {
        scope.launch {
          snackbarHostState.showSnackbar("Bluetooth permission denied. Showing basic audio device info.")
        }
      }
    }

  val onStartEngine: () -> Unit = {
    val missingPermissions = buildList {
      if (
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
          PackageManager.PERMISSION_GRANTED
      ) {
        add(Manifest.permission.RECORD_AUDIO)
      }
      if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
          ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
      ) {
        add(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
    if (missingPermissions.isNotEmpty()) {
      enginePermissionLauncher.launch(missingPermissions.toTypedArray())
    } else {
      launchCaptureConsent()
    }
  }

  val navigateToRoute: (String) -> Unit = { route ->
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavRail = maxWidth >= 600.dp

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      topBar = {
        CenterAlignedTopAppBar(
          title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.Headphones,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
              )
            }
          },
          actions = {
            Surface(
              shape = MaterialTheme.shapes.small,
              color =
                if (uiState.settings.isChannelSwapped)
                  MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh,
              modifier = Modifier.padding(end = 12.dp),
            ) {
              Text(
                text = if (uiState.settings.isChannelSwapped) "R ↔ L" else "L / R",
                style = MaterialTheme.typography.labelMedium,
                color =
                  if (uiState.settings.isChannelSwapped)
                    MaterialTheme.colorScheme.onPrimaryContainer
                  else studioColors.lowLatency,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          },
        )
      },
      bottomBar = {
        if (!useNavRail) {
          NavigationBar {
            studioDestinations.forEach { dest ->
              val selected = currentRoute == dest.route
              NavigationBarItem(
                selected = selected,
                onClick = { navigateToRoute(dest.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = stringResource(dest.labelRes),
                  )
                },
                label = { Text(stringResource(dest.labelRes)) },
                modifier = Modifier.testTag(dest.testTag),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (useNavRail) {
          NavigationRail {
            studioDestinations.forEach { dest ->
              val selected = currentRoute == dest.route
              NavigationRailItem(
                selected = selected,
                onClick = { navigateToRoute(dest.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = stringResource(dest.labelRes),
                  )
                },
                label = { Text(stringResource(dest.labelRes)) },
                modifier = Modifier.testTag(dest.testTag),
              )
            }
          }
        }

        NavHost(
          navController = navController,
          startDestination = ROUTE_ROUTING,
          modifier = Modifier.weight(1f),
        ) {
          composable(ROUTE_ROUTING) {
            RoutingDashboardScreen(
              state = uiState,
              onToggleSwap = viewModel::toggleChannelSwap,
              onStartEngine = onStartEngine,
              onStopEngine = viewModel::stopEngine,
              onNavigateToTest = { navigateToRoute(ROUTE_TEST) },
              onClearError = viewModel::clearError,
            )
          }

          composable(ROUTE_CODEC) {
            CodecLatencyScreen(
              state = uiState,
              onSelectLatencyTier = viewModel::selectLatencyTier,
              onToggleBypassSpatializer = viewModel::setBypassSpatializer,
              onToggleKeepBluetoothAwake = viewModel::setKeepBluetoothAwake,
              onSelectTheme = viewModel::setThemePreference,
              onRequestBluetoothPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                  bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                }
              },
              onRefreshHardware = viewModel::refreshHardwareMonitor,
            )
          }

          composable(ROUTE_TEST) {
            AudioTestScreen(
              state = uiState,
              onToggleSwap = viewModel::toggleChannelSwap,
              onPlayCue = viewModel::playTestCue,
              onStopCue = viewModel::stopTestCue,
            )
          }
        }
      }
    }
  }
}
