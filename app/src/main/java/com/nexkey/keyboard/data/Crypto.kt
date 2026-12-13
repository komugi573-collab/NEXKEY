package com.nexkey.keyboard.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Конвертное шифрование: ключ данных AES-256 хранится только в зашифрованном виде,
 * а расшифровывается ключом Android Keystore, который нельзя извлечь из устройства.
 */
class Crypto(context: Context) {
    private val file = File(context.noBackupFilesDir, "data.key")
    private var cached: SecretKey? = null

    private fun master(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build()
        )
        return generator.generateKey()
    }

    @Synchronized
    private fun dataKey(): SecretKey {
        cached?.let { return it }
        val raw = if (file.exists()) {
            val bytes = file.readBytes()
            val c = Cipher.getInstance(MODE)
            c.init(Cipher.DECRYPT_MODE, master(), GCMParameterSpec(128, bytes, 0, 12))
            c.doFinal(bytes, 12, bytes.size - 12)
        } else {
            val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val c = Cipher.getInstance(MODE)
            c.init(Cipher.ENCRYPT_MODE, master())
            file.writeBytes(c.iv + c.doFinal(fresh))
            fresh
        }
        return SecretKeySpec(raw, "AES").also { cached = it }
    }

    fun encrypt(text: String): String {
        val c = Cipher.getInstance(MODE)
        c.init(Cipher.ENCRYPT_MODE, dataKey())
        return Base64.encodeToString(c.iv + c.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    /** null, если запись повреждена или ключ утрачен. */
    fun decrypt(data: String): String? = runCatching {
        val bytes = Base64.decode(data, Base64.NO_WRAP)
        val c = Cipher.getInstance(MODE)
        c.init(Cipher.DECRYPT_MODE, dataKey(), GCMParameterSpec(128, bytes, 0, 12))
        String(c.doFinal(bytes, 12, bytes.size - 12))
    }.getOrNull()

    @Synchronized
    fun destroy() {
        cached = null
        file.delete()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }

    private companion object {
        const val ALIAS = "nexkey_master"
        const val MODE = "AES/GCM/NoPadding"
    }
}
