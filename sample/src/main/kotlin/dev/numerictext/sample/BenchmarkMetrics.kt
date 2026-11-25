package dev.numerictext.sample

import android.app.Activity
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import java.io.File
import org.json.JSONObject

/** Sample-only observer. ART counters cover the whole process, including this observer. */
internal class BenchmarkMetrics(private val activity: Activity, private val durationMs: Long) : AutoCloseable {
    private val thread = HandlerThread("numeric-benchmark").apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val durations = LongArray(72_000)
    private var count = 0
    private var overDeadline = 0
    private var dropped = 0
    private var before = emptyMap<String, String?>()
    private var started = 0L
    @Suppress("DEPRECATION") // WindowManager.defaultDisplay is the API 26-compatible path.
    private val period = (1_000_000_000.0 / activity.windowManager.defaultDisplay.refreshRate).toLong()
    private val listener = Window.OnFrameMetricsAvailableListener { _, metrics, lost ->
        val total = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
        if (count < durations.size) durations[count++] = total
        val deadline = if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.DEADLINE) else period
        if (total > deadline) overDeadline++
        dropped += lost
    }
    private val start = Runnable {
        before = Debug.getRuntimeStats()
        started = android.os.SystemClock.elapsedRealtime()
        activity.window.addOnFrameMetricsAvailableListener(listener, worker)
        main.postDelayed(stop, durationMs)
    }
    private val stop = Runnable {
        activity.window.removeOnFrameMetricsAvailableListener(listener)
        worker.post {
            val after: Map<String, String?> = Debug.getRuntimeStats()
            val sorted = durations.copyOf(count).apply { sort() }
            fun percentile(p: Double) = if (count == 0) JSONObject.NULL else sorted[((count - 1) * p).toInt()] / 1_000_000.0
            val delta = JSONObject()
            after.forEach { (key, value) ->
                val a = value?.toLongOrNull()
                val b = before[key]?.toLongOrNull()
                if (a != null && b != null) delta.put(key, a - b)
            }
            val runtime = Runtime.getRuntime()
            val result = JSONObject()
                .put("sdk", Build.VERSION.SDK_INT)
                .put("model", Build.MODEL)
                .put("display_hz", 1_000_000_000.0 / period)
                .put("interval_ms", activity.intent.getLongExtra("benchmark_interval_ms", 0))
                .put("texts", activity.intent.getIntExtra("benchmark_count", 1))
                .put("native", activity.intent.getBooleanExtra("benchmark_native", false))
                .put("structural", activity.intent.getBooleanExtra("benchmark_structural", false))
                .put("elapsed_ms", android.os.SystemClock.elapsedRealtime() - started)
                .put("frames", count).put("over_deadline", overDeadline).put("dropped_reports", dropped)
                .put("frame_total_p50_ms", percentile(.5)).put("frame_total_p95_ms", percentile(.95))
                .put("frame_total_p99_ms", percentile(.99))
                .put("java_heap_used_bytes", runtime.totalMemory() - runtime.freeMemory())
                .put("native_heap_allocated_bytes", Debug.getNativeHeapAllocatedSize())
                .put("art_delta", delta)
            val temporary = File(activity.filesDir, "benchmark.json.tmp")
            temporary.writeText(result.toString(2))
            check(temporary.renameTo(File(activity.filesDir, "benchmark.json")))
        }
    }

    init {
        File(activity.filesDir, "benchmark.json").delete()
        main.postDelayed(start, 5000)
    }

    override fun close() {
        main.removeCallbacks(start)
        main.removeCallbacks(stop)
        activity.window.removeOnFrameMetricsAvailableListener(listener)
        thread.quitSafely()
    }
}
