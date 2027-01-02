package com.frmewtwo.bloom.discord

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class OAuthTokenBundle(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
)

/**
 * Hardware-backed Android Keystore AES-256-GCM encrypted token storage.
 * Zero plaintext tokens ever touch DataStore, logs, or SharedPreferences.
 * Zero extra third-party dependencies.
 */
class EncryptedTokenStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(bundle: OAuthTokenBundle) {
        if (bundle.accessToken.isBlank()) {
            clear()
            return
        }
        val key = getOrCreateKey()
        prefs.edit()
            .putString(KEY_ACCESS, encrypt(key, bundle.accessToken))
            .putString(KEY_REFRESH, if (bundle.refreshToken.isNotBlank()) encrypt(key, bundle.refreshToken) else "")
            .putLong(KEY_EXPIRES_AT, bundle.expiresAtEpochSec)
            .apply()
    }

    fun load(): OAuthTokenBundle? {
        val encAccess = prefs.getString(KEY_ACCESS, null)?.takeIf { it.isNotBlank() } ?: return null
        val key = getOrCreateKey()
        val access = decrypt(key, encAccess)?.takeIf { it.isNotBlank() } ?: return null
        val encRefresh = prefs.getString(KEY_REFRESH, "").orEmpty()
        val refresh = if (encRefresh.isNotBlank()) decrypt(key, encRefresh).orEmpty() else ""
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        return OAuthTokenBundle(access, refresh, expiresAt)
    }

    fun hasToken(): Boolean = !prefs.getString(KEY_ACCESS, null).isNullOrBlank()

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun encrypt(key: SecretKey, plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(1 + iv.size + ct.size)
        packed[0] = iv.size.toByte()
        System.arraycopy(iv, 0, packed, 1, iv.size)
        System.arraycopy(ct, 0, packed, 1 + iv.size, ct.size)
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    private fun decrypt(key: SecretKey, encoded: String): String? = runCatching {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        if (packed.size < 2) return null
        val ivLen = packed[0].toInt() and 0xFF
        if (ivLen <= 0 || 1 + ivLen >= packed.size) return null
        val iv = packed.copyOfRange(1, 1 + ivLen)
        val ct = packed.copyOfRange(1 + ivLen, packed.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()

    companion object {
        private const val PREFS_NAME = "bloom_secure_tokens"
        private const val KEY_ALIAS = "bloom_discord_oauth_aes_key"
        private const val KEY_ACCESS = "access_enc"
        private const val KEY_REFRESH = "refresh_enc"
        private const val KEY_EXPIRES_AT = "expires_at_sec"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}
