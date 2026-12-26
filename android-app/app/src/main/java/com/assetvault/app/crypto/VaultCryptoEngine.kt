package com.assetvault.app.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedPayload(
    val ciphertextB64: String,
    val ivB64: String
)

/**
 * Zero-Knowledge Client-Side E2EE Engine (AES-256-GCM + PBKDF2WithHmacSHA256).
 * Plaintext never leaves the device — Cloudflare D1 only stores ciphertext + IV.
 */
class VaultCryptoEngine(private val context: Context) {

    companion object {
        private const val PREFS_NAME = "assetvault_crypto_prefs"
        private const val KEY_SALT_B64 = "kdf_salt_b64"
        private const val KEY_VERIFIER_B64 = "kdf_verifier_b64"
        private const val KEY_WRAPPED_MASTER = "wrapped_master_key_b64"
        private const val KEY_WRAPPED_IV = "wrapped_master_iv_b64"
        private const val KEYSTORE_ALIAS = "AssetVaultHardwareWrapKey_v1"
        const val KDF_ITERATIONS = 120_000
        private const val AES_KEY_BITS = 256
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()

    @Volatile
    private var activeMasterKey: SecretKey? = null

    fun isVaultInitialized(): Boolean = prefs.getString(KEY_SALT_B64, null) != null

    fun isUnlocked(): Boolean = activeMasterKey != null

    fun getSaltB64(): String? = prefs.getString(KEY_SALT_B64, null)

    fun getVerifierB64(): String? = prefs.getString(KEY_VERIFIER_B64, null)

    /**
     * Initialize a brand-new Zero-Knowledge vault with a user Master Passphrase.
     */
    fun initializeNewVault(passphrase: String): Pair<String, String> {
        require(passphrase.length >= 6) { "รหัสผ่านหลักต้องมีอย่างน้อย 6 ตัวอักษร" }
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val key = deriveKey(passphrase, salt, KDF_ITERATIONS)
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val verifierB64 = computeVerifier(key)

        prefs.edit()
            .putString(KEY_SALT_B64, saltB64)
            .putString(KEY_VERIFIER_B64, verifierB64)
            .apply()

        activeMasterKey = key
        saveWrappedMasterKey(key)
        return Pair(saltB64, verifierB64)
    }

    /**
     * Adopt vault metadata downloaded from Cloudflare on a new device and verify passphrase.
     */
    fun unlockWithRemoteMeta(
        passphrase: String,
        saltB64: String,
        expectedVerifierB64: String,
        iterations: Int = KDF_ITERATIONS
    ): Boolean {
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val key = deriveKey(passphrase, salt, iterations)
        val actualVerifier = computeVerifier(key)
        if (!MessageDigest.isEqual(actualVerifier.toByteArray(), expectedVerifierB64.toByteArray())) {
            return false
        }
        prefs.edit()
            .putString(KEY_SALT_B64, saltB64)
            .putString(KEY_VERIFIER_B64, expectedVerifierB64)
            .apply()
        activeMasterKey = key
        saveWrappedMasterKey(key)
        return true
    }

    /**
     * Unlock existing local vault with passphrase.
     */
    fun unlockWithPassphrase(passphrase: String): Boolean {
        val saltB64 = prefs.getString(KEY_SALT_B64, null) ?: return false
        val expectedVerifier = prefs.getString(KEY_VERIFIER_B64, null) ?: return false
        return unlockWithRemoteMeta(passphrase, saltB64, expectedVerifier, KDF_ITERATIONS)
    }

    /**
     * Try auto-unlocking from Android Hardware Keystore wrapped key (used after Biometric or app launch).
     */
    fun tryAutoUnlockFromKeystore(): Boolean {
        if (activeMasterKey != null) return true
        val wrappedB64 = prefs.getString(KEY_WRAPPED_MASTER, null) ?: return false
        val ivB64 = prefs.getString(KEY_WRAPPED_IV, null) ?: return false
        return try {
            val wrapKey = getOrCreateHardwareWrapKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrapKey, GCMParameterSpec(GCM_TAG_BITS, Base64.decode(ivB64, Base64.NO_WRAP)))
            val rawKey = cipher.doFinal(Base64.decode(wrappedB64, Base64.NO_WRAP))
            activeMasterKey = SecretKeySpec(rawKey, "AES")
            true
        } catch (_: Exception) {
            false
        }
    }

    fun lockMemory() {
        activeMasterKey = null
    }

    fun encryptString(plaintext: String): EncryptedPayload {
        return encryptBytes(plaintext.toByteArray(Charsets.UTF_8))
    }

    fun decryptString(ciphertextB64: String, ivB64: String): String {
        return String(decryptBytes(ciphertextB64, ivB64), Charsets.UTF_8)
    }

    fun encryptBytes(plainBytes: ByteArray): EncryptedPayload {
        val key = activeMasterKey ?: error("Vault is locked")
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plainBytes)
        return EncryptedPayload(
            ciphertextB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP),
            ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        )
    }

    fun decryptBytes(ciphertextB64: String, ivB64: String): ByteArray {
        val key = activeMasterKey ?: error("Vault is locked")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(Base64.decode(ciphertextB64, Base64.NO_WRAP))
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, AES_KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun computeVerifier(key: SecretKey): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(key.encoded)
        md.update("assetvault-e2ee-verifier-v1".toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(md.digest(), Base64.NO_WRAP)
    }

    private fun saveWrappedMasterKey(masterKey: SecretKey) {
        try {
            val wrapKey = getOrCreateHardwareWrapKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, wrapKey)
            val wrapped = cipher.doFinal(masterKey.encoded)
            prefs.edit()
                .putString(KEY_WRAPPED_MASTER, Base64.encodeToString(wrapped, Base64.NO_WRAP))
                .putString(KEY_WRAPPED_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .apply()
        } catch (_: Exception) {
            // Fallback: keep in-memory only if keystore unavailable
        }
    }

    private fun getOrCreateHardwareWrapKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return it }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }
}
