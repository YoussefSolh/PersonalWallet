package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TagsTest {

    @Test
    fun `capitals and accents make no other tag`() {
        assertThat(listOf("Café", "CAFE", "cafe\u0301").tidyTags()).containsExactly("Café")
        assertThat(listOf("قهوة", "قهوه").tidyTags()).hasSize(1)
        assertThat(listOf("Ёлка", "елка").tidyTags()).hasSize(1)
        assertThat(listOf("Rome", "Roma").tidyTags()).hasSize(2)
    }

    @Test
    fun `a tag is one line of at most thirty characters without signs that separate tags`() {
        assertThat("  Holiday\t \n 2027 ".tidyTag()).isEqualTo("Holiday 2027")
        assertThat("#holiday".tidyTag()).isEqualTo("holiday")
        assertThat("a,b؛c|d".tidyTag()).isEqualTo("a b c d")
        assertThat("\u200FWork\u202C".tidyTag()).isEqualTo("Work")
        assertThat("x".repeat(100).tidyTag()).hasLength(30)
        // An emoji is not cut in half
        assertThat(("x".repeat(29) + "🍕").tidyTag()).isEqualTo("x".repeat(29))
        // The joiner that holds one emoji together stays
        assertThat("👨‍👩‍👧".tidyTag()).isEqualTo("👨‍👩‍👧")
        for (nothing in listOf("", " ", "#", ",", "\u064E", "\u200F")) assertThat(nothing.tidyTag()).isEmpty()
        for (tag in listOf("Holiday 2027", "# #a", "x".repeat(29) + " y", "e\u0301".repeat(40))) {
            assertThat(tag.tidyTag().tidyTag()).isEqualTo(tag.tidyTag())
        }
    }

    @Test
    fun `no more than ten`() {
        assertThat((1..50).map { "tag $it" }.tidyTags()).hasSize(10)
        assertThat((1..50).joinToString(",").splitIntoTags()).hasSize(10)
    }

    @Test
    fun `a comma in any script separates tags`() {
        assertThat("Holiday 2027, Rome;work، قهوة、旅行，#fun".splitIntoTags())
            .containsExactly("Holiday 2027", "Rome", "work", "قهوة", "旅行", "fun").inOrder()
        assertThat(" , ,".splitIntoTags()).isEmpty()
    }

    @Test
    fun `renaming keeps the place, and joins with a tag that is there`() {
        assertThat(listOf("a", "Rome", "b").withTagRenamed("rome", "Roma")).containsExactly("a", "Roma", "b").inOrder()
        assertThat(listOf("Trip", "x", "Rome").withTagRenamed("Rome", "Trip")).containsExactly("Trip", "x").inOrder()
        assertThat(listOf("Trip", "x").withoutTag("TRIP")).containsExactly("x")
        assertThat(listOf("trip").withTagRenamed("trip", "Trip")).containsExactly("Trip")
    }

    @Test
    fun `new tags are written as before`() {
        val spelling = TagSpelling(listOf("Holiday"))
        assertThat(spelling.of(listOf("HOLIDAY", "work"))).containsExactly("Holiday", "work").inOrder()
        assertThat(spelling.of(listOf("Work"))).containsExactly("work")
    }

    @Test
    fun `what is in use is counted over all its spellings`() {
        val used = listOf(
            TagsInUse(listOf("Trip", "Food"), uses = 3, lastUse = 10), TagsInUse(listOf("trip"), uses = 1, lastUse = 30),
            TagsInUse(listOf("Food"), uses = 1, lastUse = 20)
        ).usedTags()
        assertThat(used.map { Triple(it.name, it.uses, it.lastUse) }).containsExactly(Triple("Trip", 4, 30L), Triple("Food", 4, 20L)).inOrder()
        assertThat(used.first().spellings).containsExactly("Trip", "trip")
        assertThat(used.joining("Food", "TRIP")?.name).isEqualTo("Trip")
        assertThat(used.joining("Food", "FOOD")).isNull()
    }
}
