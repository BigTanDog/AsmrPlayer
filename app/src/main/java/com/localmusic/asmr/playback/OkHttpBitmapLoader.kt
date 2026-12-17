package com.localmusic.asmr.playback

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.BitmapLoader
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * 通知栏 / 锁屏封面（`decisions/008` 约定 3）。
 *
 * media3 默认的 `DataSourceBitmapLoader` 走它自己的数据源，**不经过我们的 `OkHttpClient`**
 * ——镜像切换、UA、Referer 全部不生效。api 域在部分网络下不可直连时，表现就是"有标题没封面"。
 *
 * 这里用同一个客户端下载图片字节再解码，与 Coil 共用一条网络路径。
 */
@OptIn(UnstableApi::class)
class OkHttpBitmapLoader(private val client: OkHttpClient) : BitmapLoader {

    override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/")

    /** media3 在解内嵌图（artworkData）时会走这个，不联网 */
    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size)
        if (bitmap != null) {
            future.set(bitmap)
        } else {
            future.setException(IOException("decode failed"))
        }
        return future
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        val request = runCatching { Request.Builder().url(uri.toString()).build() }
            .getOrElse {
                future.setException(it)
                return future
            }

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                future.setException(e)
            }

            override fun onResponse(call: Call, response: okhttp3.Response) {
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        future.setException(IOException("HTTP ${resp.code}"))
                        return
                    }
                    val bytes = resp.body?.bytes()
                    val bitmap = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    if (bitmap != null) {
                        future.set(bitmap)
                    } else {
                        future.setException(IOException("decode failed"))
                    }
                }
            }
        })
        return future
    }
}
