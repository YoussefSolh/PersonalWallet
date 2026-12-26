package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.util.LOCKED_BACKUP_MARK
import java.nio.charset.Charset

/**
 * The alphabets of files without Unicode. Each stands for the character set that Windows, and
 * with it most banks, uses for the alphabet.
 */
enum class Alphabet(private val charsetName: String) {
    LATIN("windows-1252"),
    ARABIC("windows-1256"),
    CYRILLIC("windows-1251"),
    CHINESE("GB18030");

    internal val charset: Charset get() = Charset.forName(charsetName)
}

/** Turns the bytes of a file into text, whatever program has written it. */
object FileText {

    /** [alphabet] is what the user has chosen, or null to find it out. */
    fun decode(bytes: ByteArray, alphabet: Alphabet? = null): String {
        val text = lettersOf(bytes, alphabet)
        // OFX and QIF look like nothing that could be read as a table
        StatementFiles.toTable(text)?.let { return it }
        refuseOtherTexts(text)
        return text
    }

    private fun lettersOf(bytes: ByteArray, alphabet: Alphabet?): String {
        refuseOtherFiles(bytes)
        return when {
            alphabet != null -> String(bytes, alphabet.charset)
            bytes.startsWith(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            bytes.startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            bytes.startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            else -> String(bytes, utf16WithoutMark(bytes) ?: if (isUtf8(bytes)) Charsets.UTF_8 else guessAlphabet(bytes).charset)
        }
    }

    private fun refuseOtherFiles(bytes: ByteArray) {
        when {
            bytes.isEmpty() -> throw ImportException(ImportFailure.EMPTY)
            // The Excel of the last century has a mark of its own. Today's files are zip archives, as
            // are many others, but the names of the files inside are readable
            bytes.startsWith(0xD0, 0xCF, 0x11, 0xE0) -> throw ImportException(ImportFailure.SPREADSHEET)
            bytes.startsWith(0x50, 0x4B, 0x03, 0x04) -> {
                val names = String(bytes, 0, minOf(bytes.size, SAMPLE), Charsets.ISO_8859_1)
                throw ImportException(
                    when {
                        SPREADSHEET_NAMES.any { it in names } -> ImportFailure.SPREADSHEET
                        // One that holds photos as well
                        "backup.json" in names -> ImportFailure.OWN_BACKUP
                        else -> ImportFailure.NOT_A_TABLE
                    }
                )
            }
            bytes.startsWith(0x25, 0x50, 0x44, 0x46) -> throw ImportException(ImportFailure.PDF)
            bytes.startsWith(*LOCKED_BACKUP_MARK.map { it.code }.toIntArray()) -> throw ImportException(ImportFailure.OWN_BACKUP)
        }
    }

    private fun refuseOtherTexts(text: String) {
        val sample = text.take(SAMPLE)
        val start = sample.trimStart()
        when {
            start.isEmpty() -> throw ImportException(ImportFailure.EMPTY)
            // What some banks call an Excel file is a web page with a table
            start.startsWith("<") -> throw ImportException(ImportFailure.SPREADSHEET)
            start.startsWith("{") -> throw ImportException(
                if ("\"wallets\"" in sample) ImportFailure.OWN_BACKUP else ImportFailure.NOT_A_TABLE
            )
            // Pictures, films and programs read as text are full of characters that nobody writes
            sample.count { isUnwritten(it) } > 3 + sample.length / 100 -> throw ImportException(ImportFailure.NOT_A_TABLE)
        }
    }

    private fun isUnwritten(char: Char) =
        char == '\uFFFD' || (char < ' ' && char != '\n' && char != '\r' && char != '\t')

    private fun ByteArray.startsWith(vararg mark: Int): Boolean =
        size >= mark.size && mark.indices.all { this[it] == mark[it].toByte() }

    /**
     * Digits, separators and line ends have a zero for their first byte in UTF-16, and no other
     * text has zeros at all.
     */
    private fun utf16WithoutMark(bytes: ByteArray): Charset? {
        var even = 0
        var odd = 0
        for (index in 0 until minOf(bytes.size, SAMPLE)) {
            if (bytes[index] == 0.toByte()) if (index % 2 == 0) even++ else odd++
        }
        return when {
            odd > 10 * (even + 1) -> Charsets.UTF_16LE
            even > 10 * (odd + 1) -> Charsets.UTF_16BE
            else -> null
        }
    }

    /** Other character sets hardly ever form the pairs and triples of UTF-8 by chance. A few broken letters are let pass. */
    private fun isUtf8(bytes: ByteArray): Boolean {
        var good = 0
        var broken = 0
        var index = 0
        while (index < bytes.size) {
            val length = utf8Length(bytes, index)
            when {
                length == 1 -> Unit
                length > 1 -> good++
                else -> broken++
            }
            index += maxOf(1, length)
        }
        return broken == 0 || good > 20 * broken
    }

    /** How many bytes the character at [index] has, or 0 when it is none. */
    private fun utf8Length(bytes: ByteArray, index: Int): Int {
        val first = bytes[index].toInt() and 0xFF
        val length = when {
            first < 0x80 -> return 1
            first in 0xC2..0xDF -> 2
            first in 0xE0..0xEF -> 3
            first in 0xF0..0xF4 -> 4
            else -> return 0
        }
        for (next in index + 1 until index + length) {
            if (next >= bytes.size || bytes[next].toInt() and 0xC0 != 0x80) return 0
        }
        return length
    }

    /**
     * In Latin text only the odd letter lies beyond ASCII. In the others all of them do, so whole
     * words of such bytes stand side by side. Chinese characters have two bytes each, so its words
     * have an even number of them. Arabic and Russian are told apart by letters that one has
     * everywhere and the other has not: the small Russian letters, and ل م ن ه و ي.
     */
    private fun guessAlphabet(bytes: ByteArray): Alphabet {
        var beyondAscii = 0
        var inWords = 0
        var smallRussian = 0
        var commonArabic = 0
        var words = 0
        var evenWords = 0
        var commonChinese = 0
        var length = 0
        for (index in 0..bytes.size) {
            val byte = if (index < bytes.size) bytes[index].toInt() and 0xFF else 0
            if (byte >= 0x80) {
                length++
                // The first bytes of the few thousand characters that most Chinese texts consist of
                if (length % 2 == 1 && byte in 0xB0..0xD7) commonChinese++
                when (byte) {
                    0xE1, 0xE3, 0xE4, 0xE5, 0xE6, 0xED -> commonArabic++
                    0xE0, 0xE2, in 0xE7..0xEB, 0xEE, 0xEF, in 0xF0..0xFF -> smallRussian++
                }
            } else if (length > 0) {
                beyondAscii += length
                inWords += maxOf(0, length - 2)
                words++
                if (length % 2 == 0) evenWords++
                length = 0
            }
        }
        return when {
            inWords * 5 < beyondAscii -> Alphabet.LATIN
            words >= 4 && evenWords * 20 >= words * 19 && commonChinese * 3 >= beyondAscii -> Alphabet.CHINESE
            smallRussian * 10 > beyondAscii -> Alphabet.CYRILLIC
            commonArabic * 10 > beyondAscii -> Alphabet.ARABIC
            else -> Alphabet.CYRILLIC
        }
    }

    private const val SAMPLE = 64 * 1024
    private val SPREADSHEET_NAMES = listOf("[Content_Types].xml", "xl/", "opendocument.spreadsheet", "Index/Document.iwa")
}
