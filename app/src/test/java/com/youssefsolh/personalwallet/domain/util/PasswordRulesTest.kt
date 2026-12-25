package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class PasswordRulesTest {

    private fun problemOf(password: String, again: String = password) =
        PasswordRules.problemOf(password.toCharArray(), again.toCharArray())

    @Test
    fun `whatever somebody can remember and nobody guesses is fine`() {
        val fine = listOf(
            "correct horse battery staple", "my dog eats blue socks", "vorhin am see", "Tr0ub4dor&3", "xkcdnine",
            "un perro azul", "la mer est loin", "três gatos pretos", "tiga ekor kucing", "мой старый диван",
            "قطتي تحب السمك", "मेरी पुरानी साइकिल", "আমার পুরোনো সাইকেল", "我家的猫喜欢吃鱼", "🐢🎈🍋🚲🌧🎻🧦🔑",
            // Allowed, although the screen says that words are safer
            "314159265358", "0100 555 0199 7"
        )
        for (password in fine) assertWithMessage(password).that(problemOf(password)).isNull()
    }

    @Test
    fun `no capitals, digits or signs are asked for`() {
        assertThat(problemOf("abendrot im garten")).isNull()
    }

    @Test
    fun `short passwords are refused, counted as people count`() {
        for (password in listOf("", " ", "seven77", "       a       ", "🐢🎈🍋🚲🌧🎻🧦", "قطتي هنا".take(7))) {
            assertWithMessage(password).that(problemOf(password)).isEqualTo(PasswordProblem.TOO_SHORT)
        }
        assertThat(problemOf("eight 88")).isNull()
        // An accent that is typed on its own does not make a password longer
        assertThat(problemOf("cafés ab".replace("é", "e\u0301"))).isNull()
        assertThat(problemOf("cafés a".replace("é", "e\u0301"))).isEqualTo(PasswordProblem.TOO_SHORT)
    }

    @Test
    fun `the first ones that anybody would try are refused`() {
        val common = listOf(
            "password", "Password", "PASSWORD1", "password123", "Password2026!", "p a s s w o r d", "passw0rd", "P@ssw0rd",
            "qwertyuiop", "qwerty123", "1q2w3e4r", "1qaz2wsx", "asdfghjkl", "iloveyou", "iloveyou!!", "sunshine1", "welcome2024",
            "contraseña", "motdepasse", "senha1234", "пароль123", "йцукенгш", "sayang123", "bismillah", "كلمة المرور",
            "محمد١٢٣٤", "পাসওয়ার্ড", "पासवर्ड123", "bangladesh", "woaini1314", "a123456789", "12341234"
        )
        for (password in common) assertWithMessage(password).that(problemOf(password)).isEqualTo(PasswordProblem.TOO_COMMON)
    }

    @Test
    fun `rows and repetitions are refused in every script`() {
        val rows = listOf(
            "12345678", "123456789", "1234567890", "0123456789", "67890123", "87654321", "9876543210", "abcdefgh", "hgfedcba",
            "11111111", "aaaaaaaaaaaa", "abababab", "123123123", "١٢٣٤٥٦٧٨", "१२३४५६७८", "ａｂｃｄｅｆｇｈ", "🐢🐢🐢🐢🐢🐢🐢🐢"
        )
        for (password in rows) assertWithMessage(password).that(problemOf(password)).isEqualTo(PasswordProblem.TOO_COMMON)
    }

    @Test
    fun `a common word in a longer password does no harm`() {
        for (password in listOf("my password is long", "sunshine over the lake", "love and money 1987", "dragons eat welcome mats")) {
            assertWithMessage(password).that(problemOf(password)).isNull()
        }
    }

    @Test
    fun `both have to be the same, however they are composed`() {
        assertThat(problemOf("mein Kaffee", "mein kaffee")).isEqualTo(PasswordProblem.NOT_THE_SAME)
        assertThat(problemOf("mein Kaffee", "")).isEqualTo(PasswordProblem.NOT_THE_SAME)
        assertThat(problemOf("mein Café hier", "mein Cafe\u0301 hier ")).isNull()
        // What is wrong with the password itself comes first
        assertThat(problemOf("short", "other")).isEqualTo(PasswordProblem.TOO_SHORT)
    }

    @Test
    fun `numbers are told apart from words`() {
        for (number in listOf("31415926", "0100 555 0199", "٣١٤١٥٩٢٦")) assertThat(PasswordRules.isNumber(number)).isTrue()
        for (other in listOf("", "   ", "3141592six", "words")) assertThat(PasswordRules.isNumber(other)).isFalse()
    }

    @Test
    fun `a number alone has to be longer`() {
        for (number in listOf("31415926", "0100 555 0199", "٣١٤١٥٩٢٦")) {
            assertWithMessage(number).that(problemOf(number)).isEqualTo(PasswordProblem.TOO_SHORT)
            assertThat(PasswordRules.minLengthOf(number)).isEqualTo(12)
        }
        // Spaces make a number easier to read, but no longer
        assertThat(problemOf("3 1 4 1 5 9 2 6")).isEqualTo(PasswordProblem.TOO_SHORT)
        assertThat(problemOf("31415926 socks")).isNull()
        assertThat(PasswordRules.minLengthOf("blue socks")).isEqualTo(8)
    }

    @Test
    fun `the lists hold what is compared with them`() {
        val all = COMMON_PASSWORDS + COMMON_WORDS
        for (entry in all) {
            assertWithMessage(entry).that(PasswordRules.normalized(entry.lowercase().toCharArray())).isEqualTo(entry)
            assertWithMessage(entry).that(entry.none(Char::isWhitespace)).isTrue()
        }
        // Nothing around a word is compared, so one that begins with a sign would never be found
        for (word in COMMON_WORDS) assertWithMessage(word).that(word.first().isLetter() && word.last().isLetter()).isTrue()
    }
}
