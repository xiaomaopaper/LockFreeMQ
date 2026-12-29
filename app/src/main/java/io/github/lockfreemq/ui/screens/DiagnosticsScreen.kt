package io.github.lockfreemq.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lockfreemq.core.BenchmarkResult
import io.github.lockfreemq.core.DeliQueueProbe
import io.github.lockfreemq.core.SystemProbeResult
import io.github.lockfreemq.core.XposedRuntimeState
import io.github.lockfreemq.ui.components.ColorOSCard
import io.github.lockfreemq.ui.components.ColorOSDivider
import io.github.lockfreemq.ui.components.ColorOSKeyValueRow
import io.github.lockfreemq.ui.components.ColorOSSectionHeader
import io.github.lockfreemq.ui.theme.ColorOSTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    probe: SystemProbeResult,
    xposedState: XposedRuntimeState,
    contentPadding: PaddingValues,
) {
    val palette = ColorOSTheme.palette
    val scope = rememberCoroutineScope()
    var benchmarkRunning by remember { mutableStateOf(false) }
    var benchmarkResult by remember { mutableStateOf<BenchmarkResult?>(null) }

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
        item {
            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) {
                Text(
                    text = "底层诊断",
                    color = palette.textPrimary,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "实时反射探测 framework.jar 与多线程消息队列压测",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                )
            }
        }

        // Benchmark Card
        item {
            ColorOSSectionHeader("多线程并发压测")
            ColorOSCard {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "4 生产者线程 × 10,000 消息并发入队测试",
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "验证当前进程 MessageQueue 在高锁竞争场景下的吞吐量与平均入队耗时",
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (benchmarkRunning) palette.secondarySurface else palette.primary)
                            .clickable(enabled = !benchmarkRunning) {
                                benchmarkRunning = true
                                scope.launch {
                                    val res = withContext(Dispatchers.Default) {
                                        DeliQueueProbe.runBenchmark(4, 10_000)
                                    }
                                    benchmarkResult = res
                                    benchmarkRunning = false
                                }
                            }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (benchmarkRunning) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = palette.primary,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "正在压测 40,000 条消息...",
                                    color = palette.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "开始实时压测",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    benchmarkResult?.let { res ->
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MetricTile(
                                title = "吞吐量",
                                value = String.format(Locale.US, "%,d/s", res.throughputMsgPerSec),
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                title = "平均入队",
                                value = String.format(Locale.US, "%.2f μs", res.avgEnqueueLatencyUs),
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                title = "总耗时",
                                value = String.format(Locale.US, "%.1f ms", res.totalDurationMs),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // Framework Reflection Probe Card
        item {
            ColorOSSectionHeader("MessageQueue 反射探测")
            ColorOSCard {
                ColorOSKeyValueRow(
                    label = "MessageQueue.getImplName()",
                    value = probe.currentImplName,
                    valueColor = if (probe.currentImplName.contains("Deli", ignoreCase = true)) {
                        palette.success
                    } else {
                        palette.warning
                    },
                )
                ColorOSDivider(insetStart = false)
                ColorOSKeyValueRow(
                    label = "原生 DeliQueue 支持",
                    value = if (probe.supportsNativeDeliQueue) "已检测到" else "未检测到（将降级）",
                    valueColor = if (probe.supportsNativeDeliQueue) palette.success else palette.warning,
                )
                ColorOSDivider(insetStart = false)
                ColorOSKeyValueRow(
                    label = "sUseDeliQueue",
                    value = probe.sUseDeliQueue?.toString() ?: "N/A",
                    valueColor = if (probe.sUseDeliQueue == true) palette.success else palette.textSecondary,
                )
                ColorOSDivider(insetStart = false)
                ColorOSKeyValueRow(
                    label = "sUseDeliQueueInitialized",
                    value = probe.sUseDeliQueueInitialized?.toString() ?: "N/A",
                )
                ColorOSDivider(insetStart = false)
                ColorOSKeyValueRow(
                    label = "USE_NEW_MESSAGEQUEUE (ChangeId)",
                    value = probe.useNewMessageQueueChangeId?.toString() ?: "N/A",
                )
                ColorOSDivider(insetStart = false)
                ColorOSKeyValueRow(
                    label = "无锁栈字段 (mStack)",
                    value = if (probe.hasMessageStackField) "存在" else "不存在",
                )
                ColorOSDivider(insetStart = false)
                ColorOSKeyValueRow(
                    label = "ColorOS 扩展 (MessageQueueExtImpl)",
                    value = if (probe.hasOplusExt) "已适配" else "非 Oplus ROM",
                )
                ColorOSDivider(insetStart = false)
                ColorOSKeyValueRow(
                    label = "零超时 Epoll 跳过接口",
                    value = if (probe.hasSkipEpollZeroTimeout) "支持" else "不支持",
                )
                ColorOSDivider(insetStart = false)
                ColorOSKeyValueRow(
                    label = "系统版本",
                    value = "Android ${probe.androidRelease} (API ${probe.sdkInt}) · ${probe.colorOsVersion}",
                )
            }
        }

        // Active Hook Targets Card
        item {
            ColorOSSectionHeader("LSPosed 服务与作用域 (API 102)")
            ColorOSCard {
                Text(
                    text = xposedState.scopeSummary,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(18.dp),
                )
            }
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val palette = ColorOSTheme.palette
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.secondarySurface)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            color = palette.textSecondary,
            fontSize = 11.sp,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            color = palette.primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
