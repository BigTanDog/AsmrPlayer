package com.localmusic.asmr.core.error

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * TDD §14 的错误矩阵在这里逐行落地：
 * 状态码判错的表现是「作品不存在」显示成「网络异常」，用户会去换线路、重启 App，白折腾。
 */
class ErrorMapperTest {

    private fun http(code: Int): HttpException = HttpException(
        Response.error<Any>(code, "{}".toResponseBody("application/json".toMediaType()))
    )

    @Test
    fun ioExceptionIsNetwork() {
        assertEquals(ErrorCode.NETWORK, ErrorMapper.of(IOException("broken pipe")))
        assertEquals(ErrorCode.NETWORK, ErrorMapper.of(SocketTimeoutException("timeout")))
    }

    @Test
    fun notFoundIsNotFound() {
        assertEquals(ErrorCode.NOT_FOUND, ErrorMapper.of(http(404)))
    }

    @Test
    fun rateLimitedIsRateLimited() {
        assertEquals(ErrorCode.RATE_LIMITED, ErrorMapper.of(http(429)))
    }

    @Test
    fun unauthorizedMapsToAuthRequired() {
        // 匿名请求返回 401 = 站点开始要求登录（P4 风险），不是"网络异常"
        assertEquals(ErrorCode.AUTH_REQUIRED, ErrorMapper.of(http(401)))
        assertEquals(ErrorCode.AUTH_REQUIRED, ErrorMapper.of(http(419)))
        // 403 不是登录态问题：CDN 风控拦了请求，提示「去登录」是死路，归 SERVER（R2）
        assertEquals(ErrorCode.SERVER, ErrorMapper.of(http(403)))
    }

    @Test
    fun serverErrorsMapToServer() {
        assertEquals(ErrorCode.SERVER, ErrorMapper.of(http(500)))
        assertEquals(ErrorCode.SERVER, ErrorMapper.of(http(502)))
        // 4xx 里没有专门语义的（400 参数错误）也只能归到 SERVER，
        // 不假装知道原因，更不能说成"作品不存在"
        assertEquals(ErrorCode.SERVER, ErrorMapper.of(http(400)))
    }

    @Test
    fun unknownThrowableIsServer() {
        assertEquals(ErrorCode.SERVER, ErrorMapper.of(IllegalStateException("boom")))
    }
}
