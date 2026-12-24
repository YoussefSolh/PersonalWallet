package com.youssefsolh.personalwallet.data.backup.lock

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.util.LOCKED_BACKUP_MARK
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The form of a locked backup. docs/BACKUP_FORMAT.md describes it byte by byte, for tools of others too.
 *
 * What the backup holds is encrypted with a random key, in pieces, so that a large one needs little memory. That key is
 * in the [Header], encrypted with another one that is made from the password. So the app can lock a backup without
 * asking for the password, and to open one it takes the file and the password and nothing else.
 *
 * People keep such files for years. So nothing here may ever change without a new [VERSION], and the app goes on
 * reading every version there was.
 */
object LockedCopy {
    const val MIME_TYPE = "application/octet-stream"

    /** Unlike .json it promises no program that it could open the file. */
    const val EXTENSION = "backup"

    private val MARK = LOCKED_BACKUP_MARK.toByteArray(Charsets.US_ASCII)
    private const val VERSION: Byte = 1

    /**
     * How many rounds it takes to make a key from a password. OWASP asks for 210,000 to 220,000 with SHA-512. This is a
     * little more: one to one and a half seconds on the emulators of the tests, but ten times that on the slowest phones.
     * It can be raised at any time, because each file has its number.
     */
    const val ROUNDS = 250_000

    /**
     * Eight times as many is room for some years. A file that asks for more was not made by this app and would keep the
     * phone busy for minutes. An app that needs more has to call that another version.
     */
    private const val MAX_ROUNDS = 2_000_000

    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BYTES = 16
    private const val WRAPPED_KEY_BYTES = IV_BYTES + PasswordKey.KEY_BYTES + TAG_BYTES

    private val VERSION_AT = MARK.size
    private val ROUNDS_AT = VERSION_AT + 1
    private val SALT_AT = ROUNDS_AT + Int.SIZE_BYTES
    private val WRAPPED_KEY_AT = SALT_AT + SALT_BYTES
    private val HEADER_BYTES = WRAPPED_KEY_AT + WRAPPED_KEY_BYTES

    /** Encrypted. The last piece can be shorter. */
    private const val PIECE_BYTES = 64 * 1024

    /** Whether the stream starts like a locked backup. Leaves it where it was. */
    fun isLocked(stream: BufferedInputStream): Boolean {
        stream.mark(MARK.size)
        val beginning = stream.readUpTo(MARK.size)
        stream.reset()
        return beginning.contentEquals(MARK)
    }

    /** Writes [header], and then encrypts what is written, for a [key] that the header holds. */
    fun seal(out: OutputStream, header: Header, key: ByteArray): OutputStream {
        out.write(header.bytes)
        return pieces(key).newEncryptingStream(out, header.bytes)
    }

    /** Decrypts what comes after [header]. Reading fails with a [DamagedCopyException] where the file is not as it was. */
    fun open(stream: InputStream, header: Header, key: ByteArray): InputStream = Content(stream, header, key)

    /**
     * AES-256-GCM in pieces. Each has its number and whether it is the last one mixed into its encryption, so that none
     * can be left out, moved or added. This is Google's Tink; the hashing makes a key of its own for each file.
     */
    private fun pieces(key: ByteArray) = AesGcmHkdfStreaming(key, "HmacSha256", PasswordKey.KEY_BYTES, PIECE_BYTES, 0)

    /** What stands in front of the content. It is the same in all backups that are locked with one password. */
    class Header private constructor(internal val bytes: ByteArray) {
        val rounds: Int get() = ByteBuffer.wrap(bytes).getInt(ROUNDS_AT)
        private val salt: ByteArray get() = bytes.copyOfRange(SALT_AT, WRAPPED_KEY_AT)

