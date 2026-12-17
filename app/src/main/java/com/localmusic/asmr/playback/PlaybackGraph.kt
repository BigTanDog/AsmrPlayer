package com.localmusic.asmr.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory

/**
 * **全工程唯一的 `@UnstableApi` 集中点**（TDD §8.1）。
 *
 * media3 的 `DefaultDataSource` / `DefaultMediaSourceFactory` 都标了 `@UnstableApi`，
 * 升级时只有这里需要改。注意用的是 `androidx.annotation.OptIn`，**不是 Kotlin 的 `@OptIn`**。
 */
@OptIn(UnstableApi::class)
object PlaybackGraph {

    fun build(context: Context): ExoPlayer {
        // 本地 content:// 由 DefaultDataSource 直接处理；在线音频走 CDN 直链。
        // 实测（S4 §3.2）CDN 不需要 UA/Referer，所以**保留** DefaultHttpDataSource：
        // 换 OkHttpDataSource 会多一条失败路径，只在遇到 403/412 时才值得换（推翻条件写在 S4 文档里）。
        val baseFactory = DefaultHttpDataSource.Factory()
        val dataSourceFactory = DefaultDataSource.Factory(context, baseFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)   // 拔耳机/蓝牙断开自动暂停
            // 本地播放只需要 CPU 持有，不需要 WifiLock；S3 接在线后再评估 NETWORK
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
    }
}
