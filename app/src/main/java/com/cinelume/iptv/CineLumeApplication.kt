package com.cinelume.iptv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.cinelume.iptv.data.DataStoreDisplayPreferencesRepository
import com.cinelume.iptv.data.RoomCatalogRepository
import com.cinelume.iptv.data.StartupMetrics
import com.cinelume.iptv.data.local.CineLumeDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class CineLumeApplication : Application(), ImageLoaderFactory {

    private val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        StartupMetrics.markAppInit()
        // Pre-warm Room + DataStore on background IO threads so Activity.onCreate never blocks
        warmupScope.launch {
            runCatching {
                val db = CineLumeDatabase.getInstance(applicationContext)
                RoomCatalogRepository(db.dao()).ensureSeeded()
                DataStoreDisplayPreferencesRepository(applicationContext).preferences.first()
            }
        }
    }

    override fun newImageLoader(): ImageLoader {
        val imageHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(imageHttpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .strongReferencesEnabled(true)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("cinelume_image_cache"))
                    .maxSizeBytes(120L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .allowRgb565(true)
            .crossfade(180)
            .build()
    }
}
