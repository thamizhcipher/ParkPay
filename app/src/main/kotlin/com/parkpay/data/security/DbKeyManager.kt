package com.parkpay.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages the SQLCipher database passphrase using hardware-backed Android Keystore.
 *
 * Notice `setUserAuthenticationRequired(false)`: this keeps the AES key usable by
 * background SMS receivers even while the phone screen is locked, while keeping the
 * database encrypted at rest against filesystem extraction or backups. UI access
 * can still be separately gated by BiometricPrompt in MainActivity.
 */
@Singleton
class DbKeyManager @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Synchronized
    fun getOrCreateDatabaseKey(): ByteArray {
        val existingCipher = prefs.getString(KEY_WRAPPED_DB, null)
        val existingIv = prefs.getString(KEY_WRAPPED_IV, null)

        if (existingCipher != null && existingIv != null) {
            return unwrapKey(
                iv = Base64.decode(existingIv, Base64.NO_WRAP),
                ciphertext = Base64.decode(existingCipher, Base64.NO_WRAP)
            )
        }

        val rawPassphrase = ByteArray(DB_KEY_BYTES).also { SecureRandom().nextBytes(it) }
        val (iv, wrapped) = wrapKey(rawPassphrase)
        prefs.edit {
            putString(KEY_WRAPPED_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
            putString(KEY_WRAPPED_DB, Base64.encodeToString(wrapped, Base64.NO_WRAP))
        }
        return rawPassphrase
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false)
            .build()

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    private fun wrapKey(rawKey: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        return cipher.iv to cipher.doFinal(rawKey)
    }

    private fun unwrapKey(iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        val spec = GCMParameterSpec(GCM_TAG_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), spec)
        return cipher.doFinal(ciphertext)
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val MASTER_KEY_ALIAS = "parkpay_db_master_v1"
        const val AES_GCM_TRANSFORM = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val DB_KEY_BYTES = 32
        const val PREFS_NAME = "parkpay_keystore_meta"
        const val KEY_WRAPPED_DB = "wrapped_db_key"
        const val KEY_WRAPPED_IV = "wrapped_db_iv"
    }
}
