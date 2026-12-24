package com.youssefsolh.personalwallet.domain.exporting

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import org.junit.Test
import java.math.BigDecimal
import java.util.TimeZone

class ExportNamesTest {

    private fun wallet(id: String, name: String, currency: String = "USD", isDeleted: Boolean = false) =
        Wallet(id = id, name = name, balance = BigDecimal.ZERO, currency = currency, isDeleted = isDeleted)

    private fun namesOf(vararg wallets: Wallet) = WalletNames(wallets.toList(), "Deleted wallet").let { names -> wallets.map { names.of(it.id) } }

    @Test
    fun `wallets keep their names as long as no two have the same`() {
        assertThat(namesOf(wallet("a", "Cash"), wallet("b", " Bank "), wallet("c", "🏖️ Holiday"))).containsExactly("Cash", "Bank", "🏖️ Holiday").inOrder()
    }

    @Test
    fun `the oldest of several with one name keeps it, the others get their currency or a number`() {
        assertThat(namesOf(wallet("a", "Cash"), wallet("b", "Cash", "EUR"), wallet("c", "cash"), wallet("d", "Cash", "EUR"), wallet("e", "CASH", "JPY")))
            .containsExactly("Cash", "Cash (EUR)", "cash (2)", "Cash (3)", "CASH (JPY)").inOrder()
    }

    @Test
    fun `an addition does not take the name of another wallet`() {
        val names = namesOf(wallet("a", "Cash"), wallet("b", "Cash"), wallet("c", "Cash (2)"))
        assertThat(names).containsExactly("Cash", "Cash (3)", "Cash (2)").inOrder()
    }

    @Test
    fun `a wallet that was deleted makes room for the one that is there`() {
        val names = namesOf(wallet("old", "Cash", isDeleted = true), wallet("new", "Cash"), wallet("gone", "Old account", isDeleted = true))
        assertThat(names).containsExactly("Cash (2)", "Cash", "Old account").inOrder()
    }

    @Test
    fun `wallets that were deleted long ago have lost their names, and are told apart by what is left of them`() {
        val names = namesOf(wallet("a", "Cash"), wallet("old", "", isDeleted = true), wallet("older", "", "EUR", isDeleted = true))
        assertThat(names).containsExactly("Cash", "Deleted wallet", "Deleted wallet (EUR)").inOrder()
    }

    @Test
    fun `wallets nobody knows any more are still told apart`() {
        val names = WalletNames(listOf(wallet("a", "Cash")), "Deleted wallet")
        assertThat(listOf("x", "y", "x", "a").map(names::of)).containsExactly("Deleted wallet", "Deleted wallet (2)", "Deleted wallet", "Cash").inOrder()
    }

    @Test
    fun `a category has its main one next to it`() {
        fun category(id: String, name: String, parentId: String? = null, isDeleted: Boolean = false) =
            Category(id, name, "x", "#000000", TransactionType.EXPENSE, parentId = parentId, isDeleted = isDeleted)
        val names = CategoryNames(
            listOf(category("car", "Car"), category("fuel", "Fuel", "car"), category("lost", "Lost", "nowhere"), category("gone", "Gone", isDeleted = true)),
            PlainWords
        )
        assertThat(names.main("fuel") to names.sub("fuel")).isEqualTo("Car" to "Fuel")
        assertThat(names.main("car") to names.sub("car")).isEqualTo("Car" to "")
        assertThat(names.main("lost") to names.sub("lost")).isEqualTo("Lost" to "")
        assertThat(names.main("gone")).isEqualTo("Gone")
        assertThat(names.main("unknown") to names.sub("unknown")).isEqualTo("" to "")
        assertThat(names.withMain("fuel")).containsExactly("fuel", "car")
    }

    private fun photo(id: String, recordId: String) = Attachment(id, recordId, "$id.photo", "key", "sum", 1L, createdAt = 1L)

    /** 15 March 2026, 10:30 UTC. */
    private val march = 1_773_570_600_000L

    @Test
    fun `pictures are named after the day and the text, each of them differently`() {
        val names = PhotoNames(listOf(photo("1", "a"), photo("2", "a"), photo("3", "b"), photo("4", "never asked for")), TimeZone.getTimeZone("UTC"))
        assertThat(names.of("a", march, "Lunch")).containsExactly("2026-03-15 Lunch.jpg", "2026-03-15 Lunch 2.jpg").inOrder()
        assertThat(names.of("b", march, "lunch")).containsExactly("2026-03-15 lunch 3.jpg")
        assertThat(names.of("c", march, "No photo")).isEmpty()
        assertThat(names.named.mapValues { it.value.id })
            .containsExactly("2026-03-15 Lunch.jpg", "1", "2026-03-15 Lunch 2.jpg", "2", "2026-03-15 lunch 3.jpg", "3").inOrder()
    }

    @Test
    fun `every system can store the pictures under their names`() {
        fun name(text: String) = PhotoNames(listOf(photo("1", "a")), TimeZone.getTimeZone("UTC")).of("a", march, text).single()
        assertThat(name("a/b\\c:d*e?f\"g<h>i|j, k; l\nm\u0000n")).isEqualTo("2026-03-15 a b c d e f g h i j k l m n.jpg")
        assertThat(name("../../etc/passwd")).isEqualTo("2026-03-15 .. .. etc passwd.jpg")
        assertThat(name("  ")).isEqualTo("2026-03-15.jpg")
        assertThat(name("Обед с Самом")).isEqualTo("2026-03-15 Обед с Самом.jpg")
        // An emoji is not cut in half, and 255 bytes are enough for every name
        val long = name("किराना 🍕".repeat(40))
        assertThat(long.toByteArray().size).isLessThan(255)
        assertThat(long.toByteArray().toString(Charsets.UTF_8)).isEqualTo(long)
    }
}