        /** The key of the content, or null when the password is wrong or the header damaged. Nobody can tell which. */
        fun keyFor(password: CharArray): ByteArray? {
            if (PasswordKey.bytesOf(password).isEmpty()) return null
            return try {
                cipher(Cipher.DECRYPT_MODE, password).doFinal(bytes, WRAPPED_KEY_AT + IV_BYTES, PasswordKey.KEY_BYTES + TAG_BYTES)
            } catch (e: GeneralSecurityException) {
                null
            }
        }

        private fun cipher(mode: Int, password: CharArray): Cipher {
            val key = PasswordKey.derive(password, salt, rounds)
            return Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, bytes, WRAPPED_KEY_AT, IV_BYTES))
                updateAAD(bytes, 0, WRAPPED_KEY_AT)
            }
        }

        override fun equals(other: Any?): Boolean = other is Header && bytes.contentEquals(other.bytes)
        override fun hashCode(): Int = bytes.contentHashCode()

        companion object {
            val SIZE: Int get() = HEADER_BYTES

            /** For a [password] that is used from now on, and a new random [key]. */
            fun create(password: CharArray, key: ByteArray, rounds: Int = ROUNDS): Header {
                val random = SecureRandom()
                val bytes = ByteBuffer.allocate(HEADER_BYTES)
                    .put(MARK)
                    .put(VERSION)
                    .putInt(rounds)
                    .put(ByteArray(SALT_BYTES).also(random::nextBytes))
                    .put(ByteArray(IV_BYTES).also(random::nextBytes))
                    .array()
                Header(bytes).cipher(Cipher.ENCRYPT_MODE, password).doFinal(key, 0, key.size, bytes, WRAPPED_KEY_AT + IV_BYTES)
                return Header(bytes)
            }

            /**
             * Reads the header at the beginning of [stream] and leaves the stream behind it. Everything it says is
             * looked at before anything is done with it, because a file can come from anywhere.
             */
            fun read(stream: InputStream): Header {
                val bytes = stream.readUpTo(HEADER_BYTES)
                if (!bytes.copyOf(MARK.size).contentEquals(MARK)) {
                    throw DomainException(DomainError.NOT_A_BACKUP_FILE, "Not a locked backup")
                }
                if (bytes.size > VERSION_AT && bytes[VERSION_AT] > VERSION) {
                    throw DomainException(DomainError.BACKUP_FROM_NEWER_VERSION, "A newer version of the app has locked this backup")
                }
                if (bytes.size < HEADER_BYTES || bytes[VERSION_AT] != VERSION) throw DamagedCopyException()
                return Header(bytes).also { if (it.rounds !in 1..MAX_ROUNDS) throw DamagedCopyException() }
            }
        }
    }

    /** Damage is told apart from trouble with reading the file, which may pass. */
    private class Content(stream: InputStream, header: Header, key: ByteArray) : InputStream() {
        private var trouble: IOException? = null
        private val decrypted = pieces(key).newDecryptingStream(Source(stream), header.bytes)

        override fun read(): Int = checked { decrypted.read() }
        override fun read(target: ByteArray, offset: Int, length: Int): Int = checked { decrypted.read(target, offset, length) }
        override fun available(): Int = decrypted.available()
        override fun close() = decrypted.close()

        private inline fun checked(read: () -> Int): Int = try {
            read()
        } catch (e: IOException) {
            // The library's own error says what it found where. It is left out, as for a wrong password
            throw trouble ?: DamagedCopyException()
        }

        private inner class Source(stream: InputStream) : FilterInputStream(stream) {
            override fun read(): Int = noting { super.read() }
            override fun read(target: ByteArray, offset: Int, length: Int): Int = noting { super.read(target, offset, length) }

            private inline fun noting(read: () -> Int): Int = try {
                read()
            } catch (e: IOException) {
                trouble = e
                throw e
            }
        }
    }
}

/** The next [count] bytes, or fewer when the stream ends before. */
private fun InputStream.readUpTo(count: Int): ByteArray {
    val bytes = ByteArray(count)
    var length = 0
    while (length < count) {
        val more = read(bytes, length, count - length)
        if (more < 0) break
        length += more
    }
    return bytes.copyOf(length)
}
