package io.github.lockfreemq.hook

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.os.MessageQueue
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import io.github.lockfreemq.core.DeliQueueProbe

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
class MainHook : XposedModule() {

    companion object {
        private const val TAG = "LockFreeMQ"

        @Volatile
        private var currentProcessPackage: String? = null

        private fun resolveCurrentPackage(): String? {
            currentProcessPackage?.let { return it }
            return runCatching {
                val at = Class.forName("android.app.ActivityThread")
                at.getDeclaredMethod("currentPackageName").invoke(null) as? String
            }.getOrNull()
        }
    }

    private val config: HookConfig by lazy { HookConfig(this) }

    private fun shouldForceForCurrentProcess(): Boolean {
        return config.isPackageEnabled(resolveCurrentPackage())
    }

    private fun logD(msg: String) {
        if (config.debugLog) {
            log(Log.INFO, TAG, msg)
        }
    }

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        val hasDeliQueue = DeliQueueProbe.hasNativeDeliQueueSupport()
        if (hasDeliQueue) {
            installNativeDeliQueueHooks()
        } else if (config.fallbackOptimization) {
            FallbackMessageQueueHook.install(this, config)
        }
        logD("onModuleLoaded | process=${param.processName} | systemServer=${param.isSystemServer} | nativeDeliQueue=$hasDeliQueue")
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        installSystemServerCompatHooks(param.classLoader)
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        if (!param.isFirstPackage) return
        currentProcessPackage = param.packageName

        if (config.forceDeliQueue && config.isPackageEnabled(param.packageName)) {
            runCatching {
                val mqClass = MessageQueue::class.java
                val initField = mqClass.getDeclaredField("sUseDeliQueueInitialized").apply { isAccessible = true }
                val useField = mqClass.getDeclaredField("sUseDeliQueue").apply { isAccessible = true }
                if (!initField.getBoolean(null)) {
                    useField.setBoolean(null, true)
                    logD("Early-set sUseDeliQueue=true in onPackageReady(${param.packageName})")
                }
                logD("Ready ${param.packageName} | impl=${DeliQueueProbe.queryImplName()} | sUseDeliQueue=${useField.getBoolean(null)}")
            }
        }
    }

    private fun installNativeDeliQueueHooks() {
        val mqClass = MessageQueue::class.java

        // 1. MessageQueue.computeUseDeliQueue(boolean) -> true
        runCatching {
            val method = mqClass.getDeclaredMethod("computeUseDeliQueue", Boolean::class.javaPrimitiveType)
            hook(method).intercept { chain ->
                if (config.forceDeliQueue && shouldForceForCurrentProcess()) {
                    logD("computeUseDeliQueue forced -> true (pkg=${resolveCurrentPackage()})")
                    return@intercept true
                }
                chain.proceed()
            }
        }.onFailure {
            log(Log.WARN, TAG, "Failed to hook computeUseDeliQueue: ${it.message}")
        }

        // 2. MessageQueue.setUseDeliQueue(boolean) -> force args[0] = true
        runCatching {
            val method = mqClass.getDeclaredMethod("setUseDeliQueue", Boolean::class.javaPrimitiveType)
            hook(method).intercept { chain ->
                if (config.forceDeliQueue && shouldForceForCurrentProcess()) {
                    val original = chain.getArg(0) as? Boolean ?: false
                    if (!original) {
                        logD("setUseDeliQueue(false -> true) for pkg=${resolveCurrentPackage()}")
                        return@intercept chain.proceed(arrayOf(true))
                    }
                }
                chain.proceed()
            }
        }.onFailure {
            log(Log.WARN, TAG, "Failed to hook setUseDeliQueue: ${it.message}")
        }

        // 3. AOSP FeatureFlag: Flags.useConcurrentMessageQueueInApps() -> true
        runCatching {
            val flagsClass = Class.forName(
                "com.android.internal.hidden_from_bootclasspath.android.os.Flags"
            )
            val method = flagsClass.getDeclaredMethod("useConcurrentMessageQueueInApps")
            hook(method).intercept { chain ->
                if (config.hookFeatureFlags && shouldForceForCurrentProcess()) {
                    return@intercept true
                }
                chain.proceed()
            }
        }.onFailure {
            logD("Flags.useConcurrentMessageQueueInApps not hooked: ${it.message}")
        }

        // 4. MessageQueue.<init>(boolean) -> enable skipZeroTimeoutEpoll
        runCatching {
            val skipMethod = mqClass.getDeclaredMethod(
                "setSkipEpollWaitForZeroTimeout",
                Long::class.javaPrimitiveType
            ).apply { isAccessible = true }
            val mPtrField = mqClass.getDeclaredField("mPtr").apply { isAccessible = true }
            val ctor = mqClass.getDeclaredConstructor(Boolean::class.javaPrimitiveType)

            hook(ctor).intercept { chain ->
                val result = chain.proceed()
                if (config.skipZeroTimeoutEpoll && shouldForceForCurrentProcess()) {
                    runCatching {
                        val mPtr = mPtrField.getLong(chain.thisObject)
                        if (mPtr != 0L) {
                            skipMethod.invoke(null, mPtr)
                        }
                    }
                }
                result
            }
        }.onFailure {
            logD("setSkipEpollWaitForZeroTimeout not hooked: ${it.message}")
        }
    }

    private fun installSystemServerCompatHooks(classLoader: ClassLoader) {
        val changeId = runCatching {
            MessageQueue::class.java.getDeclaredField("USE_NEW_MESSAGEQUEUE")
                .apply { isAccessible = true }
                .getLong(null)
        }.getOrNull() ?: return

        val interceptor = XposedInterface.Hooker { chain ->
            val requestedId = chain.getArg(0) as? Long ?: return@Hooker chain.proceed()
            if (requestedId != changeId) return@Hooker chain.proceed()

            if (!config.globalEnabled || !config.forceDeliQueue) {
                return@Hooker chain.proceed()
            }
            val appInfo = chain.getArg(1) as? ApplicationInfo
            val pkg = appInfo?.packageName
            val enabled = config.isPackageEnabled(pkg)
            logD("SystemServer Compat USE_NEW_MESSAGEQUEUE -> $enabled for pkg=$pkg")
            enabled
        }

        runCatching {
            val compatConfigClass = classLoader.loadClass("com.android.server.compat.CompatConfig")
            val method = compatConfigClass.getDeclaredMethod(
                "isChangeEnabled",
                Long::class.javaPrimitiveType,
                ApplicationInfo::class.java
            )
            hook(method).intercept(interceptor)
            log(Log.INFO, TAG, "Hooked CompatConfig.isChangeEnabled in system_server (changeId=$changeId)")
        }.onFailure {
            log(Log.WARN, TAG, "Failed to hook CompatConfig: ${it.message}")
        }

        runCatching {
            val platformCompatClass = classLoader.loadClass("com.android.server.compat.PlatformCompat")
            val method = platformCompatClass.getDeclaredMethod(
                "isChangeEnabled",
                Long::class.javaPrimitiveType,
                ApplicationInfo::class.java
            )
            hook(method).intercept(interceptor)
        }.onFailure {
            logD("PlatformCompat.isChangeEnabled hook skipped: ${it.message}")
        }
    }
}
