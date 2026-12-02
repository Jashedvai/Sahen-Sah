package com.example.core.performance

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.LinkedHashMap

enum class PerformanceTier(val label: String) {
    LOW_RAM("Low-RAM (2-3 GB)"),
    BALANCED("Balanced (4-6 GB)"),
    HIGH_PERFORMANCE("High-performance (8 GB+)")
}

@Immutable
data class DeviceCapabilities(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val isLowRamDevice: Boolean,
    val isSystemLowMemory: Boolean,
    val cpuCores: Int,
    val apiLevel: Int,
    val densityDpi: Int,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val availableStorageMb: Long,
    val isPowerSaveMode: Boolean,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val reducedMotionEnabled: Boolean
)

@Immutable
data class PerformanceConfig(
    val tier: PerformanceTier,
    val enableSoftShadows: Boolean,
    val enableBlurMask: Boolean,
    val enableAnimations: Boolean,
    val listPageSize: Int,
    val chartSampleLimit: Int,
    val searchDebounceMs: Long,
    val cacheMaxEntries: Int,
    val syncBatchSize: Int,
    val maxConcurrentJobs: Int,
    val trimLevel: Int = 0
)

val LocalPerformanceConfig = staticCompositionLocalOf {
    PerformanceClassifier.defaultConfigFor(PerformanceTier.BALANCED)
}

/**
 * Pure JVM classifier so device tier selection across 2GB, 3GB, 4GB, 6GB, and 8GB+ RAM
 * can be verified deterministically in unit tests.
 */
object PerformanceClassifier {
    private const val MB_3_5_GB = 3584L
    private const val MB_7_GB = 7168L

    fun classify(
        capabilities: DeviceCapabilities,
        trimLevel: Int = 0
    ): PerformanceConfig {
        val criticalPressure = trimLevel >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            capabilities.isSystemLowMemory ||
            capabilities.availableRamMb in 1L..256L

        val baseTier = when {
            capabilities.isLowRamDevice || capabilities.totalRamMb < MB_3_5_GB -> PerformanceTier.LOW_RAM
            capabilities.totalRamMb >= MB_7_GB && capabilities.cpuCores >= 6 -> PerformanceTier.HIGH_PERFORMANCE
            else -> PerformanceTier.BALANCED
        }

        val effectiveTier = if (criticalPressure && baseTier != PerformanceTier.LOW_RAM) {
            PerformanceTier.LOW_RAM
        } else {
            baseTier
        }

        val batteryConstrained = capabilities.isPowerSaveMode ||
            (!capabilities.isCharging && capabilities.batteryPercent in 1..15)

        val enableShadows = effectiveTier != PerformanceTier.LOW_RAM && !batteryConstrained
        val enableBlur = effectiveTier == PerformanceTier.HIGH_PERFORMANCE && !batteryConstrained
        val enableAnimations = !capabilities.reducedMotionEnabled &&
            effectiveTier != PerformanceTier.LOW_RAM &&
            !batteryConstrained

        return when (effectiveTier) {
            PerformanceTier.LOW_RAM -> PerformanceConfig(
                tier = PerformanceTier.LOW_RAM,
                enableSoftShadows = false,
                enableBlurMask = false,
                enableAnimations = false,
                listPageSize = 40,
                chartSampleLimit = 14,
                searchDebounceMs = 300L,
                cacheMaxEntries = 32,
                syncBatchSize = 10,
                maxConcurrentJobs = 1,
                trimLevel = trimLevel
            )
            PerformanceTier.BALANCED -> PerformanceConfig(
                tier = PerformanceTier.BALANCED,
                enableSoftShadows = enableShadows,
                enableBlurMask = false,
                enableAnimations = enableAnimations,
                listPageSize = 80,
                chartSampleLimit = 30,
                searchDebounceMs = 200L,
                cacheMaxEntries = 96,
                syncBatchSize = 25,
                maxConcurrentJobs = 2,
                trimLevel = trimLevel
            )
            PerformanceTier.HIGH_PERFORMANCE -> PerformanceConfig(
                tier = PerformanceTier.HIGH_PERFORMANCE,
                enableSoftShadows = enableShadows,
                enableBlurMask = enableBlur,
                enableAnimations = enableAnimations,
                listPageSize = 150,
                chartSampleLimit = 60,
                searchDebounceMs = 150L,
                cacheMaxEntries = 256,
                syncBatchSize = 50,
                maxConcurrentJobs = 3,
                trimLevel = trimLevel
            )
        }
    }

    fun defaultConfigFor(tier: PerformanceTier): PerformanceConfig = when (tier) {
        PerformanceTier.LOW_RAM -> PerformanceConfig(
            tier = PerformanceTier.LOW_RAM,
            enableSoftShadows = false,
            enableBlurMask = false,
            enableAnimations = false,
            listPageSize = 40,
            chartSampleLimit = 14,
            searchDebounceMs = 300L,
            cacheMaxEntries = 32,
            syncBatchSize = 10,
            maxConcurrentJobs = 1
        )
        PerformanceTier.BALANCED -> PerformanceConfig(
            tier = PerformanceTier.BALANCED,
            enableSoftShadows = true,
            enableBlurMask = false,
            enableAnimations = true,
            listPageSize = 80,
            chartSampleLimit = 30,
            searchDebounceMs = 200L,
            cacheMaxEntries = 96,
            syncBatchSize = 25,
            maxConcurrentJobs = 2
        )
        PerformanceTier.HIGH_PERFORMANCE -> PerformanceConfig(
            tier = PerformanceTier.HIGH_PERFORMANCE,
            enableSoftShadows = true,
            enableBlurMask = true,
            enableAnimations = true,
            listPageSize = 150,
            chartSampleLimit = 60,
            searchDebounceMs = 150L,
            cacheMaxEntries = 256,
            syncBatchSize = 50,
            maxConcurrentJobs = 3
        )
    }

