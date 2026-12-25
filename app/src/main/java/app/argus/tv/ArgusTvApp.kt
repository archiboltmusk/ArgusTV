package app.argus.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

/**
 * Configures a low-RAM Coil pipeline tuned for 938 MB–2 GB Android TV projectors.
 * Uses RGB_565 bitmaps by default (2x lower RAM than ARGB_8888) and strict cache caps
 * so video decoding buffers always stay healthy.
 */
class ArgusTvApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(28 * 1024 * 1024) // Hard 28 MB cap
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("poster_cache"))
                    .maxSizeBytes(120L * 1024 * 1024) // 120 MB cap
                    .build()
            }
            .allowRgb565(true)
            .crossfade(180)
            .respectCacheHeaders(false)
            .build()
    }
}
