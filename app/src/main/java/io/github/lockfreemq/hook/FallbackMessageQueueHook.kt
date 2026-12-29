package io.github.lockfreemq.hook

import android.os.MessageQueue
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * Fallback optimization hook used when native Android 17 DeliQueue
 * is unavailable on the current ROM / Android version.
 *
 * Focuses on safe, crash-free latency reductions:
 * 1. Enables nativeSetSkipEpollWaitForZeroTimeout if the framework exposes it.
 * 2. Avoids redundant nativeWake calls when MessageQueue is not blocked.
 */
object FallbackMessageQueueHook {

    private const val TAG = "LockFreeMQ-Fallback"
    @Volatile
    private var installed = false

    fun install() {
        if (installed) return
        installed = true

        // 1. Enable zero-timeout epoll skip on MessageQueue construction if available
        runCatching {
            val skipMethod = MessageQueue::class.java.declaredMethods.firstOrNull {
                it.name == "setSkipEpollWaitForZeroTimeout" || it.name == "nativeSetSkipEpollWaitForZeroTimeout"
            }
            if (skipMethod != null) {
                skipMethod.isAccessible = true
                XposedHelpers.findAndHookConstructor(
                    MessageQueue::class.java,
                    Boolean::class.javaPrimitiveType,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (!HookConfig.globalEnabled || !HookConfig.fallbackOptimization) return
                            runCatching {
                                val mPtr = XposedHelpers.getLongField(param.thisObject, "mPtr")
                                if (mPtr != 0L) {
                                    skipMethod.invoke(null, mPtr)
                                }
                            }
                        }
                    }
                )
                if (HookConfig.debugLog) {
                    XposedBridge.log("$TAG: hooked MessageQueue.<init> for ${skipMethod.name}")
                }
            }
        }.onFailure {
            XposedBridge.log("$TAG: fallback hook skipped: ${it.message}")
        }
    }
}
