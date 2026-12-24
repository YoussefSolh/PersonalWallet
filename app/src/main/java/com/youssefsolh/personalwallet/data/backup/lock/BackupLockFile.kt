package com.youssefsolh.personalwallet.data.backup.lock

import com.youssefsolh.personalwallet.data.local.KeyVault
import com.youssefsolh.personalwallet.data.local.replaceSafely
import com.youssefsolh.personalwallet.data.local.toHex
import com.youssefsolh.personalwallet.domain.error.DomainException
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * What the app keeps to lock new backups with: the header they begin with, and the key of their content. The key is
 * encrypted with another one that never leaves the Android Keystore; the password is in neither of them.
 *
 * The lock is on as long as this file is there, also when nothing in it can be read. So no fault of the Keystore or
 * of the settings can switch it off.
 *
 * The file holds a version byte, the id of the Keystore key, the header, the IV and the encrypted key.
 */
internal class BackupLockFile(private val file: File, private val vault: KeyVault) {

    class Lock(val header: LockedCopy.Header, val key: ByteArray)

    val exists: Boolean get() = file.exists()

    /** Takes the place of the lock there was. When this fails, that one stays. */
    fun write(lock: Lock) {
        val before = keystoreId()
        val id = ByteArray(ID_BYTES).also { SecureRandom().nextBytes(it) }
        try {
            vault.create(alias(id))
            file.replaceSafely(encrypt(id, lock)) { unfinished ->
                if (!read(unfinished).key.contentEquals(lock.key)) throw IOException("${file.name} was not written correctly")
            }
        } catch (e: Exception) {
            runCatching { vault.delete(alias(id)) }
            throw e
        }
        if (before != null) runCatching { vault.delete(alias(before)) }
    }

    /** Fails when the Keystore does not give the key, which may pass, or when the file is damaged. */
    fun read(): Lock = read(file)

    /** Needs no Keystore. Null when there is no lock or its file is damaged. */
    fun readHeader(): LockedCopy.Header? = try {
        if (exists) headerIn(contentOf(file)) else null
    } catch (e: IOException) {
        null
    } catch (e: DomainException) {
        null
    }

    fun delete() {
        val id = keystoreId()
        if (!file.delete() && file.exists()) throw IOException("${file.name} could not be deleted")
        if (id != null) runCatching { vault.delete(alias(id)) }
    }

    private fun encrypt(id: ByteArray, lock: Lock): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // The Keystore chooses the IV
        cipher.init(Cipher.ENCRYPT_MODE, vault.find(alias(id)))
        check(cipher.iv.size == IV_BYTES) { "Unexpected IV size: ${cipher.iv.size}" }
        // The header belongs to it: with a damaged one, no password would ever open the backups that begin with it
        val beginning = byteArrayOf(VERSION) + id + lock.header.bytes
        cipher.updateAAD(beginning)
        return beginning + cipher.iv + cipher.doFinal(lock.key)
    }

    private fun read(from: File): Lock {
        val content = contentOf(from)
        val key = vault.find(alias(idIn(content))) ?: throw GeneralSecurityException("The Keystore shows no key for ${file.name}")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, content, IV_AT, IV_BYTES))
        cipher.updateAAD(content, 0, IV_AT)
        return Lock(headerIn(content), cipher.doFinal(content, KEY_AT, content.size - KEY_AT))
    }

    private fun contentOf(from: File): ByteArray {
        val content = from.readBytes()
        if (content.size != SIZE || content[0] != VERSION) throw IOException("${file.name} is damaged")
        return content
    }

    private fun headerIn(content: ByteArray) = LockedCopy.Header.read(content.inputStream(HEADER_AT, IV_AT - HEADER_AT))

    private fun idIn(content: ByteArray) = content.copyOfRange(ID_AT, HEADER_AT)

    private fun keystoreId(): ByteArray? = runCatching { idIn(contentOf(file)) }.getOrNull()

    private fun alias(id: ByteArray) = ALIAS_PREFIX + id.toHex()

    private companion object {
        const val ALIAS_PREFIX = "backup_lock_"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val VERSION: Byte = 1
        const val ID_BYTES = 16
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val ID_AT = 1
        const val HEADER_AT = ID_AT + ID_BYTES
        val IV_AT = HEADER_AT + LockedCopy.Header.SIZE
        val KEY_AT = IV_AT + IV_BYTES
        val SIZE = KEY_AT + PasswordKey.KEY_BYTES + TAG_BITS / 8
    }
}
