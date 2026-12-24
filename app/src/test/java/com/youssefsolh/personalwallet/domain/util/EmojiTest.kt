package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EmojiTest {

    @Test
    fun `an emoji is found whole`() {
        // With a style, a skin colour, joined from several, two kinds of flags, a key, a star
        for (emoji in listOf("🏖️", "🎯", "👍🏽", "👨‍👩‍👧‍👦", "👩🏿‍⚕️", "🏳️‍🌈", "🇪🇬", "🏴󠁧󠁢󠁳󠁣󠁴󠁿", "1️⃣", "⭐", "❤️‍🔥", "✈️", "🕋")) {
            assertThat(Emoji.allIn(emoji)).containsExactly(emoji)
            assertThat(Emoji.allIn("a $emoji b")).containsExactly(emoji)
            assertThat(Emoji.isEmoji(emoji)).isTrue()
        }
    }

    @Test
    fun `several are kept apart`() {
        assertThat(Emoji.allIn("🇪🇬🇫🇷 and 🎉🏖️")).containsExactly("🇪🇬", "🇫🇷", "🎉", "🏖️").inOrder()
    }

    @Test
    fun `words and numbers are none`() {
        for (text in listOf("", " ", "Holiday", "عطلة", "旅行", "2027", "1", "#1", "-", "$", "🎯🎯", "🎯 a")) {
            assertThat(Emoji.isEmoji(text)).isFalse()
        }
        assertThat(Emoji.allIn("Holiday 2027, $5.00")).isEmpty()
    }
}
