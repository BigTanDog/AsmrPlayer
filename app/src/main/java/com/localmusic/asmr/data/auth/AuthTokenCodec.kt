package com.localmusic.asmr.data.auth

/**
 * `SecretBox` 与"空值/坏值"之间的那层，纯逻辑、可 JVM 单测（TDD §6.9.3）。
 *
 * 为什么单独一层：`KeystoreSecretBox` 依赖 AndroidKeyStore，单测里跑不起来；
 * 而"密文解不开时要当作没有 token"这条是**换机后闪退**的直接成因，必须被测试钉住。
 * 把判空、去空白、解码失败的处理放在这里，用假的 [SecretBox] 就能覆盖全部分支。
 */
class AuthTokenCodec(private val box: SecretBox) {

    /** 空 token 不落盘（返回 null），避免把 `""` 加密成一段合法密文后又解出空串 */
    fun encode(token: String): String? {
        val plain = token.trim()
        if (plain.isEmpty()) return null
        return box.seal(plain)
    }

    /**
     * 解不开一律 null。
     *
     * [SecretBox] 契约是"不抛"，但那只是我们自己的实现；这里再兜一层是因为
     * **ROM 差异下 KeyStore 抛什么异常没法穷举**（TDD §6.9.3 要求降级、不崩）。
     * 不记日志：日志里出现密文或明文都算凭据泄漏。
     */
    fun decode(sealed: String?): String? {
        val raw = sealed?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val plain = try {
            box.open(raw)
        } catch (e: RuntimeException) {
            null
        }
        return plain?.takeIf { it.isNotBlank() }
    }
}
