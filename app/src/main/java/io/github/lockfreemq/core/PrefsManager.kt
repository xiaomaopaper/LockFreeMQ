package io.github.lockfreemq.core

import android.content.Context
import android.content.SharedPreferences
import io.github.libxposed.service.XposedService

object PrefsKeys {
    const val PREFS_NAME = "lockfreemq_prefs"
    const val GLOBAL_ENABLED = "global_enabled"
    const val FORCE_DELI_QUEUE = "force_deli_queue"
    const val HOOK_FEATURE_FLAGS = "hook_feature_flags"
    const val SKIP_ZERO_TIMEOUT_EPOLL = "skip_zero_timeout_epoll"
    const val FALLBACK_OPTIMIZATION = "fallback_optimization"
    const val DEBUG_LOG = "debug_log"
    const val EXCLUDED_PACKAGES = "excluded_packages"
}

data class ModuleConfig(
    val globalEnabled: Boolean = true,
    val forceDeliQueue: Boolean = true,
    val hookFeatureFlags: Boolean = true,
    val skipZeroTimeoutEpoll: Boolean = true,
    val fallbackOptimization: Boolean = true,
    val debugLog: Boolean = false,
    val excludedPackages: Set<String> = emptySet(),
)

class PrefsManager(context: Context) {

    private val localPrefs: SharedPreferences =
        context.getSharedPreferences(PrefsKeys.PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var remotePrefs: SharedPreferences? = null

    val isRemoteSynced: Boolean
        get() = remotePrefs != null

    fun attachService(service: XposedService?) {
        val remote = runCatching { service?.getRemotePreferences(PrefsKeys.PREFS_NAME) }.getOrNull()
        remotePrefs = remote
        if (remote != null && remote.all.isEmpty() && localPrefs.all.isNotEmpty()) {
            // Migrate any previously saved local settings into LSPosed remote prefs
            writeToPrefs(remote, readFromPrefs(localPrefs))
        }
    }

    fun loadConfig(): ModuleConfig {
        val activePrefs = remotePrefs ?: localPrefs
        return readFromPrefs(activePrefs)
    }

    fun saveConfig(config: ModuleConfig) {
        writeToPrefs(localPrefs, config)
        remotePrefs?.let { writeToPrefs(it, config) }
    }

    private fun readFromPrefs(prefs: SharedPreferences): ModuleConfig {
        return ModuleConfig(
            globalEnabled = prefs.getBoolean(PrefsKeys.GLOBAL_ENABLED, true),
            forceDeliQueue = prefs.getBoolean(PrefsKeys.FORCE_DELI_QUEUE, true),
            hookFeatureFlags = prefs.getBoolean(PrefsKeys.HOOK_FEATURE_FLAGS, true),
            skipZeroTimeoutEpoll = prefs.getBoolean(PrefsKeys.SKIP_ZERO_TIMEOUT_EPOLL, true),
            fallbackOptimization = prefs.getBoolean(PrefsKeys.FALLBACK_OPTIMIZATION, true),
            debugLog = prefs.getBoolean(PrefsKeys.DEBUG_LOG, false),
            excludedPackages = prefs.getStringSet(PrefsKeys.EXCLUDED_PACKAGES, emptySet())?.toSet() ?: emptySet(),
        )
    }

    private fun writeToPrefs(prefs: SharedPreferences, config: ModuleConfig) {
        prefs.edit()
            .putBoolean(PrefsKeys.GLOBAL_ENABLED, config.globalEnabled)
            .putBoolean(PrefsKeys.FORCE_DELI_QUEUE, config.forceDeliQueue)
            .putBoolean(PrefsKeys.HOOK_FEATURE_FLAGS, config.hookFeatureFlags)
            .putBoolean(PrefsKeys.SKIP_ZERO_TIMEOUT_EPOLL, config.skipZeroTimeoutEpoll)
            .putBoolean(PrefsKeys.FALLBACK_OPTIMIZATION, config.fallbackOptimization)
            .putBoolean(PrefsKeys.DEBUG_LOG, config.debugLog)
            .putStringSet(PrefsKeys.EXCLUDED_PACKAGES, config.excludedPackages)
            .apply()
    }
}
