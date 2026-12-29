package io.github.lockfreemq

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import io.github.lockfreemq.core.DeliQueueProbe
import io.github.lockfreemq.core.PrefsManager
import io.github.lockfreemq.ui.components.ColorOSLiquidGlassDock
import io.github.lockfreemq.ui.components.NavTabItem
import io.github.lockfreemq.ui.screens.DashboardScreen
import io.github.lockfreemq.ui.screens.DiagnosticsScreen
import io.github.lockfreemq.ui.screens.ScopeScreen
import io.github.lockfreemq.ui.theme.ColorOSTheme
import io.github.lockfreemq.ui.theme.LockFreeMQTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefsManager = PrefsManager(this)
        val probeResult = DeliQueueProbe.probe()

        setContent {
            LockFreeMQTheme {
                LockFreeMQApp(
                    prefsManager = prefsManager,
                    probeResult = probeResult,
                )
            }
        }
    }
}

@Composable
private fun LockFreeMQApp(
    prefsManager: PrefsManager,
    probeResult: io.github.lockfreemq.core.SystemProbeResult,
) {
    var config by remember { mutableStateOf(prefsManager.loadConfig()) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val backdropLayer = rememberGraphicsLayer()

    val tabs = remember {
        listOf(
            NavTabItem("概览", Icons.Rounded.Dashboard),
            NavTabItem("排除", Icons.Rounded.Apps),
            NavTabItem("诊断", Icons.Rounded.MonitorHeart),
        )
    }

    val updateConfig: (io.github.lockfreemq.core.ModuleConfig) -> Unit = { newConfig ->
        config = newConfig
        prefsManager.saveConfig(newConfig)
    }

    Scaffold(
        containerColor = ColorOSTheme.palette.background,
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            // 将主页面内容录制到硬件 GraphicsLayer，供悬浮液态玻璃底栏实时采样、模糊与折射
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        backdropLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(backdropLayer)
                    }
            ) {
                when (selectedTab) {
                    0 -> DashboardScreen(
                        config = config,
                        probe = probeResult,
                        isWorldReadablePrefs = prefsManager.isWorldReadable,
                        onUpdateConfig = updateConfig,
                        contentPadding = innerPadding,
                    )

                    1 -> ScopeScreen(
                        config = config,
                        onUpdateConfig = updateConfig,
                        contentPadding = innerPadding,
                    )

                    2 -> DiagnosticsScreen(
                        probe = probeResult,
                        contentPadding = innerPadding,
                    )
                }
            }

            ColorOSLiquidGlassDock(
                tabs = tabs,
                selectedIndex = selectedTab,
                backdropLayer = backdropLayer,
                onSelect = { selectedTab = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            )
        }
    }
}
