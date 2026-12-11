package com.example.nickbar

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A sessão fica fora do backup e é cifrada com uma chave do Android Keystore. */
internal class RankingSessionVault(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "ranking-session-discord"))
    private val alias = "nickbar-ranking-discord"
    private val ivLength = 12

    fun load(): JSONObject? = try {
        if (!file.baseFile.exists()) null else {
            val bytes = file.openRead().use { it.readLimited(8192) }
            require(bytes.size > ivLength)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, ivLength)))
            val data = JSONObject(cipher.doFinal(bytes, ivLength, bytes.size - ivLength).toString(Charsets.UTF_8))
            data.takeIf { it.optString("refresh").isNotBlank() }
        }
    } catch (_: Exception) {
        clear()
        null
    }

    fun save(data: JSONObject) {
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            require(cipher.iv.size == ivLength)
            val encrypted = cipher.doFinal(data.toString().toByteArray(Charsets.UTF_8))
            val output = file.startWrite()
            try {
                output.write(cipher.iv)
                output.write(encrypted)
                file.finishWrite(output)
            } catch (error: Exception) {
                file.failWrite(output)
                throw error
            }
        } catch (_: Exception) {
            // Mantém a sessão em memória, sem regravar um token antigo no próximo início.
            clear()
        }
    }

    fun clear() {
        file.delete()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
    }
}
