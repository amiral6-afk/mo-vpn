package com.v2ray.ang.util

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Authenticated encryption backed by a non-exportable Android Keystore key.
 *
 * The key material never leaves the Keystore, so a copy of the stored ciphertext is useless
 * without the device. Used for values that must not be recoverable from a backup of MMKV.
 *
 * Workaround: none. AES/GCM with [KeyGenParameterSpec] exists since API 23, below this app's
 * minSdk. A Keystore failure (vendor defect or a wiped key) returns null instead of crashing;
 * callers must treat null as "unavailable" and never as success.
 */
object SecretBox {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val VERSION_PREFIX = "v1"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_SIZE_BITS = 256

    /** Seals [plaintext] as `v1:<iv>:<ciphertext>` with base64 parts, or null on failure. */
    fun encrypt(alias: String, plaintext: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey(alias))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val encoded = listOf(cipher.iv, ciphertext).joinToString(":") {
            Base64.encodeToString(it, Base64.NO_WRAP)
        }
        "$VERSION_PREFIX:$encoded"
    }.getOrNull()

    /** Opens a payload produced by [encrypt]; null when it is malformed or the key is gone. */
    fun decrypt(alias: String, payload: String): String? = runCatching {
        val parts = payload.split(":")
        if (parts.size != 3 || parts[0] != VERSION_PREFIX) return null
        val iv = Base64.decode(parts[1], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
        if (iv.size != IV_BYTES) return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(alias), GCMParameterSpec(TAG_BITS, iv))
        cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
    }.getOrNull()

    private fun secretKey(alias: String): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .build()
        )
        return generator.generateKey()
    }
}
