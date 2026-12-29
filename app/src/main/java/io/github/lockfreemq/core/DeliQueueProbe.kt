package io.github.lockfreemq.core

import android.annotation.SuppressLint
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.MessageQueue
import android.os.SystemClock
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class SystemProbeResult(
    val androidRelease: String,
    val sdkInt: Int,
    val colorOsVersion: String,
    val buildDisplayId: String,
    val supportsNativeDeliQueue: Boolean,
    val currentImplName: String,
    val sUseDeliQueue: Boolean?,
    val sUseDeliQueueInitialized: Boolean?,
    val useNewMessageQueueChangeId: Long?,
    val hasMessageStackField: Boolean,
    val hasOplusExt: Boolean,
    val hasSkipEpollZeroTimeout: Boolean,
    val hasFlagsClass: Boolean,
)

data class BenchmarkResult(
    val totalMessages: Int,
    val producerThreads: Int,
    val totalDurationMs: Double,
    val throughputMsgPerSec: Long,
    val avgEnqueueLatencyUs: Double,
    val implName: String,
)

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object DeliQueueProbe {

    fun getSystemProp(key: String, defaultValue: String = ""): String {
        return try {
            val sp = Class.forName("android.os.SystemProperties")
            val getMethod = sp.getDeclaredMethod("get", String::class.java, String::class.java)
            (getMethod.invoke(null, key, defaultValue) as? String).orEmpty().ifBlank { defaultValue }
        } catch (_: Throwable) {
            defaultValue
        }
    }

    fun hasNativeDeliQueueSupport(): Boolean {
        return try {
            val mq = MessageQueue::class.java
            mq.getDeclaredMethod("computeUseDeliQueue", Boolean::class.javaPrimitiveType)
            mq.getDeclaredMethod("setUseDeliQueue", Boolean::class.javaPrimitiveType)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun queryImplName(): String {
        return try {
            val method = MessageQueue::class.java.getDeclaredMethod("getImplName")
            method.isAccessible = true
            (method.invoke(null) as? String) ?: "Unknown"
        } catch (_: Throwable) {
            if (hasNativeDeliQueueSupport()) "DeliQueue-Capable" else "Legacy"
        }
    }

    fun probe(): SystemProbeResult {
        val mq = MessageQueue::class.java

        val sUseDeliQueue = runCatching {
            mq.getDeclaredField("sUseDeliQueue").apply { isAccessible = true }.getBoolean(null)
        }.getOrNull()

        val sUseDeliQueueInitialized = runCatching {
            mq.getDeclaredField("sUseDeliQueueInitialized").apply { isAccessible = true }.getBoolean(null)
        }.getOrNull()

        val changeId = runCatching {
            mq.getDeclaredField("USE_NEW_MESSAGEQUEUE").apply { isAccessible = true }.getLong(null)
        }.getOrNull()

        val hasMessageStack = runCatching {
            mq.getDeclaredField("mStack")
            true
        }.getOrDefault(false)

        val hasOplusExt = runCatching {
            Class.forName("android.os.MessageQueueExtImpl")
            true
        }.getOrDefault(false)

        val hasSkipEpoll = runCatching {
            mq.getDeclaredMethod("setSkipEpollWaitForZeroTimeout", Long::class.javaPrimitiveType)
            true
        }.getOrDefault(false)

        val hasFlags = runCatching {
            Class.forName("com.android.internal.hidden_from_bootclasspath.android.os.Flags")
            true
        }.getOrDefault(false)

        return SystemProbeResult(
            androidRelease = Build.VERSION.RELEASE ?: "Unknown",
            sdkInt = Build.VERSION.SDK_INT,
            colorOsVersion = getSystemProp("ro.build.version.oplusrom", "AOSP / Unknown"),
            buildDisplayId = getSystemProp("ro.build.display.id", Build.DISPLAY ?: "Unknown"),
            supportsNativeDeliQueue = hasNativeDeliQueueSupport(),
            currentImplName = queryImplName(),
            sUseDeliQueue = sUseDeliQueue,
            sUseDeliQueueInitialized = sUseDeliQueueInitialized,
            useNewMessageQueueChangeId = changeId,
            hasMessageStackField = hasMessageStack,
            hasOplusExt = hasOplusExt,
            hasSkipEpollZeroTimeout = hasSkipEpoll,
            hasFlagsClass = hasFlags,
        )
    }

    /**
     * Multi-producer -> single-consumer HandlerThread micro-benchmark
     * to measure real-world MessageQueue contention & throughput.
     */
    fun runBenchmark(producerThreads: Int = 4, messagesPerThread: Int = 10_000): BenchmarkResult {
        val totalMessages = producerThreads * messagesPerThread
        val worker = HandlerThread("LockFreeMQ-Bench").apply { start() }
        val processed = AtomicInteger(0)
        val doneLatch = CountDownLatch(1)
        val handler = Handler(worker.looper) {
            if (processed.incrementAndGet() >= totalMessages) {
                doneLatch.countDown()
            }
            true
        }

        val executor = Executors.newFixedThreadPool(producerThreads)
        val startGate = CountDownLatch(1)
        val enqueueNanosTotal = java.util.concurrent.atomic.AtomicLong(0)

        for (t in 0 until producerThreads) {
            executor.execute {
                startGate.await()
                val t0 = SystemClock.elapsedRealtimeNanos()
                for (i in 0 until messagesPerThread) {
                    handler.sendEmptyMessage(i and 0xFF)
                }
                enqueueNanosTotal.addAndGet(SystemClock.elapsedRealtimeNanos() - t0)
            }
        }

        val wallStart = SystemClock.elapsedRealtimeNanos()
        startGate.countDown()
        doneLatch.await(15, TimeUnit.SECONDS)
        val wallElapsedNs = (SystemClock.elapsedRealtimeNanos() - wallStart).coerceAtLeast(1L)

        executor.shutdownNow()
        worker.quitSafely()

        val wallMs = wallElapsedNs / 1_000_000.0
        val throughput = (totalMessages.toDouble() / (wallElapsedNs / 1_000_000_000.0)).toLong()
        val avgEnqueueUs = (enqueueNanosTotal.get().toDouble() / totalMessages) / 1_000.0

        return BenchmarkResult(
            totalMessages = totalMessages,
            producerThreads = producerThreads,
            totalDurationMs = wallMs,
            throughputMsgPerSec = throughput,
            avgEnqueueLatencyUs = avgEnqueueUs,
            implName = queryImplName(),
        )
    }
}
