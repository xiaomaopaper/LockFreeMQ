package io.github.lockfreemq.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lockfreemq.core.ModuleConfig
import io.github.lockfreemq.core.SystemProbeResult
import io.github.lockfreemq.core.XposedRuntimeState
import io.github.lockfreemq.ui.components.ColorOSCard
import io.github.lockfreemq.ui.components.ColorOSDivider
import io.github.lockfreemq.ui.components.ColorOSSectionHeader
import io.github.lockfreemq.ui.components.ColorOSSettingSwitchRow
import io.github.lockfreemq.ui.theme.ColorOSTheme

@Composable
fun DashboardScreen(
    config: ModuleConfig,
    probe: SystemProbeResult,
    xposedState: XposedRuntimeState,
    isRemoteSynced: Boolean,
    onUpdateConfig: (ModuleConfig) -> Unit,
    contentPadding: PaddingValues,
) {
    val palette = ColorOSTheme.palette
    val isActive = xposedState.isActive
    val hookMode = xposedState.activeModeLabel

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 96.dp,
        ),
    ) {
        // ColorOS 17 Large Title Header
        item {
            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                Text(
                    text = "无锁队列",
                    color = palette.textPrimary,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "ColorOS 17 · 全局 DeliQueue 无锁调度引擎",
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Hero Status Card (ColorOS 17 Fluid Aquamorphic Gradient)
        item {
            val heroBrush = if (isActive) {
                Brush.linearGradient(
                    colors = listOf(Color(0xFF0066FF), Color(0xFF1F9BFF))
                )
            } else {
                Brush.linearGradient(
                    colors = listOf(Color(0xFF3E4554), Color(0xFF566075))
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(heroBrush)
                    .padding(20.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = if (isActive) "模块已激活" else "等待 LSPosed 激活",
                                    color = Color.White,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (isActive) hookMode else "请在 LSPosed 中启用本模块并勾选作用域",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Telemetry Pills inside Hero Card
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HeroPill(
                            label = "队列实现",
                            value = probe.currentImplName,
                            modifier = Modifier.weight(1f),
                        )
                        HeroPill(
                            label = "系统版本",
                            value = "API ${probe.sdkInt} · ${probe.colorOsVersion}",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Core Engine Switches
        item {
            ColorOSSectionHeader("核心调度策略")
            ColorOSCard {
                ColorOSSettingSwitchRow(
                    icon = Icons.Rounded.PowerSettingsNew,
                    iconTint = palette.primary,
                    iconBackground = palette.primarySoft,
                    title = "全局无锁 MessageQueue",
                    subtitle = "开启后对所有非排除应用强制注入无锁消息队列策略",
                    checked = config.globalEnabled,
                    onCheckedChange = { onUpdateConfig(config.copy(globalEnabled = it)) },
                )
                ColorOSDivider()
                ColorOSSettingSwitchRow(
                    icon = Icons.Rounded.Bolt,
                    iconTint = palette.success,
                    iconBackground = palette.successSoft,
                    title = "强制开启原生 DeliQueue",
                    subtitle = "拦截 computeUseDeliQueue 与 setUseDeliQueue，突破 targetSdk 37 限制",
                    checked = config.forceDeliQueue,
                    enabled = config.globalEnabled,
                    onCheckedChange = { onUpdateConfig(config.copy(forceDeliQueue = it)) },
                )
                ColorOSDivider()
                ColorOSSettingSwitchRow(
                    icon = Icons.Rounded.Flag,
                    iconTint = Color(0xFF7C3AED),
                    iconBackground = Color(0x1A7C3AED),
                    title = "劫持 AOSP Feature Flags",
                    subtitle = "强制 Flags.useConcurrentMessageQueueInApps() 返回 true",
                    checked = config.hookFeatureFlags,
                    enabled = config.globalEnabled,
                    onCheckedChange = { onUpdateConfig(config.copy(hookFeatureFlags = it)) },
                )
                ColorOSDivider()
                ColorOSSettingSwitchRow(
                    icon = Icons.Rounded.Speed,
                    iconTint = palette.warning,
                    iconBackground = palette.warningSoft,
                    title = "零超时 Epoll 跳过优化",
                    subtitle = "启用 nativeSetSkipEpollWaitForZeroTimeout 降低零延迟唤醒开销",
                    checked = config.skipZeroTimeoutEpoll,
                    enabled = config.globalEnabled,
                    onCheckedChange = { onUpdateConfig(config.copy(skipZeroTimeoutEpoll = it)) },
                )
            }
        }

        // Compatibility & Debug Section
        item {
            ColorOSSectionHeader("兼容与调试")
            ColorOSCard {
                ColorOSSettingSwitchRow(
                    icon = Icons.Rounded.Layers,
                    iconTint = Color(0xFF0EA5E9),
                    iconBackground = Color(0x1A0EA5E9),
                    title = "不支持时自动降级优化",
                    subtitle = "在非 Android 17 / 无 DeliQueue 的 ROM 上自动切换轻量降级 Hook",
                    checked = config.fallbackOptimization,
                    enabled = config.globalEnabled,
                    onCheckedChange = { onUpdateConfig(config.copy(fallbackOptimization = it)) },
                )
                ColorOSDivider()
                ColorOSSettingSwitchRow(
                    icon = Icons.Rounded.BugReport,
                    iconTint = palette.textSecondary,
                    iconBackground = palette.secondarySurface,
                    title = "输出 LSPosed 调试日志",
                    subtitle = "记录每个进程注入后的 MessageQueue.getImplName() 与 Hook 状态",
                    checked = config.debugLog,
                    onCheckedChange = { onUpdateConfig(config.copy(debugLog = it)) },
                )
            }
        }

        // Config sync hint card
        item {
            Spacer(modifier = Modifier.height(14.dp))
            ColorOSCard {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = if (isRemoteSynced) palette.success else palette.warning,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = if (isRemoteSynced) {
                            "已通过 LSPosed API 102 RemotePreferences 实时同步配置；只需勾选「系统框架 (android)」即可全机生效。"
                        } else {
                            "当前处于非激活预览模式，请在 LSPosed 中启用本模块并勾选「系统框架」后重启生效。"
                        },
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 11.sp,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
