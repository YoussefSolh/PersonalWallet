package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Backups are called b1, b2 and so on, in the order in which they were made. */
class UnneededPhotosTest {

    private var left = emptyList<LeftPhotos>()
    private val there = mutableSetOf("lunch", "rent", "shoes")

    /** After a new backup that needs [needed], when only [backups] are kept. Returns what is deleted. */
    private fun after(vararg backups: String, needed: Set<String>, hasOthers: Boolean = false): Set<String> {
        val decision = UnneededPhotos.decide(there, needed, backups.toSet(), backups.last(), hasOthers, left)
        left = decision.left
        there -= decision.toDelete
        return decision.toDelete
    }

    @Test
    fun `while every photo is needed nothing is remembered`() {
        assertThat(after("b1", needed = there.toSet())).isEmpty()
        assertThat(left).isEmpty()
    }

    @Test
    fun `a photo goes with the last backup that was there when it was still needed`() {
        after("b1", "b2", needed = setOf("lunch", "rent", "shoes"))
        // The user has deleted the shoes
        assertThat(after("b1", "b2", "b3", needed = setOf("lunch", "rent"))).isEmpty()
        assertThat(after("b2", "b3", "b4", needed = setOf("lunch", "rent"))).isEmpty()
        assertThat(after("b3", "b4", "b5", needed = setOf("lunch", "rent"))).containsExactly("shoes")
        assertThat(left).isEmpty()
        assertThat(there).containsExactly("lunch", "rent")
    }

    @Test
    fun `each photo waits for its own backups`() {
        after("b1", "b2", needed = setOf("lunch", "rent"))
        // The shoes were only needed by b1, which is gone. The rent was still needed by b2
        assertThat(after("b2", "b3", needed = setOf("lunch"))).containsExactly("shoes")
        assertThat(after("b3", "b4", needed = setOf("lunch"))).containsExactly("rent")
        assertThat(there).containsExactly("lunch")
    }

    @Test
    fun `a photo that is needed again stays`() {
        after("b1", "b2", needed = setOf("lunch", "rent"))
        after("b1", "b2", "b3", needed = setOf("lunch", "rent", "shoes"))
        assertThat(left).isEmpty()
        assertThat(after("b3", "b4", needed = setOf("lunch", "rent", "shoes"))).isEmpty()
    }

    @Test
    fun `a clock that was set back does not make an older backup lose its photos`() {
        // b2031 needs the shoes, and stays although it looks like the newest of all
        after("b2031", "b1", needed = setOf("lunch", "rent"))
        assertThat(after("b2031", "b1", "b2", needed = setOf("lunch", "rent"))).isEmpty()
        assertThat(after("b1", "b2", needed = setOf("lunch", "rent"))).containsExactly("shoes")
    }

    @Test
    fun `with backups of another phone in the same place all photos stay`() {
        after("b1", "b2", needed = setOf("lunch"), hasOthers = true)
        assertThat(after("b3", "b4", needed = setOf("lunch"), hasOthers = true)).isEmpty()
        // Once they are gone, it goes on
        assertThat(after("b3", "b4", needed = setOf("lunch"))).containsExactly("rent", "shoes")
    }

    @Test
    fun `a list without the newest backup proves nothing`() {
        after("b1", "b2", needed = setOf("lunch"))
        val decision = UnneededPhotos.decide(there, setOf("lunch"), backups = emptySet(), newest = "b3", hasOthers = false, left = left)
        assertThat(decision.toDelete).isEmpty()
    }

    @Test
    fun `when the memory is lost photos stay longer, not shorter`() {
        after("b1", "b2", needed = setOf("lunch", "rent"))
        left = emptyList()
        // Only b1 needed the shoes, but nobody knows that any more
        assertThat(after("b2", "b3", needed = setOf("lunch", "rent"))).isEmpty()
        assertThat(after("b3", "b4", needed = setOf("lunch", "rent"))).containsExactly("shoes")
    }
}
