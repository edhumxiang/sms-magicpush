package com.edx.smsforwarder

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 磁盘文件 AES-256-GCM 加密。
 * 密钥存 Android Keystore（硬件保护，不出库）；IV 随机生成并随密文落盘。
 * 文件格式：MAGIC(4) + IV(12) + 密文。
 */
object SecureStore {

    private const val KEY_ALIAS = "smsforwarder.file.v1"
    private const val MAGIC = "SMF1"
    private const val IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PROVIDER = "AndroidKeyStore"

    private val random = SecureRandom()

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): ByteArray {
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return MAGIC.toByteArray(Charsets.US_ASCII) + iv + ct
    }

    /** 返回 null = 非本格式（旧明文文件，调用方按明文解析）；解密失败也返回 null（调用方兜底为空）。 */
    fun decrypt(data: ByteArray): String? {
        if (data.size < MAGIC.length + IV_LEN) return null
        if (String(data, 0, MAGIC.length, Charsets.US_ASCII) != MAGIC) return null
        val iv = data.copyOfRange(MAGIC.length, MAGIC.length + IV_LEN)
        val ct = data.copyOfRange(MAGIC.length + IV_LEN, data.size)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}
