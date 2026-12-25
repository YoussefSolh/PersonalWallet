package com.youssefsolh.personalwallet.presentation.tags

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.UsedTag
import org.junit.Test

/** Choosing tags in the form of a transaction. */
class TagChoiceTest {

    private val known = listOf(UsedTag("Holiday 2027", 3), UsedTag("Café", 2), UsedTag("Work", 1))

    @Test
    fun `typing finds tags, and offers what is new`() {
        val choice = TagChoice(listOf("Work")).typed("CAF", known)
        assertThat(choice.offered(known)).containsExactly("Work", "Café").inOrder()
        assertThat(choice.newTag(known)).isEqualTo("CAF")
        assertThat(choice.typed("cafe", known).newTag(known)).isNull()
        assertThat(choice.typed("work", known).newTag(known)).isNull()
        assertThat(choice.typed("  ", known).newTag(known)).isNull()
    }

    @Test
    fun `choosing a tag drops what was typed to find it`() {
        val choice = TagChoice(emptyList(), "hol").toggled("Holiday 2027")
        assertThat(choice).isEqualTo(TagChoice(listOf("Holiday 2027")))
        assertThat(choice.toggled("Holiday 2027").chosen).isEmpty()
    }

    @Test
    fun `what is typed counts when the dialog closes, written as before`() {
        assertThat(TagChoice(listOf("Work"), "cafe").withTyped(known).chosen).containsExactly("Work", "Café").inOrder()
        assertThat(TagChoice(listOf("Work"), "").withTyped(known).chosen).containsExactly("Work")
    }

    @Test
    fun `a comma ends a tag`() {
        assertThat(TagChoice(emptyList()).typed("Rome,", known)).isEqualTo(TagChoice(listOf("Rome")))
        assertThat(TagChoice(emptyList()).typed("Rome, WORK", known).chosen).containsExactly("Rome", "Work").inOrder()
    }

    @Test
    fun `ten are enough`() {
        val full = TagChoice((1..10).map { "tag $it" })
        assertThat(full.isFull).isTrue()
        assertThat(full.toggled("Work")).isEqualTo(full)
        assertThat(full.copy(typed = "new").newTag(known)).isNull()
        assertThat(full.toggled("tag 3").chosen).hasSize(9)
        assertThat(TagChoice(emptyList()).typed("x".repeat(80), known).typed).hasLength(30)
    }
}
