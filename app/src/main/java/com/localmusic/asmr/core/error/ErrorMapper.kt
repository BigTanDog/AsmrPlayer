package com.localmusic.asmr.core.error

import retrofit2.HttpException
import java.io.IOException

/**
 * 异常 → [ErrorCode] 的唯一入口。
 *
 * 抽成纯函数有两个原因：
 * 1. 三个 ViewModel 各自 `when (e)` 一遍，404 在一处是「作品不存在」、另一处是「接口异常」；
 * 2. JVM 单测能直接构造 `HttpException`，把 TDD §14 的每一行钉住。
 */
object ErrorMapper {

    fun of(error: Throwable): ErrorCode = when (error) {
        is HttpException -> ofStatus(error.code())
        // SocketTimeoutException / UnknownHostException / ConnectException 都是 IOException
        is IOException -> ErrorCode.NETWORK
        else -> ErrorCode.SERVER
    }

    /**
     * HTTP 状态码的语义（TDD §14）：
     * - 401 / 419：登录态问题，匿名请求遇到它说明"站点要求登录"，不是网络问题；
     * - 403：**不是登录态问题**。asmr.one 前面的 CDN 出 403 基本是风控/限流拦了请求，
     *   让用户"去登录"是条死路（本 app 匿名只读，P3 才有账号）；归 SERVER，提示"稍后再试"；
     * - 404：作品/音轨不存在，**换镜像也没用**，必须直说；
     * - 429：限流，换镜像会更快把其他线路也打挂，交给用户等；
     * - 5xx：线路挂了，拦截器已经换过一轮，到这里的含义是"全都挂了"。
     *
     * 公开是因为下载层拿的是 OkHttp 的裸 `Response`（不是 Retrofit），没有 `HttpException` 可抛；
     * 口径必须只在这一处，不能第二处再写一遍 `when (code)`。
     */
    fun ofStatus(code: Int): ErrorCode = when (code) {
        401, 419 -> ErrorCode.AUTH_REQUIRED
        403 -> ErrorCode.SERVER
        404 -> ErrorCode.NOT_FOUND
        429 -> ErrorCode.RATE_LIMITED
        else -> ErrorCode.SERVER
    }
}
