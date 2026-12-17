package com.localmusic.asmr.data.remote

import com.localmusic.asmr.core.TextDecode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 拉取字幕正文。
 *
 * 编码必须容错：日文字幕多为 UTF-8，但也有 GBK 的老资源，还有带 BOM 的。
 * 一律先按 BOM 判断，再试 UTF-8；替换字符超过 2% 就退回 GBK（TDD §10.5 的边界）。
 */
class SubtitleFetcher(private val client: OkHttpClient) {

    suspend fun fetch(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val bytes = response.body?.bytes() ?: return@use null
                decode(bytes)
            }
        }.getOrNull()
    }

    fun decode(bytes: ByteArray): String = TextDecode.decode(bytes)
}
