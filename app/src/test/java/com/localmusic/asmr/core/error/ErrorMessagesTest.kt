package com.localmusic.asmr.core.error

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 文案单一来源的守卫：加了 `ErrorCode` 却忘了映射，界面会显示空字符串——
 * 这比报错更难查，所以用测试钉住。
 */
class ErrorMessagesTest {

    @Test
    fun everyCodeHasText() {
        ErrorCode.values().forEach { code ->
            assertNotEquals("$code 没有映射文案", 0, ErrorMessages.resOf(code))
        }
    }

    @Test
    fun codesDoNotShareSameText() {
        val resIds = ErrorCode.values().map { ErrorMessages.resOf(it) }
        assertEquals("有两个错误共用同一条文案，等于又回到'同一错误多种说法'的反面", resIds.size, resIds.toSet().size)
    }
}
