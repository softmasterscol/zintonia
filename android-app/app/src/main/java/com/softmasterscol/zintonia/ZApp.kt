package com.softmasterscol.zintonia

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.disk.DiskCache
import com.softmasterscol.zintonia.data.Repo
import okio.Path.Companion.toOkioPath

/** Aplicación: configura la carga de logos (memoria y disco, sin animaciones para ir rápido). */
class ZApp : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { Repo.http })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.15).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("logos").toOkioPath()).maxSizeBytes(60L * 1024 * 1024).build() }
            .crossfade(false)
            .build()
}
