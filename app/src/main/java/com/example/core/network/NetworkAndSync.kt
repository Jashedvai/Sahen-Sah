package com.example.core.network

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import com.example.SahenSahApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.min

data class NetworkStatus(
    val isConnected: Boolean = false,
    val isUnmetered: Boolean = false,
    val transportLabel: String = "Offline"
)

/**
 * Pure JVM exponential backoff & batch gating policy for offline sync queues.
 */
object SyncBackoffPolicy {
    const val MAX_RETRY_COUNT = 6
    const val BASE_DELAY_MS = 30_000L
    const val MAX_DELAY_MS = 15L * 60_000L
    const val SYNC_TIMEOUT_MS = 15_000L

    fun computeDelayMs(retryCount: Int): Long {
        if (retryCount <= 0) return 0L
        val shift = (retryCount - 1).coerceIn(0, 10)
        val raw = BASE_DELAY_MS * (1L shl shift)
        return min(raw, MAX_DELAY_MS)
    }

    fun isEligibleForRetry(
        status: String,
        retryCount: Int,
        createdAt: Long,
        nowMillis: Long,
        forceManual: Boolean
    ): Boolean {
        if (status == "Synced" || status == "Conflict") return false
        if (forceManual) return true
        if (retryCount >= MAX_RETRY_COUNT) return false
        if (retryCount == 0) return true
        val requiredWait = computeDelayMs(retryCount)
        return (nowMillis - createdAt) >= requiredWait
    }
}

class NetworkMonitor(context: Context) {
    private val appContext = context.applicationContext
    private val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _status = MutableStateFlow(readCurrentStatus())
    val status: StateFlow<NetworkStatus> = _status.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _status.value = readCurrentStatus()
        }

        override fun onLost(network: Network) {
            _status.value = readCurrentStatus()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            _status.value = fromCapabilities(networkCapabilities)
        }
    }

    init {
        runCatching {
            cm?.registerDefaultNetworkCallback(callback)
        }
    }

    fun isOnline(): Boolean {
        val current = readCurrentStatus()
        _status.value = current
        return current.isConnected
    }

    private fun readCurrentStatus(): NetworkStatus {
        val manager = cm ?: return NetworkStatus()
        return runCatching {
            val network = manager.activeNetwork ?: return@runCatching NetworkStatus()
            val caps = manager.getNetworkCapabilities(network) ?: return@runCatching NetworkStatus()
            fromCapabilities(caps)
        }.getOrDefault(NetworkStatus())
    }

    private fun fromCapabilities(caps: NetworkCapabilities): NetworkStatus {
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!validated) return NetworkStatus()
        val unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val label = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }
        return NetworkStatus(isConnected = true, isUnmetered = unmetered, transportLabel = label)
    }

    fun release() {
        runCatching { cm?.unregisterNetworkCallback(callback) }
    }
}

/**
 * Native Android JobScheduler wrapper for battery-efficient, network-constrained deferrable sync.
 * Avoids adding third-party background libraries or waking the CPU while offline.
 */
object OfflineSyncScheduler {
    private const val SYNC_JOB_ID = 4102

    fun schedulePendingSync(context: Context) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        val component = ComponentName(context, SahenSahSyncJobService::class.java)
        val builder = JobInfo.Builder(SYNC_JOB_ID, component)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(false)
            .setBackoffCriteria(SyncBackoffPolicy.BASE_DELAY_MS, JobInfo.BACKOFF_POLICY_EXPONENTIAL)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setRequiresBatteryNotLow(true)
        }
        runCatching { scheduler.schedule(builder.build()) }
    }

    fun cancelPendingSync(context: Context) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        runCatching { scheduler.cancel(SYNC_JOB_ID) }
    }
}

class SahenSahSyncJobService : JobService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as? SahenSahApp ?: return false
        activeJob = serviceScope.launch {
            var reschedule = false
            try {
                val res = app.container.securityRepository.synchronizePendingQueueBackground(
                    batchSize = app.container.performanceMonitor.config.value.syncBatchSize
                )
                reschedule = res.getOrDefault(0) > 0 && app.container.securityRepository.hasRemainingPendingSync()
            } catch (_: Exception) {
                reschedule = true
            } finally {
                jobFinished(params, reschedule)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        return true
    }
}
