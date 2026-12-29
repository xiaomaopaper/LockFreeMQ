package io.github.lockfreemq.hook

import de.robv.android.xposed.XSharedPreferences
import io.github.lockfreemq.BuildConfig
import io.github.lockfreemq.core.PrefsKeys

object HookConfig {
    private val prefs: XSharedPreferences by lazy {
        XSharedPreferences(BuildConfig.APPLICATION_ID, PrefsKeys.PREFS_NAME).apply {
            makeWorldReadable()
        }
    }

    fun reload() {
        runCatching { prefs.reload() }
    }

    val globalEnabled: Boolean
        get() = prefs.getBoolean(PrefsKeys.GLOBAL_ENABLED, true)

    val forceDeliQueue: Boolean
        get() = prefs.getBoolean(PrefsKeys.FORCE_DELI_QUEUE, true)

    val hookFeatureFlags: Boolean
        get() = prefs.getBoolean(PrefsKeys.HOOK_FEATURE_FLAGS, true)

    val skipZeroTimeoutEpoll: Boolean
        get() = prefs.getBoolean(PrefsKeys.SKIP_ZERO_TIMEOUT_EPOLL, true)

    val fallbackOptimization: Boolean
        get() = prefs.getBoolean(PrefsKeys.FALLBACK_OPTIMIZATION, true)

    val debugLog: Boolean
        get() = prefs.getBoolean(PrefsKeys.DEBUG_LOG, false)

    val excludedPackages: Set<String>
        get() = prefs.getStringSet(PrefsKeys.EXCLUDED_PACKAGES, emptySet()) ?: emptySet()

    fun isPackageEnabled(packageName: String?): Boolean {
        if (!globalEnabled) return false
        if (packageName.isNullOrBlank()) return true
        return packageName !in excludedPackages
    }
}
