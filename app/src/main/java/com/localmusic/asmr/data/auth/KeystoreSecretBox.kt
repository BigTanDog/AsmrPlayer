package com.localmusic.asmr.data.auth

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * 用 AndroidKeyStore 里的 AES-256/GCM 密钥加密 token（TDD §6.9.3）。
 *
 * 三个刻意的选择：
 * 1. **不引 `androidx.security:security-crypto`**：该库已停维护，且 AGENTS §1 明令禁止；
 *    `java.security.KeyStore` + `javax.crypto` 一共就这么多代码。
 * 2. **密钥不可导出**（KeyStore 生成、`setUserAuthenticationRequired(false)`）：要求用户认证的话
 *    每次读 token 都会弹指纹，对一个后台播放器是灾难。
 * 3. **`open()` 一律返回 null 而不抛**：换机、恢复备份、系统重置都会让旧密钥失效，
 *    `Cipher.doFinal` 会抛 `KeyPermanentlyInvalidatedException` / `AEADBadTagException`。
 *    不在这里吃掉，表现就是"换手机后 App 一启动就闪退"（TDD 原文点名过这条）。
 *
 * 落盘格式：`Base64(IV ‖ 密文)`。GCM 的 IV 每次随机，必须跟着密文一起存。
 */
class KeystoreSecretBox(
    private val alias: String = DEFAULT_ALIAS,
) : SecretBox {


    override fun seal(plain: String): String? = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        Base64.encodeToString(cipher.iv + body, Base64.NO_WRAP)
    } catch (e: GeneralSecurityException) {
        null
    } catch (e: IllegalArgumentException) {
        // Base64 编码参数不合法（理论上不会发生，兜住以防 ROM 差异）
        null
    }

    override fun open(sealed: String): String? = try {
        val raw = Base64.decode(sealed, Base64.NO_WRAP)
        // 至少要有 IV，否则连 init 都不用试
        if (raw.size <= IV_BYTES) {
            null
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                javax.crypto.spec.GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES),
            )
            String(
                cipher.doFinal(raw, IV_BYTES, raw.size - IV_BYTES),
                Charsets.UTF_8,
            )
        }
    } catch (e: GeneralSecurityException) {
        // 密钥失效 / 密文被改 / tag 校验失败 —— 全按"没有 token"处理
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    /**
     * 取密钥；没有就生成一把。
     *
     * 注意 `KeyStore.load(null)`：AndroidKeyStore 不需要密码参数，
     * 传 null 是官方写法，不是漏了实现。
     */
    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = store.getEntry(alias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .setUserAuthenticationRequired(false)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/** KeyStore 里的别名：换掉它等于让已存的密文全部解不开，别随手动 */
private const val DEFAULT_ALIAS = "asmr_auth_token"
