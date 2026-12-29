package io.github.lockfreemq.hook

import android.os.MessageQueue
import android.util.Log
import io.github.libxposed.api.XposedInterface

/**
 * Fallback optimization hook (API 102) used when native Android 17 DeliQueue
 * is unavailable on the current ROM / Android version.
 */
object FallbackMessageQueueHook {

    private const val TAG = "LockFreeMQ-Fallback"
    @Volatile
    private var installed = false

    fun install(xposed: XposedInterface, config: HookConfig) {
        if (installed) return
        installed = true

        runCatching {
            val skipMethod = MessageQueue::class.java.declaredMethods.firstOrNull {
                it.name == "setSkipEpollWaitForZeroTimeout" || it.name == "nativeSetSkipEpollWaitForZeroTimeout"
            } ?: return@runCatching
            skipMethod.isAccessible = true

            val mPtrField = MessageQueue::class.java.getDeclaredField("mPtr").apply {
                isAccessible = true
            }
            val ctor = MessageQueue::class.java.getDeclaredConstructor(Boolean::class.javaPrimitiveType)

            xposed.hook(ctor).intercept { chain ->
                val result = chain.proceed()
                if (config.globalEnabled && config.fallbackOptimization) {
                    runCatching {
                        val mPtr = mPtrField.getLong(chain.thisObject)
                        if (mPtr != 0L) {
                            skipMethod.invoke(null, mPtr)
                        }
                    }
                }
                result
            }
            if (config.debugLog) {
                xposed.log(Log.INFO, TAG, "Hooked MessageQueue.<init> for ${skipMethod.name}")
            }
        }.onFailure {
            xposed.log(Log.WARN, TAG, "Fallback hook skipped: ${it.message}")
        }
    }
}
