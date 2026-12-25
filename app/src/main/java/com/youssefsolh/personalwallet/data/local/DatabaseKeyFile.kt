package com.youssefsolh.personalwallet.data.local

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** What the key of the database needs from the Android Keystore. Tests have a stand-in for it. */
interface KeyVault {
    /**
     * The key called [alias], or null when the Keystore says that it has none. Any other trouble is thrown.
     *
     * Up to Android 11 the Keystore also says "none" when it can't be reached. So null only means that the key can't be
     * read now. It is never a reason to make a key of the same name, which would destroy the old one.
     */
    fun find(alias: String): SecretKey?

    /** Makes a key. [alias] must never have been used before. */
    fun create(alias: String)

    fun delete(alias: String)
}

object AndroidKeyVault : KeyVault {
    private const val PROVIDER = "AndroidKeyStore"

    // Not containsAlias(), which answers every kind of error with "no"
    override fun find(alias: String): SecretKey? = keystore().getKey(alias, null) as SecretKey?

    /** The key works without the user, because the widget and the backups need the database while the phone is locked. */
    override fun create(alias: String) {
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }

    override fun delete(alias: String) = keystore().deleteEntry(alias)

    private fun keystore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
}

/**
 * Keeps the secret of the database in one file, encrypted with a key that never leaves the Android Keystore.
 *
 * The file holds a version byte, the id of the Keystore key, the IV, and the secret encrypted with AES-256-GCM. Every
 * file gets a Keystore key of its own, so writing one can never cost another file its key.
 */
class DatabaseKeyFile(private val file: File, private val vault: KeyVault) {

    fun read(): ByteArray = read(file)

    /** Keeps [secret] in a new file, which only appears once it is complete and has been read back. */
    fun write(secret: ByteArray) {
        check(!file.exists()) { "${file.name} would be replaced" }
        replace(secret)
    }

    /**
     * Keeps [secret] in place of the one that the file holds now. The file changes in one step, once the new one is
     * complete and has been read back. The Keystore key of the old one stays, in case the phone loses power right then.
     */
    fun replace(secret: ByteArray) {
        val id = ByteArray(ID_BYTES).also { SecureRandom().nextBytes(it) }
        try {
            vault.create(alias(id))
            file.replaceSafely(encrypt(id, secret)) { unfinished ->
                if (!read(unfinished).contentEquals(secret)) throw IOException("${file.name} was not written correctly")
            }
        } catch (e: Exception) {
            // Made a moment ago, and no file needs it
            runCatching { vault.delete(alias(id)) }.onFailure { Log.w("DatabaseKeyFile", "A useless key stays", it) }
            throw DatabaseKeyException("Could not write ${file.name}", e)
        }
    }

    private fun encrypt(id: ByteArray, secret: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // The Keystore chooses the IV
        cipher.init(Cipher.ENCRYPT_MODE, vault.find(alias(id)))
        check(cipher.iv.size == IV_BYTES) { "Unexpected IV size: ${cipher.iv.size}" }
        return byteArrayOf(VERSION) + id + cipher.iv + cipher.doFinal(secret)
    }

    private fun read(from: File): ByteArray = try {
        val content = from.readBytes()
        if (content.size <= SECRET_START + TAG_BITS / 8 || content[0] != VERSION) {
            throw DatabaseKeyException("${from.name} is damaged", mayPass = false)
        }
        val key = vault.find(alias(content.copyOfRange(ID_START, IV_START)))
            ?: throw DatabaseKeyException("The Keystore shows no key for ${from.name}")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, content, IV_START, IV_BYTES))
        cipher.doFinal(content, SECRET_START, content.size - SECRET_START)
    } catch (e: DatabaseKeyException) {
        throw e
    } catch (e: Exception) {
        throw DatabaseKeyException("Could not read ${from.name}", e)
    }

    private fun alias(id: ByteArray) = ALIAS_PREFIX + id.toHex()

    private companion object {
        const val ALIAS_PREFIX = "database_key_"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val VERSION: Byte = 1
        const val ID_BYTES = 16
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val ID_START = 1
        const val IV_START = ID_START + ID_BYTES
        const val SECRET_START = IV_START + IV_BYTES
    }
}

/** Two hex digits for each byte, in every language of the phone the same ones. */
internal fun ByteArray.toHex(): String =
    joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

/**
 * Writes the file so that nobody ever sees it half written, whatever happens meanwhile: [content] goes to a temporary
 * file, which takes the place of this one at the end. [verify] can still refuse it.
 */
internal fun File.replaceSafely(content: ByteArray, verify: (File) -> Unit = {}) {
    val unfinished = File("$path.new")
    try {
        FileOutputStream(unfinished).use {
            it.write(content)
            it.fd.sync()
        }
        verify(unfinished)
        if (!unfinished.renameTo(this)) throw IOException("Could not rename ${unfinished.name}")
    } catch (e: Exception) {
        unfinished.delete()
        throw e
    }
    parentFile?.syncNames()
}

/** Makes sure that the files in this folder keep their new names if the phone loses power now. */
internal fun File.syncNames() {
    runCatching {
        val folder = Os.open(path, OsConstants.O_RDONLY, 0)
        try {
            Os.fsync(folder)
        } finally {
            Os.close(folder)
        }
    }.onFailure { Log.w("DatabaseKeyFile", "Fixing the names of the files failed", it) }
}