    fun applyUserOverrides(
        base: PerformanceConfig,
        overrideMode: String,
        lowMemoryMode: Boolean,
        reducedAnimations: Boolean
    ): PerformanceConfig {
        var next = when {
            lowMemoryMode || overrideMode == "low_ram" -> base.copy(
                tier = PerformanceTier.LOW_RAM,
                enableSoftShadows = false,
                enableBlurMask = false,
                enableAnimations = false,
                listPageSize = base.listPageSize.coerceAtMost(40),
                chartSampleLimit = base.chartSampleLimit.coerceAtMost(14),
                searchDebounceMs = maxOf(base.searchDebounceMs, 300L),
                cacheMaxEntries = base.cacheMaxEntries.coerceAtMost(32),
                syncBatchSize = base.syncBatchSize.coerceAtMost(10),
                maxConcurrentJobs = 1
            )
            overrideMode == "balanced" && base.tier == PerformanceTier.HIGH_PERFORMANCE -> base.copy(
                tier = PerformanceTier.BALANCED,
                enableBlurMask = false,
                listPageSize = 80,
                chartSampleLimit = 30,
                cacheMaxEntries = 96,
                syncBatchSize = 25,
                maxConcurrentJobs = 2
            )
            else -> base
        }
        if (reducedAnimations) {
            next = next.copy(enableAnimations = false)
        }
        return next
    }
}

/**
 * Bounded, thread-safe in-memory LRU cache that automatically trims under OS memory pressure.
 */
class BoundedMemoryCache<K, V>(@Volatile private var maxEntries: Int) {
    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    fun get(key: K): V? = map[key]

    @Synchronized
    fun put(key: K, value: V) {
        if (maxEntries <= 0) return
        map[key] = value
    }

    @Synchronized
    fun resize(newMax: Int) {
        maxEntries = newMax.coerceAtLeast(0)
        val iterator = map.entries.iterator()
        while (map.size > maxEntries && iterator.hasNext()) {
            iterator.next()
            iterator.remove()
        }
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun trimToHalf() {
        val target = (map.size / 2).coerceAtLeast(0)
        val iterator = map.entries.iterator()
        while (map.size > target && iterator.hasNext()) {
            iterator.next()
            iterator.remove()
        }
    }

    @Synchronized
    fun size(): Int = map.size
}

class DevicePerformanceMonitor(private val context: Context) {
    private val appContext = context.applicationContext
    private var currentTrimLevel: Int = 0

    private val _capabilities = MutableStateFlow(readFastCapabilities())
    val capabilities: StateFlow<DeviceCapabilities> = _capabilities.asStateFlow()

    private val _config = MutableStateFlow(PerformanceClassifier.classify(_capabilities.value, currentTrimLevel))
    val config: StateFlow<PerformanceConfig> = _config.asStateFlow()

    val summaryCache = BoundedMemoryCache<String, Any>(_config.value.cacheMaxEntries)

    fun refresh() {
        val caps = readFullCapabilities()
        _capabilities.value = caps
        val next = PerformanceClassifier.classify(caps, currentTrimLevel)
        _config.value = next
        summaryCache.resize(next.cacheMaxEntries)
    }

    fun onTrimMemory(level: Int) {
        currentTrimLevel = level
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> summaryCache.clear()
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> summaryCache.trimToHalf()
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> summaryCache.trimToHalf()
        }
        val next = PerformanceClassifier.classify(_capabilities.value, currentTrimLevel)
        _config.value = next
        summaryCache.resize(next.cacheMaxEntries)
    }

    fun onLowMemory() {
        currentTrimLevel = ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        summaryCache.clear()
        val next = PerformanceClassifier.classify(_capabilities.value, currentTrimLevel)
        _config.value = next
        summaryCache.resize(next.cacheMaxEntries)
    }

    private fun readFastCapabilities(): DeviceCapabilities {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }

        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(512L)
        val availRamMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L)
        val isLowRamDevice = am?.isLowRamDevice ?: (totalRamMb < 3584L)
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isPowerSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)
        val displayMetrics = appContext.resources.displayMetrics

        return DeviceCapabilities(
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            isLowRamDevice = isLowRamDevice,
            isSystemLowMemory = memInfo.lowMemory,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            apiLevel = Build.VERSION.SDK_INT,
            densityDpi = displayMetrics.densityDpi,
            screenWidthPx = displayMetrics.widthPixels,
            screenHeightPx = displayMetrics.heightPixels,
            availableStorageMb = 0L,
            isPowerSaveMode = isPowerSave,
            batteryPercent = 100,
            isCharging = false,
            reducedMotionEnabled = false
        )
    }

    private fun readFullCapabilities(): DeviceCapabilities {
        val fast = readFastCapabilities()

        val batteryIntent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val availableStorageMb = runCatching {
            val stat = StatFs(appContext.filesDir.absolutePath)
            (stat.availableBlocksLong * stat.blockSizeLong) / (1024L * 1024L)
        }.getOrDefault(0L)

        val reducedMotion = runCatching {
            Settings.Global.getFloat(
                appContext.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)

        return fast.copy(
            availableStorageMb = availableStorageMb,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            reducedMotionEnabled = reducedMotion
        )
    }
}
