package com.youssefsolh.personalwallet.data.reminders

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.repository.AlertMarks
import com.youssefsolh.personalwallet.testutil.MemorySettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AlertMarksStoreTest {

    private val store = AlertMarksStore(MemorySettings())

    private suspend fun marks() = store.marks.first()

    @Test
    fun `it keeps what was seen, cleared, put off and answered`() = runTest {
        assertThat(marks()).isEqualTo(AlertMarks())
        store.markSeen(listOf("a", "b"))
        store.clear(listOf("a"))
        store.putOff(listOf("card/visa/20500"), 20_510)
        store.putOff(listOf("card/visa/20500"), 20_511)
        store.setAnswered("card/visa/20470", "t1")
        assertThat(marks()).isEqualTo(
            AlertMarks(setOf("a", "b"), setOf("a"), mapOf("card/visa/20500" to 20_511L), mapOf("card/visa/20470" to "t1"))
        )
        store.putBack(listOf("a"))
        assertThat(marks().cleared).isEmpty()
    }

    @Test
    fun `it forgets what is no more, but not that a bill was answered`() = runTest {
        store.markSeen(listOf("a", "b"))
        store.clear(listOf("a", "c"))
        store.putOff(listOf("card/gold/20500"), 20_510)
        store.setAnswered("card/visa/20500", "t1")
        store.forgetOthers(setOf("a"), today = 20_600)
        assertThat(marks()).isEqualTo(
            AlertMarks(setOf("a"), setOf("a"), mapOf("card/gold/20500" to 20_510L), mapOf("card/visa/20500" to "t1"))
        )
        // Years later nobody asks any more
        store.forgetOthers(emptySet(), today = 22_000)
        assertThat(marks()).isEqualTo(AlertMarks())
    }

    @Test
    fun `an answer ends what was put off, and what was told of a low balance is kept`() = runTest {
        store.putOff(listOf("card/visa/20500", "card/gold/20500"), 20_510)
        store.setAnswered("card/visa/20500", "t1")
        assertThat(marks().putOff.keys).containsExactly("card/gold/20500")
        store.setToldLow(setOf("bank"))
        store.forgetOthers(emptySet(), today = 20_510)
        assertThat(marks().toldLow).containsExactly("bank")
        store.setToldLow(emptySet())
        assertThat(marks().toldLow).isEmpty()
    }

    @Test
    fun `it asks for the permission once`() = runTest {
        assertThat(store.wasAsked()).isFalse()
        store.setToAsk()
        assertThat(store.wasAsked()).isFalse()
        assertThat(store.isToAsk.first()).isTrue()
        store.setAsked()
        assertThat(store.wasAsked()).isTrue()
        assertThat(store.isToAsk.first()).isFalse()
    }
}
