package com.localmusic.asmr.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 在线音轨的三级候选链（TDD §8.6）。
 *
 * 1. `mediaStreamUrl`——多数作品直接给 CDN 直链；
 * 2. `streamLowQualityUrl`——弱网降级，**经常是空串**，不能当成一定有；
 * 3. `{base}/api/media/stream/{hash}`——302 到带短时效签名的地址，兜底。
 *
 * 第 3 条里的 `hash` 形如 `"243448/51934"`，**自带斜杠**，必须按路径段逐个编码：
 * 整体塞进一个段会变成 `%2F`，服务端大概率 404（TDD §17-9 仍未验证，这是它的第一道保险）。
 */
class StreamUrlResolver(private val baseUrlProvider: () -> String) {

    /**
     * 调用方可能只给 host（不带 scheme）。
     *
     * 之前这里直接 `toHttpUrlOrNull()`：没有 scheme 会返回 null，第三级兜底**永远是空**
     * ——单测里传的是带 `https://` 的字符串，所以测试全绿、真机全废。
     * 统一在这里补 scheme，并把"补不出来"的情况收口成空串。
     */
    private fun normalizedBase(): String {
        val raw = baseUrlProvider().trim()
        if (raw.isEmpty()) return ""
        return if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
    }

    fun candidates(track: FlatTrack): List<String> {
        val out = LinkedHashSet<String>()
        track.streamUrl?.takeIf { it.isNotBlank() }?.let { out += it }
        track.lowQualityUrl?.takeIf { it.isNotBlank() }?.let { out += it }
        streamByHash(track.hash)?.let { out += it }
        return out.toList()
    }

    private fun streamByHash(hash: String?): String? {
        val value = hash?.takeIf { it.isNotBlank() } ?: return null
        val base = normalizedBase().toHttpUrlOrNull() ?: return null
        val builder = base.newBuilder().addPathSegments("api/media/stream")
        value.split('/').filter { it.isNotEmpty() }.forEach { segment ->
            builder.addPathSegment(segment)
        }
        return builder.build().toString()
    }
}
