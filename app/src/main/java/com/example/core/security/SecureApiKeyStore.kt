package com.example.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.core.ai.AiProvider
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Decrypted key entry used internally by AI clients for multi-key quota rotation.
 */
data class StoredApiKeyEntry(
    val id: String,
    val provider: AiProvider,
    val label: String,
    val token: String,
    val createdAtMs: Long
)

/**
 * Safe, non-sensitive summary exposed to Settings & Chat UI (never contains raw tokens).
 */
data class ApiKeySummary(
    val id: String,
    val provider: AiProvider,
    val label: String,
    val maskedPreview: String,
    val indexInProvider: Int
)

/**
 * Encrypts unlimited user API keys across Gemini, ChatGPT (OpenAI), and Claude (Anthropic)
 * on-device using Android Keystore AES-256-GCM.
 *
 * Automatically migrates any legacy single Gemini key into the encrypted multi-key vault
 * on first read, never logs tokens, and never stores credentials in plaintext.
 */
class SecureApiKeyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun getAllKeys(): List<StoredApiKeyEntry> {
        migrateLegacyIfNeeded()
        val cipherB64 = prefs.getString(VAULT_CIPHERTEXT, null) ?: return emptyList()
        val ivB64 = prefs.getString(VAULT_IV, null) ?: return emptyList()
        val jsonStr = runCatching { decrypt(cipherB64, ivB64) }.getOrNull().orEmpty()
        if (jsonStr.isBlank()) return emptyList()
        return parseVaultJson(jsonStr)
    }

    @Synchronized
    fun getKeysFor(provider: AiProvider): List<StoredApiKeyEntry> =
        getAllKeys().filter { it.provider == provider }

    @Synchronized
    fun getConfiguredProviders(): Set<AiProvider> =
        getAllKeys().mapTo(LinkedHashSet()) { it.provider }

    @Synchronized
    fun getKeySummaries(): List<ApiKeySummary> {
        val all = getAllKeys()
        val counterByProvider = mutableMapOf<AiProvider, Int>()
        return all.map { entry ->
            val idx = (counterByProvider[entry.provider] ?: 0) + 1
            counterByProvider[entry.provider] = idx
            ApiKeySummary(
                id = entry.id,
                provider = entry.provider,
                label = entry.label.ifBlank { "${entry.provider.displayName} Key #$idx" },
                maskedPreview = maskToken(entry.token),
                indexInProvider = idx
            )
        }
    }

    /**
     * Adds a new API key to the encrypted vault (unlimited keys per provider).
     * Returns true if added, or false if blank or an exact duplicate already exists for that provider.
     */
    @Synchronized
    fun addKey(
        provider: AiProvider,
        rawToken: String,
        customLabel: String = ""
    ): Boolean {
        val trimmed = rawToken.trim()
        if (trimmed.isEmpty()) return false
        val current = getAllKeys().toMutableList()
        if (current.any { it.provider == provider && it.token == trimmed }) {
            return false
        }
        val nextIndex = current.count { it.provider == provider } + 1
        val label = customLabel.trim().ifBlank { "${provider.displayName} Key #$nextIndex" }
        current += StoredApiKeyEntry(
            id = UUID.randomUUID().toString(),
            provider = provider,
            label = label,
            token = trimmed,
            createdAtMs = System.currentTimeMillis()
        )
        persistVault(current)
        return true
    }

    @Synchronized
    fun removeKey(keyId: String) {
        val updated = getAllKeys().filterNot { it.id == keyId }
        persistVault(updated)
    }

    /**
     * Moves the specified API key to the primary (#1) position within its provider's rotation queue.
     */
    @Synchronized
    fun promoteKeyToPrimary(keyId: String) {
        val all = getAllKeys()
        val target = all.firstOrNull { it.id == keyId } ?: return
        val reordered = buildList {
            var insertedTarget = false
            all.forEach { entry ->
                if (entry.provider == target.provider) {
                    if (!insertedTarget) {
                        add(target)
                        insertedTarget = true
                    }
                    if (entry.id != target.id) {
                        add(entry)
                    }
                } else {
                    add(entry)
                }
            }
        }
        persistVault(reordered)
    }

    @Synchronized
    fun clearProviderKeys(provider: AiProvider) {
        val updated = getAllKeys().filterNot { it.provider == provider }
        persistVault(updated)
    }

    @Synchronized
    fun clearAllKeys() {
        prefs.edit()
            .remove(VAULT_CIPHERTEXT)
            .remove(VAULT_IV)
            .remove(KEY_CIPHERTEXT)
            .remove(KEY_IV)
            .apply()
    }

    // --- Backwards-compatible helpers ---

    fun hasAnyApiKey(): Boolean = getAllKeys().isNotEmpty()

    fun hasApiKey(): Boolean = hasAnyApiKey()

    fun hasKeyFor(provider: AiProvider): Boolean = getKeysFor(provider).isNotEmpty()

    fun saveApiKey(rawToken: String) {
        val trimmed = rawToken.trim()
        if (trimmed.isEmpty()) {
            clearApiKey()
            return
        }
        val provider = AiProvider.detectFromKey(trimmed) ?: AiProvider.GEMINI
        addKey(provider, trimmed)
    }

    fun getApiKey(): String? =
        getKeysFor(AiProvider.GEMINI).firstOrNull()?.token ?: getAllKeys().firstOrNull()?.token

    fun getMaskedPreview(): String? = getApiKey()?.let(::maskToken)

    fun clearApiKey() {
        clearAllKeys()
    }

    private fun migrateLegacyIfNeeded() {
        if (prefs.contains(VAULT_CIPHERTEXT)) return
        val legacyCipher = prefs.getString(KEY_CIPHERTEXT, null) ?: return
        val legacyIv = prefs.getString(KEY_IV, null) ?: return
        val legacyToken = runCatching { decrypt(legacyCipher, legacyIv) }.getOrNull()?.trim()
        if (!legacyToken.isNullOrBlank()) {
            val provider = AiProvider.detectFromKey(legacyToken) ?: AiProvider.GEMINI
            val migrated = listOf(
                StoredApiKeyEntry(
                    id = UUID.randomUUID().toString(),
                    provider = provider,
                    label = "${provider.displayName} Key #1",
                    token = legacyToken,
                    createdAtMs = System.currentTimeMillis()
                )
            )
            persistVault(migrated)
        }
        prefs.edit()
            .remove(KEY_CIPHERTEXT)
            .remove(KEY_IV)
            .apply()
    }

    private fun persistVault(entries: List<StoredApiKeyEntry>) {
        if (entries.isEmpty()) {
            prefs.edit()
                .remove(VAULT_CIPHERTEXT)
                .remove(VAULT_IV)
                .apply()
            return
        }
        val arr = JSONArray()
        entries.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("provider", entry.provider.id)
                    put("label", entry.label)
                    put("token", entry.token)
                    put("createdAtMs", entry.createdAtMs)
                }
            )
        }
        val encrypted = encrypt(arr.toString())
        prefs.edit()
            .putString(VAULT_CIPHERTEXT, encrypted.first)
            .putString(VAULT_IV, encrypted.second)
            .apply()
    }

    private fun parseVaultJson(raw: String): List<StoredApiKeyEntry> {
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val token = obj.optString("token").trim()
                    if (token.isEmpty()) continue
                    add(
                        StoredApiKeyEntry(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            provider = AiProvider.fromId(obj.optString("provider")),
                            label = obj.optString("label"),
                            token = token,
                            createdAtMs = obj.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun maskToken(token: String): String {
        return if (token.length <= 10) {
            "••••••••"
        } else {
            "${token.take(5)}••••${token.takeLast(4)}"
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plaintext: String): Pair<String, String> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val cipherB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        return cipherB64 to ivB64
    }

    private fun decrypt(cipherB64: String, ivB64: String): String {
        val cipherBytes = Base64.decode(cipherB64, Base64.NO_WRAP)
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        val plainBytes = cipher.doFinal(cipherBytes)
        return String(plainBytes, Charsets.UTF_8)
    }

    companion object {
        private const val PREFS_NAME = "mscan_secure_ai_keys"
        private const val KEY_ALIAS = "mscan_ai_token_aes_key_v1"
        private const val KEY_CIPHERTEXT = "enc_api_key"
        private const val KEY_IV = "enc_api_iv"
        private const val VAULT_CIPHERTEXT = "enc_api_key_vault_v2"
        private const val VAULT_IV = "enc_api_key_vault_iv_v2"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
