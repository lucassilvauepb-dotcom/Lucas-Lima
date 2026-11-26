package com.cinelume.iptv.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.TimeUnit

data class StartupMetricsSnapshot(
    val appInitNs: Long = 0L,
    val activityCreateNs: Long = 0L,
    val firstCacheEmitNs: Long = 0L,
    val firstMeaningfulFrameNs: Long = 0L,
    val catalogItemCount: Int = 0,
    val favoriteCount: Int = 0,
    val historyCount: Int = 0,
    val isOfflineFallback: Boolean = false
) {
    val appToCacheReadyMs: Long
        get() = elapsedMs(appInitNs, firstCacheEmitNs)

    val appToFirstFrameMs: Long
        get() = elapsedMs(appInitNs, firstMeaningfulFrameNs)

    val activityToCacheReadyMs: Long
        get() = elapsedMs(activityCreateNs, firstCacheEmitNs)

    val activityToFirstFrameMs: Long
        get() = elapsedMs(activityCreateNs, firstMeaningfulFrameNs)

    val isComplete: Boolean
        get() = firstCacheEmitNs > 0L && firstMeaningfulFrameNs > 0L

    private fun elapsedMs(startNs: Long, endNs: Long): Long {
        if (startNs <= 0L || endNs <= 0L || endNs < startNs) return -1L
        return TimeUnit.NANOSECONDS.toMillis(endNs - startNs)
    }
}

object StartupMetrics {

    private val _snapshot = MutableStateFlow(StartupMetricsSnapshot())
    val snapshot: StateFlow<StartupMetricsSnapshot> = _snapshot.asStateFlow()

    fun markAppInit(nowNs: Long = System.nanoTime()) {
        _snapshot.update { current ->
            if (current.appInitNs == 0L) current.copy(appInitNs = nowNs) else current
        }
    }

    fun markActivityCreate(nowNs: Long = System.nanoTime()) {
        _snapshot.update { current ->
            val baseApp = if (current.appInitNs == 0L) nowNs else current.appInitNs
            if (current.activityCreateNs == 0L) {
                current.copy(appInitNs = baseApp, activityCreateNs = nowNs)
            } else current
        }
    }

    fun markFirstCacheEmit(
        catalogItemCount: Int,
        favoriteCount: Int,
        historyCount: Int,
        nowNs: Long = System.nanoTime()
    ) {
        _snapshot.update { current ->
            if (current.firstCacheEmitNs == 0L) {
                current.copy(
                    firstCacheEmitNs = nowNs,
                    catalogItemCount = catalogItemCount,
                    favoriteCount = favoriteCount,
                    historyCount = historyCount
                )
            } else current
        }
    }

    fun markFirstMeaningfulFrame(
        isOfflineFallback: Boolean = false,
        nowNs: Long = System.nanoTime()
    ) {
        _snapshot.update { current ->
            if (current.firstMeaningfulFrameNs == 0L) {
                current.copy(
                    firstMeaningfulFrameNs = nowNs,
                    isOfflineFallback = isOfflineFallback
                )
            } else current
        }
    }

    fun resetForMeasurement(nowNs: Long = System.nanoTime()) {
        _snapshot.value = StartupMetricsSnapshot(
            appInitNs = nowNs,
            activityCreateNs = nowNs
        )
    }
}
