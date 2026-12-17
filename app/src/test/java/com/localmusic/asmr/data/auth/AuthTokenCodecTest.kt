package com.localmusic.asmr.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 凭据编解码的降级路径（TDD §6.9.3）。
 *
 * 为什么必须测：真正的实现在 AndroidKeyStore 里，JVM 单测跑不起来；
 * 而"密文解不开就当作没有 token"这条**漏了就是换机后一启动就闪退**——
 * 这是 TDD 原文点名的最容易漏的地方。
 */
class AuthTokenCodecTest {

    /** 可逆的假实现：够用来验证"值回来对不对" */
    private class PrefixBox : SecretBox {
        override fun seal(plain: String): String = "enc:$plain"
        override fun open(sealed: String): String? =
            if (sealed.startsWith("enc:")) sealed.removePrefix("enc:") else null
    }

    /** 模拟换机/密钥失效：Keystore 抛什么异常没法穷举，这里随便抛一种 */
    private class BrokenBox : SecretBox {
        override fun seal(plain: String): String? = null
        override fun open(sealed: String): String? =
            throw IllegalStateException("KeyPermanentlyInvalidatedException")
    }

    @Test
    fun roundTrip() {
        val codec = AuthTokenCodec(PrefixBox())
        val enc = codec.encode("jwt-abc")
        assertEquals("enc:jwt-abc", enc)
        assertEquals("jwt-abc", codec.decode(enc))
    }

    @Test
    fun emptyTokenIsNotStored() {
        val codec = AuthTokenCodec(PrefixBox())
        assertNull("空 token 不该被加密成一段合法密文", codec.encode(""))
        assertNull(codec.encode("   "))
    }

    @Test
    fun blankOrMissingCiphertextDecodesToNull() {
        val codec = AuthTokenCodec(PrefixBox())
        assertNull(codec.decode(null))
        assertNull(codec.decode(""))
        assertNull(codec.decode("   "))
    }

    @Test
    fun brokenKeystoreDegradesInsteadOfCrashing() {
        val codec = AuthTokenCodec(BrokenBox())
        assertNull(
            "换机 / 恢复备份 / 系统重置后旧密钥解不开，必须降级成'没有 token'，不能崩",
            codec.decode("whatever"),
        )
    }

    @Test
    fun sealFailureReturnsNull() {
        val codec = AuthTokenCodec(BrokenBox())
        assertNull(codec.encode("jwt-abc"))
    }

    @Test
    fun emptyPlaintextFromBoxIsTreatedAsAbsent() {
        val box = object : SecretBox {
            override fun seal(plain: String): String = "x"
            override fun open(sealed: String): String = ""
        }
        assertNull("解出空串等于没有 token", AuthTokenCodec(box).decode("x"))
    }
}
