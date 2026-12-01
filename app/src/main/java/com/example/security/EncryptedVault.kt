package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface VaultCipher {
    fun encrypt(plaintext: String): String
    fun decrypt(ciphertext: String): String
}

class AndroidKeystoreVaultCipher(
    private val keyAlias: String = "nexa_studio_vault_aes256"
) : VaultCipher {

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    override fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val buffer = ByteBuffer.allocate(4 + iv.size + encrypted.size)
        buffer.putInt(iv.size)
        buffer.put(iv)
        buffer.put(encrypted)
        return Base64.encodeToString(buffer.array(), Base64.NO_WRAP)
    }

    override fun decrypt(ciphertext: String): String {
        val bytes = Base64.decode(ciphertext, Base64.NO_WRAP)
        val buffer = ByteBuffer.wrap(bytes)
        val ivSize = buffer.int
        require(ivSize in 12..16) { "Invalid GCM IV length" }
        val iv = ByteArray(ivSize)
        buffer.get(iv)
        val encrypted = ByteArray(buffer.remaining())
        buffer.get(encrypted)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }
}

class EncryptedVault(
    context: Context,
    private val cipher: VaultCipher = AndroidKeystoreVaultCipher()
) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "nexa_encrypted_vault",
        Context.MODE_PRIVATE
    )

    fun putSecret(key: String, value: String) {
        if (value.isBlank()) {
            removeSecret(key)
            return
        }
        val encrypted = runCatching { cipher.encrypt(value) }.getOrNull() ?: return
        prefs.edit().putString(key, encrypted).apply()
    }

    fun getSecret(key: String): String? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching { cipher.decrypt(raw) }.getOrNull()
    }

    fun hasSecret(key: String): Boolean = prefs.contains(key)

    fun removeSecret(key: String) {
        prefs.edit().remove(key).apply()
    }

    fun listConfiguredKeys(): Set<String> = prefs.all.keys.toSet()

    companion object {
        const val KEY_AI_CUSTOM_API_KEY = "ai_custom_api_key"
        const val KEY_GITHUB_PAT = "github_pat"
        const val KEY_PHP_RUNNER_TOKEN = "php_runner_token"
        const val KEY_FTP_PASSWORD = "ftp_password"
        const val KEY_CLOUD_BUILD_TOKEN = "cloud_build_token"

        fun dbPasswordKey(connectionId: String) = "db_pass_$connectionId"
        fun keystorePasswordKey(keyId: String) = "ks_store_pass_$keyId"
        fun keyAliasPasswordKey(keyId: String) = "ks_alias_pass_$keyId"
    }
}
