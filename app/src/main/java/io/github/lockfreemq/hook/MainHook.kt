package io.github.lockfreemq.hook

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.os.MessageQueue
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import io.github.lockfreemq.BuildConfig
import io.github.lockfreemq.core.DeliQueueProbe
import io.github.lockfreemq.core.ModuleStatus

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
class MainHook : IXposedHookZygoteInit, IXposedHookLoadPackage {

    companion object {
        private const val TAG = "LockFreeMQ"

        @Volatile
        private var currentProcessPackage: String? = null

        @Volatile
        private var activeModeDescription: String = "未初始化"

        @Volatile
        private var hookedTargets: MutableList<String> = mutableListOf()

        private fun resolveCurrentPackage(): String? {
            currentProcessPackage?.let { return it }
            return runCatching {
                val at = Class.forName("android.app.ActivityThread")
                val m = at.getDeclaredMethod("currentPackageName")
                m.invoke(null) as? String
            }.getOrNull()
        }

        private fun shouldForceForCurrentProcess(): Boolean {
            val pkg = resolveCurrentPackage()
            return HookConfig.isPackageEnabled(pkg)
        }

        private fun logD(msg: String) {
            if (HookConfig.debugLog) {
                XposedBridge.log("$TAG: $msg")
            }
        }
    }

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam) {
        HookConfig.reload()
        val hasDeliQueue = DeliQueueProbe.hasNativeDeliQueueSupport()

        if (hasDeliQueue) {
            installNativeDeliQueueHooks()
            activeModeDescription = "DeliQueue (原生无锁)"
        } else if (HookConfig.fallbackOptimization) {
            FallbackMessageQueueHook.install()
            activeModeDescription = "Fallback (降级优化)"
            hookedTargets.add("MessageQueue.<init> (Fallback)")
        } else {
            activeModeDescription = "未检测到 DeliQueue"
        }

        logD("initZygote done | mode=$activeModeDescription | targets=$hookedTargets")
    }

    private fun installNativeDeliQueueHooks() {
        val mqClass = MessageQueue::class.java

        // 1. Hook MessageQueue.computeUseDeliQueue(boolean) -> always true when enabled
        runCatching {
            XposedHelpers.findAndHookMethod(
                mqClass,
                "computeUseDeliQueue",
                Boolean::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (HookConfig.forceDeliQueue && shouldForceForCurrentProcess()) {
                            param.result = true
                            logD("computeUseDeliQueue forced -> true (pkg=${resolveCurrentPackage()})")
                        }
                    }
                }
            )
            hookedTargets.add("MessageQueue.computeUseDeliQueue(boolean)")
        }.onFailure {
            XposedBridge.log("$TAG: failed to hook computeUseDeliQueue: ${it.message}")
        }

        // 2. Hook MessageQueue.setUseDeliQueue(boolean) -> override false to true before Looper init
        runCatching {
            XposedHelpers.findAndHookMethod(
                mqClass,
                "setUseDeliQueue",
                Boolean::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (HookConfig.forceDeliQueue && shouldForceForCurrentProcess()) {
                            val original = param.args[0] as? Boolean ?: false
                            if (!original) {
                                param.args[0] = true
                                logD("setUseDeliQueue(false -> true) for pkg=${resolveCurrentPackage()}")
                            }
                        }
                    }
                }
            )
            hookedTargets.add("MessageQueue.setUseDeliQueue(boolean)")
        }.onFailure {
            XposedBridge.log("$TAG: failed to hook setUseDeliQueue: ${it.message}")
        }

        // 3. Hook AOSP hidden FeatureFlag: Flags.useConcurrentMessageQueueInApps() -> true
        runCatching {
            val flagsClass = Class.forName(
                "com.android.internal.hidden_from_bootclasspath.android.os.Flags"
            )
            XposedHelpers.findAndHookMethod(
                flagsClass,
                "useConcurrentMessageQueueInApps",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (HookConfig.hookFeatureFlags && shouldForceForCurrentProcess()) {
                            param.result = true
                        }
                    }
                }
            )
            hookedTargets.add("Flags.useConcurrentMessageQueueInApps()")
        }.onFailure {
            logD("Flags.useConcurrentMessageQueueInApps not hooked: ${it.message}")
        }

        // 4. Hook MessageQueue.<init>(boolean) -> apply zero-timeout epoll skip if enabled
        runCatching {
            val skipMethod = mqClass.getDeclaredMethod(
                "setSkipEpollWaitForZeroTimeout",
                Long::class.javaPrimitiveType
            ).apply { isAccessible = true }

            XposedHelpers.findAndHookConstructor(
                mqClass,
                Boolean::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (HookConfig.skipZeroTimeoutEpoll && shouldForceForCurrentProcess()) {
                            runCatching {
                                val mPtr = XposedHelpers.getLongField(param.thisObject, "mPtr")
                                if (mPtr != 0L) {
                                    skipMethod.invoke(null, mPtr)
                                }
                            }
                        }
                    }
                }
            )
            hookedTargets.add("MessageQueue.setSkipEpollWaitForZeroTimeout(long)")
        }.onFailure {
            logD("setSkipEpollWaitForZeroTimeout not hooked: ${it.message}")
        }
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        currentProcessPackage = lpparam.packageName
        HookConfig.reload()

        // Self-hook so the LockFreeMQ UI can display real-time LSPosed status
        if (lpparam.packageName == BuildConfig.APPLICATION_ID) {
            installSelfHook(lpparam.classLoader)
        }

        // System Server global hook: override USE_NEW_MESSAGEQUEUE in PlatformCompat / CompatConfig
        // so checking ONLY "系统框架 (android)" in LSPosed applies DeliQueue globally to all apps!
        if (lpparam.packageName == "android") {
            installSystemServerCompatHooks(lpparam.classLoader)
        }

        // Safety net: if sUseDeliQueue hasn't been initialized yet in this process, force it now
        if (HookConfig.forceDeliQueue && HookConfig.isPackageEnabled(lpparam.packageName)) {
            runCatching {
                val mqClass = MessageQueue::class.java
                val initField = mqClass.getDeclaredField("sUseDeliQueueInitialized").apply { isAccessible = true }
                val useField = mqClass.getDeclaredField("sUseDeliQueue").apply { isAccessible = true }
                val initialized = initField.getBoolean(null)
                if (!initialized) {
                    useField.setBoolean(null, true)
                    logD("Early-set sUseDeliQueue=true in handleLoadPackage(${lpparam.packageName})")
                }
                logD("Loaded ${lpparam.packageName} | impl=${DeliQueueProbe.queryImplName()} | sUseDeliQueue=${useField.getBoolean(null)}")
            }
        }
    }

    private fun installSystemServerCompatHooks(classLoader: ClassLoader) {
        val changeId = runCatching {
            MessageQueue::class.java.getDeclaredField("USE_NEW_MESSAGEQUEUE")
                .apply { isAccessible = true }
                .getLong(null)
        }.getOrNull() ?: return

        val compatCallback = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val requestedId = param.args[0] as? Long ?: return
                if (requestedId != changeId) return

                HookConfig.reload()
                if (!HookConfig.globalEnabled || !HookConfig.forceDeliQueue) return

                val appInfo = param.args[1] as? ApplicationInfo
                val pkg = appInfo?.packageName
                val enabled = HookConfig.isPackageEnabled(pkg)
                param.result = enabled
                logD("SystemServer Compat override USE_NEW_MESSAGEQUEUE -> $enabled for pkg=$pkg")
            }
        }

        runCatching {
            val compatConfigClass = XposedHelpers.findClass(
                "com.android.server.compat.CompatConfig",
                classLoader
            )
            XposedHelpers.findAndHookMethod(
                compatConfigClass,
                "isChangeEnabled",
                Long::class.javaPrimitiveType,
                ApplicationInfo::class.java,
                compatCallback
            )
            hookedTargets.add("CompatConfig.isChangeEnabled(USE_NEW_MESSAGEQUEUE)")
            logD("Hooked CompatConfig.isChangeEnabled in system_server (changeId=$changeId)")
        }.onFailure {
            XposedBridge.log("$TAG: failed to hook CompatConfig: ${it.message}")
        }

        runCatching {
            val platformCompatClass = XposedHelpers.findClass(
                "com.android.server.compat.PlatformCompat",
                classLoader
            )
            XposedHelpers.findAndHookMethod(
                platformCompatClass,
                "isChangeEnabled",
                Long::class.javaPrimitiveType,
                ApplicationInfo::class.java,
                compatCallback
            )
            hookedTargets.add("PlatformCompat.isChangeEnabled(USE_NEW_MESSAGEQUEUE)")
        }.onFailure {
            logD("PlatformCompat.isChangeEnabled hook skipped: ${it.message}")
        }
    }

    private fun installSelfHook(classLoader: ClassLoader) {
        runCatching {
            val statusClass = XposedHelpers.findClass(ModuleStatus::class.java.name, classLoader)
            XposedHelpers.findAndHookMethod(
                statusClass,
                "isModuleActive",
                XC_MethodReplacement.returnConstant(true)
            )
            XposedHelpers.findAndHookMethod(
                statusClass,
                "getActiveHookMode",
                XC_MethodReplacement.returnConstant(activeModeDescription)
            )
            val summary = if (hookedTargets.isEmpty()) "无活跃 Hook 点" else hookedTargets.joinToString("\n")
            XposedHelpers.findAndHookMethod(
                statusClass,
                "getHookedTargetsSummary",
                XC_MethodReplacement.returnConstant(summary)
            )
        }.onFailure {
            XposedBridge.log("$TAG: self-hook failed: ${it.message}")
        }
    }
}
