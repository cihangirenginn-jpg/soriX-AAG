package com.nxg.openclawproot.assistant

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps the Gemini key encrypted with a key that never leaves the phone's Keystore. */
object SecretStore {
    private const val ALIAS = "assistant_secret"
    private const val PREFS = "assistant_secrets"
    private const val GEMINI = "gemini"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    fun hasGeminiKey(context: Context) = prefs(context).contains(GEMINI)

    /** A blank value removes the stored key. */
    fun setGeminiKey(context: Context, value: String) {
        if (value.isBlank()) { prefs(context).edit().remove(GEMINI).apply(); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = cipher.iv + cipher.doFinal(value.trim().toByteArray())
        prefs(context).edit().putString(GEMINI, Base64.getEncoder().encodeToString(data)).apply()
    }

    fun geminiKey(context: Context): String? = try {
        prefs(context).getString(GEMINI, null)?.let {
            val data = Base64.getDecoder().decode(it)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
            // Pasting can add spaces or invisible characters, which a key never contains.
            String(cipher.doFinal(data, 12, data.size - 12)).filter { it in '!'..'~' }
        }
    } catch (_: Exception) {
        null // Keystore was reset. The user has to enter the key again.
    }
}
