package io.github.lockfreemq

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.LruCache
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import io.github.lockfreemq.core.DeliQueueProbe
import io.github.lockfreemq.core.ModuleConfig
import io.github.lockfreemq.core.PrefsManager
import io.github.lockfreemq.core.SystemProbeResult
import io.github.lockfreemq.core.XposedRuntimeState
import io.github.lockfreemq.ui.components.ColorOSLiquidGlassDock
import io.github.lockfreemq.ui.components.NavTabItem
import io.github.lockfreemq.ui.screens.DashboardScreen
import io.github.lockfreemq.ui.screens.DiagnosticsScreen
import io.github.lockfreemq.ui.screens.InstalledAppItem
import io.github.lockfreemq.ui.screens.ScopeScreen
import io.github.lockfreemq.ui.theme.ColorOSTheme
import io.github.lockfreemq.ui.theme.LockFreeMQTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private lateinit var prefsManager: PrefsManager
    private var xposedState by mutableStateOf(XposedRuntimeState())
    private var configState by mutableStateOf(ModuleConfig())
    private var remoteSynced by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        prefsManager = PrefsManager(this)
        configState = prefsManager.loadConfig()
        val probeResult = DeliQueueProbe.probe()

        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(service: XposedService) {
                runOnUiThread {
                    prefsManager.attachService(service)
                    remoteSynced = prefsManager.isRemoteSynced
                    configState = prefsManager.loadConfig()
                    xposedState = XposedRuntimeState(
                        isActive = true,
                        frameworkName = service.frameworkName,
                        frameworkVersion = service.frameworkVersion,
                        apiVersion = service.apiVersion,
                        scope = runCatching { service.scope }.getOrDefault(emptyList()),
                    )
                }
            }

            override fun onServiceDied(service: XposedService) {
                runOnUiThread {
                    prefsManager.attachService(null)
                    remoteSynced = false
                    xposedState = XposedRuntimeState(isActive = false)
                }
            }
        })

        setContent {
            LockFreeMQTheme {
                LockFreeMQApp(
                    config = configState,
                    probeResult = probeResult,
                    xposedState = xposedState,
                    isRemoteSynced = remoteSynced,
                    onUpdateConfig = { newConfig ->
                        configState = newConfig
                        prefsManager.saveConfig(newConfig)
                    },
                )
            }
        }
    }
}

@Composable
private fun LockFreeMQApp(
    config: ModuleConfig,
    probeResult: SystemProbeResult,
    xposedState: XposedRuntimeState,
    isRemoteSynced: Boolean,
    onUpdateConfig: (ModuleConfig) -> Unit,
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val backdropLayer = rememberGraphicsLayer()

    // 预加载并缓存应用列表与图标，切换「排除」页时 0 延迟不掉帧
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var appsLoading by remember { mutableStateOf(true) }
    val iconCache = remember { LruCache<String, ImageBitmap>(120) }

    LaunchedEffect(Unit) {
        installedApps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .map { info ->
                    InstalledAppItem(
                        label = pm.getApplicationLabel(info).toString(),
                        packageName = info.packageName,
                        targetSdk = info.targetSdkVersion,
                        isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    )
                }
                .sortedWith(compareBy<InstalledAppItem> { it.isSystem }.thenBy { it.label.lowercase() })
        }
        appsLoading = false
    }

    val tabs = remember {
        listOf(
            NavTabItem("概览", Icons.Rounded.Dashboard),
            NavTabItem("排除", Icons.Rounded.Apps),
            NavTabItem("诊断", Icons.Rounded.MonitorHeart),
        )
    }

    Scaffold(
        containerColor = ColorOSTheme.palette.background,
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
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
                        xposedState = xposedState,
                        isRemoteSynced = isRemoteSynced,
                        onUpdateConfig = onUpdateConfig,
                        contentPadding = innerPadding,
                    )

                    1 -> ScopeScreen(
                        config = config,
                        apps = installedApps,
                        loading = appsLoading,
                        iconCache = iconCache,
                        onUpdateConfig = onUpdateConfig,
                        contentPadding = innerPadding,
                    )

                    2 -> DiagnosticsScreen(
                        probe = probeResult,
                        xposedState = xposedState,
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
