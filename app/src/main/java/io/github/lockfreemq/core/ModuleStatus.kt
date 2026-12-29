package io.github.lockfreemq.core

import androidx.compose.runtime.Immutable

@Immutable
data class XposedRuntimeState(
    val isActive: Boolean = false,
    val frameworkName: String = "未连接",
    val frameworkVersion: String = "",
    val apiVersion: Int = 0,
    val scope: List<String> = emptyList(),
) {
    val activeModeLabel: String
        get() = if (isActive) {
            "$frameworkName $frameworkVersion (API $apiVersion)"
        } else {
            "请在 LSPosed 中启用模块并勾选「系统框架」"
        }

    val scopeSummary: String
        get() = if (!isActive) {
            "等待 LSPosed 服务连接"
        } else if (scope.isEmpty()) {
            "已连接 LSPosed，但尚未勾选作用域（请勾选系统框架 android）"
        } else {
            "当前已激活作用域 (${scope.size})：\n" + scope.joinToString("\n")
        }
}
