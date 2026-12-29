package io.github.lockfreemq.core

/**
 * Self-hooked by MainHook when the module is active in LSPosed.
 * Keep this class un-obfuscated in proguard-rules.pro.
 */
object ModuleStatus {
    fun isModuleActive(): Boolean = false

    fun getActiveHookMode(): String = "未激活"

    fun getHookedTargetsSummary(): String = "等待 LSPosed 加载"
}
