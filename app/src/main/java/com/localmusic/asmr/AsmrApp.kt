package com.localmusic.asmr

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.localmusic.asmr.di.AppContainer

class AsmrApp : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // 线路恢复已收口到 AppContainer 的单一 collector（R23）：冷启动即生效，
        // 不再依赖 OnlineViewModel 是否被创建；这里不重复读，避免双写。

        // 单图保存的临时目录：上次下到一半被杀会留下 .part，启动时清掉（S7）
        container.imageSaver.clearTemp()
        // 下载任务的孤儿目录/zip/.part：进程被杀后任务表清空，磁盘上可能留着一整个作品（S7）
        container.downloadEngine.cleanupOrphans()

        // 登录态预热：只解一次密文，之后拦截器读内存缓存。
        // 它自己派协程去做，不占主线程（冷启动 release 包实测 142ms，别在这里加分毫秒）。
        container.authStore.warmUp()
    }

    /**
     * Coil 复用网络层那个 OkHttpClient。
     *
     * 否则封面会绕过镜像与限速直接打到原域名——症状是"列表出来了但封面全裂"。
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient { container.remote.okHttpClient }
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizePercent(0.20)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(64L * 1024 * 1024)
                .build()
        }
        .crossfade(true)
        .build()
}

/** Compose 里取容器：`LocalContext.current.appContainer` */
val Context.appContainer: AppContainer
    get() = (applicationContext as AsmrApp).container
