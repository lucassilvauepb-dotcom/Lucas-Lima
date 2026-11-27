package com.cinelume.iptv.data.local

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts sensitive IPTV credentials at rest using Android Keystore (AES-256-GCM).
 * Falls back safely in headless JVM test environments where AndroidKeyStore is unavailable.
 */
object CredentialVault {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "CineLumeIptvSecretKey_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PREFIX_ENCRYPTED = "enc_v1:"
    private const val GCM_TAG_BITS = 128
    private const val IV_SIZE_BYTES = 12

    fun isEncrypted(storedValue: String): Boolean = storedValue.startsWith(PREFIX_ENCRYPTED)

    fun encrypt(plainText: String): String {
        if (plainText.isEmpty() || plainText.startsWith(PREFIX_ENCRYPTED)) return plainText
        return runCatching {
            val secretKey = getOrCreateKey() ?: return@runCatching plainText
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + cipherBytes.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
            PREFIX_ENCRYPTED + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrDefault(plainText)
    }

    /**
     * Decrypts a stored credential, returning null if an encrypted value could not be decrypted
     * so callers can distinguish keystore errors from legitimately empty values.
     */
    fun decryptOrNull(storedValue: String): String? {
        if (storedValue.isEmpty() || !storedValue.startsWith(PREFIX_ENCRYPTED)) return storedValue
        return runCatching {
            val secretKey = getOrCreateKey() ?: return@runCatching null
            val encoded = storedValue.removePrefix(PREFIX_ENCRYPTED)
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= IV_SIZE_BYTES) return@runCatching null
            val iv = combined.copyOfRange(0, IV_SIZE_BYTES)
            val cipherBytes = combined.copyOfRange(IV_SIZE_BYTES, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
    }

    fun decrypt(storedValue: String): String = decryptOrNull(storedValue).orEmpty()

    private val keyLock = Any()

    private fun getOrCreateKey(): SecretKey? = synchronized(keyLock) {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return@synchronized existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return@synchronized keyGenerator.generateKey()
    }
}
