package io.github.lockfreemq.hook

import android.content.SharedPreferences
import io.github.libxposed.api.XposedInterface
import io.github.lockfreemq.core.PrefsKeys

class HookConfig(private val xposed: XposedInterface) {

    private val prefs: SharedPreferences?
        get() = runCatching { xposed.getRemotePreferences(PrefsKeys.PREFS_NAME) }.getOrNull()

    val globalEnabled: Boolean
        get() = prefs?.getBoolean(PrefsKeys.GLOBAL_ENABLED, true) ?: true

    val forceDeliQueue: Boolean
        get() = prefs?.getBoolean(PrefsKeys.FORCE_DELI_QUEUE, true) ?: true

    val hookFeatureFlags: Boolean
        get() = prefs?.getBoolean(PrefsKeys.HOOK_FEATURE_FLAGS, true) ?: true

    val skipZeroTimeoutEpoll: Boolean
        get() = prefs?.getBoolean(PrefsKeys.SKIP_ZERO_TIMEOUT_EPOLL, true) ?: true

    val fallbackOptimization: Boolean
        get() = prefs?.getBoolean(PrefsKeys.FALLBACK_OPTIMIZATION, true) ?: true

    val debugLog: Boolean
        get() = prefs?.getBoolean(PrefsKeys.DEBUG_LOG, false) ?: false

    val excludedPackages: Set<String>
        get() = prefs?.getStringSet(PrefsKeys.EXCLUDED_PACKAGES, emptySet()) ?: emptySet()

    fun isPackageEnabled(packageName: String?): Boolean {
        if (!globalEnabled) return false
        if (packageName.isNullOrBlank()) return true
        return packageName !in excludedPackages
    }
}
