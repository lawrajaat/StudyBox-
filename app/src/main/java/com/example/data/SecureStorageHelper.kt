package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Transparent local AES-256-GCM encryption helper backed by AndroidKeyStore (no user setup).
 * Used for encrypting sensitive local exports/audit snapshots at rest when desired, falling back
 * gracefully inside non-Keystore JVM unit/Robolectric environments.
 */
object SecureStorageHelper {
    private const val KEYSTORE_ALIAS = "ai_super_learning_local_aes_key"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun getOrCreateKey(): SecretKey? {
        return runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null) return@runCatching existing

            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            generator.init(spec)
            generator.generateKey()
        }.getOrNull()
    }

    fun encryptString(plainText: String): String {
        val key = getOrCreateKey() ?: return plainText
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + cipherBytes.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
            "ENCv1:${Base64.encodeToString(combined, Base64.NO_WRAP)}"
        }.getOrDefault(plainText)
    }

    fun decryptString(stored: String): String {
        if (!stored.startsWith("ENCv1:")) return stored
        val key = getOrCreateKey() ?: return stored
        return runCatching {
            val payload = Base64.decode(stored.removePrefix("ENCv1:"), Base64.NO_WRAP)
            if (payload.size <= 12) return@runCatching stored
            val iv = payload.copyOfRange(0, 12)
            val cipherBytes = payload.copyOfRange(12, payload.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrDefault(stored)
    }

    /**
     * Generates a device-local anonymous workspace identifier stored securely in private prefs
     * without requiring user login or signup.
     */
    fun getOrCreateAnonymousDeviceSessionId(context: Context): String {
        val prefs = context.getSharedPreferences("ai_super_learning_session", Context.MODE_PRIVATE)
        val existing = prefs.getString("anon_session_id", null)
        if (!existing.isNullOrBlank()) return existing
        val created = "device_${java.util.UUID.randomUUID().toString().replace("-", "").take(16)}"
        prefs.edit().putString("anon_session_id", created).apply()
        return created
    }
}
