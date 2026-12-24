package com.youssefsolh.personalwallet.data.backup.lock

import java.io.ByteArrayOutputStream
import java.security.SecureRandom

/**
 * Finds out whether this phone locks and opens backups like every other one. The encryption comes from its maker, and
 * a mistake in it would only show when somebody needs a backup on another phone. So this is asked before there is a
 * password. It takes some thousandths of a second.
 */
internal object LockCheck {
    /** With letters that are composed in another way than when the sample was locked, and with some that are not Latin. */
    private const val PASSWORD = "Sa\u0308mple \uD83D\uDC22 \u0643\u0644\u0645\u0629"
    private const val CONTENT = "This backup opens everywhere"

    /** Locked on a computer, with two rounds only. */
    private const val SAMPLE = """
        6c6f636b65642077616c6c6574206261636b75700100000002b11d9dec3889923fbf00b5093c9dac944624eb90b82f489465
        73806c8f399a59a0c8fe5d82d3861946102e87a6ed623c57b72c27164391095eaee42eea676bebfd00807cda004791341b80
        9a28d93489bb2ad8ddd1e54295e1467d7ae56ce244a36d79b0d773e37b30e95ad83d5c64e19726009cf87eb8942a4c7c4d16
        84f69eeefffd0b597b3a24d81d468e5634b5b5ec0ab51397b88178e394e0b7446e16a2
    """

    /** Fails when something is wrong here. */
    fun run() {
        val sample = SAMPLE.filterNot(Char::isWhitespace).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        check(contentOf(sample) == CONTENT) { "This phone does not open a backup from elsewhere" }

        val key = ByteArray(PasswordKey.KEY_BYTES).also { SecureRandom().nextBytes(it) }
        val header = LockedCopy.Header.create(PASSWORD.toCharArray(), key, rounds = 2)
        val file = ByteArrayOutputStream()
        LockedCopy.seal(file, header, key).use { it.write(CONTENT.toByteArray()) }
        check(contentOf(file.toByteArray()) == CONTENT) { "This phone does not open its own backup" }
    }

    private fun contentOf(file: ByteArray): String? {
        val stream = file.inputStream()
        val header = LockedCopy.Header.read(stream)
        val key = header.keyFor(PASSWORD.toCharArray()) ?: return null
        return LockedCopy.open(stream, header, key).use { String(it.readBytes()) }
    }
}
