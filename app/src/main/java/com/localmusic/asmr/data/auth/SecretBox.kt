package com.localmusic.asmr.data.auth

/**
 * 加解密的唯一入口（TDD §6.9.3）。
 *
 * 抽成接口只为一件事：**让"解密失败要降级"这条能被 JVM 单测钉住**。
 * 真实现依赖 AndroidKeyStore，在单测里跑不起来；假实现可以随便抛异常。
 *
 * 契约：**实现方不得向外抛异常**，失败一律返回 null（调用方按"凭据不存在"处理）。
 * 反过来，调用方也不许假设 `open()` 一定成功。
 */
interface SecretBox {

    /** 明文 → 可落盘的字符串（实现自己决定编码）。失败返回 null。 */
    fun seal(plain: String): String?

    /** 落盘字符串 → 明文。任何失败（密钥失效、密文被改、编码坏）都返回 null。 */
    fun open(sealed: String): String?
}
