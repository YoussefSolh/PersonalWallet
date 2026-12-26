package com.youssefsolh.personalwallet.domain.matching

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.math.BigDecimal
import kotlin.random.Random

/**
 * Made-up statements next to made-up transactions. "3 -12.50 LIDL" is a line or a transaction of the third day; those of
 * the wallet have an id in front: "shop 1 -12.50 Groceries". A "?" behind the day of a line says that it is pending.
 */
class StatementMatcherTest {

    private fun lines(vararg texts: String) = texts.mapIndexed { index, text ->
        val (day, change) = text.split(' ')
        BankLine(index, day.removeSuffix("?").toLong(), BigDecimal(change), text.split(' ').drop(2).joinToString(" "), isPending = day.endsWith("?"))
    }

    private fun own(vararg texts: String) = texts.map { text ->
        val (id, day, change) = text.split(' ')
        OwnEntry(id, day.toLong(), BigDecimal(change), text.split(' ').drop(3).joinToString(" "))
    }

    private fun match(
        lines: List<BankLine>, own: List<OwnEntry>, groups: List<EntryGroup> = emptyList(), elsewhere: List<OwnEntry> = emptyList(),
        startDay: Long? = null, foreign: Set<String> = emptySet()
    ) = StatementMatcher(lines, own, groups, elsewhere, startDay, foreign).match()

    private fun StatementMatch.pairs() = found.associate { it.line.index to it.unit.ids.joinToString("+") }
    private fun StatementMatch.missingOnes() = missing.map { it.line.index }
    private fun StatementMatch.here() = onlyHere.map { it.unit.ids.joinToString("+") }
    private fun StatementMatch.asked() = unclear.map { group -> group.reason to (group.lines.map { it.index }.sorted() to group.units.flatMap { it.ids }.sorted()) }

    // Dates

    @Test
    fun `the bank may book some days later, or the user write it down later`() {
        val match = match(
            lines("3 -12.50 LIDL SAGT DANKE", "8 -80.00 SHELL 4711", "9 -5.20 BAKERY"),
            own("a 3 -12.50 Groceries", "b 3 -80.00 Petrol", "c 11 -5.20 Bread")
        )
        assertThat(match.pairs()).containsExactly(0, "a", 1, "b", 2, "c")
        assertThat(match.missing).isEmpty()
        assertThat(match.onlyHere).isEmpty()
        assertThat(match.unclear).isEmpty()
    }

    @Test
    fun `many days apart it is a question`() {
        val match = match(lines("1 -1.00 X", "10 -80.00 HOTEL"), own("a 2 -80.00 Hotel", "x 1 -1.00"))
        assertThat(match.asked()).containsExactly(UnclearGroup.Reason.FAR_APART to (listOf(1) to listOf("a")))
        assertThat(match.unclear.single().isPair).isTrue()
    }

    @Test
    fun `beyond that they are two different things`() {
        val match = match(lines("1 -80.00 HOTEL", "20 -80.00 HOTEL"), own("a 1 -80.00", "b 5 -30.00"))
        assertThat(match.pairs()).containsExactly(0, "a")
        assertThat(match.missingOnes()).containsExactly(1)
        assertThat(match.here()).containsExactly("b")
    }

    // Amounts

    @Test
    fun `a cent makes another amount, and decimals written or not do not`() {
        val match = match(lines("1 -12.51", "2 -30", "3 -7.00"), own("a 1 -12.50", "b 2 -30.00", "c 3 -7"))
        assertThat(match.pairs()).containsExactly(1, "b", 2, "c")
        assertThat(match.missingOnes()).containsExactly(0)
        assertThat(match.here()).containsExactly("a")
    }

    @Test
    fun `yen and dinars`() {
        val match = match(lines("1 -1200", "2 -3.125"), own("a 1 -1200", "b 1 -3.125", "c 2 -3.12"))
        assertThat(match.pairs()).containsExactly(0, "a", 1, "b")
        assertThat(match.here()).containsExactly("c")
    }

    @Test
    fun `money that came is never money that went`() {
        val match = match(lines("3 25.00 REFUND SHOP"), own("a 1 -25.00 Shoes"))
        assertThat(match.found).isEmpty()
        assertThat(match.missing.single().doubt).isNull()
    }

    @Test
    fun `an amount written down in the wrong direction is pointed out`() {
        val match = match(lines("1 -1.00", "3 25.00 REFUND SHOP"), own("a 3 -25.00 Shoes", "x 1 -1.00"))
        assertThat(match.missing.single().doubt).isEqualTo(Doubt.OtherDirection("a"))
        assertThat(match.here()).containsExactly("a")
    }

    @Test
    fun `a purchase and its refund are found side by side`() {
        val match = match(lines("1 -25.00 SHOP", "4 25.00 SHOP"), own("a 1 -25.00 Shoes", "b 4 25.00 Money back"))
        assertThat(match.pairs()).containsExactly(0, "a", 1, "b")
    }

    // The same amount several times

    @Test
    fun `as many on both sides are all found`() {
        val match = match(lines("1 -3.50 CAFE", "1 -3.50 CAFE", "3 -3.50 CAFE"), own("a 1 -3.50", "b 1 -3.50", "c 2 -3.50"))
        assertThat(match.pairs()).containsExactly(0, "a", 1, "b", 2, "c")
    }

    @Test
    fun `one coffee too few here, and nobody can say which`() {
        val match = match(lines("1 -3.50", "2 -3.50", "3 -3.50"), own("a 1 -3.50", "b 3 -3.50"))
        assertThat(match.found).isEmpty()
        assertThat(match.missing).isEmpty()
        assertThat(match.asked()).containsExactly(UnclearGroup.Reason.SAME_AMOUNT to (listOf(0, 1, 2) to listOf("a", "b")))
    }

    @Test
    fun `one too many here may be entered twice`() {
        val match = match(lines("2 -60.00 POWER"), own("a 1 -60.00 Electricity", "b 1 -60.00 electricity"))
        assertThat(match.onlyHere).isEmpty()
        assertThat(match.unclear.single().seemsTwice).isTrue()
        val others = match(lines("2 -60.00 POWER"), own("a 1 -60.00 Electricity", "b 1 -60.00 Dinner"))
        assertThat(others.unclear.single().seemsTwice).isFalse()
    }

    @Test
    fun `what is paid every week stays apart, and the missing week is clear`() {
        val match = match(
            lines("1 -10.00 GYM", "8 -10.00 GYM", "15 -10.00 GYM", "22 -10.00 GYM"),
            own("a 1 -10.00 Sports", "b 8 -10.00 Sports", "c 22 -10.00 Sports")
        )
        assertThat(match.pairs()).containsExactly(0, "a", 1, "b", 3, "c")
        assertThat(match.missingOnes()).containsExactly(2)
    }

    @Test
    fun `only those in doubt are asked about`() {
        // Two weeks lie between the two places, so the first pair can't be drawn into it
        val match = match(lines("1 -2.50", "15 -2.50", "16 -2.50"), own("a 1 -2.50", "b 15 -2.50"))
        assertThat(match.pairs()).containsExactly(0, "a")
        assertThat(match.asked()).containsExactly(UnclearGroup.Reason.SAME_AMOUNT to (listOf(1, 2) to listOf("b")))
    }

    @Test
    fun `a ticket every day that the bank books days later`() {
        val days = 1..20
        val match = match(lines(*days.map { "${it + 3} -2.50 BUS" }.toTypedArray()), own(*days.map { "t$it $it -2.50 Bus" }.toTypedArray()))
        assertThat(match.pairs()).isEqualTo(days.associate { it - 1 to "t$it" })
    }

    @Test
    fun `tickets over weekends, which the bank books on Monday`() {
        // Day 1 is a Monday
        fun booked(day: Int) = when (day % 7) { 6 -> day + 2; 0 -> day + 1; else -> day + 1 }
        val days = (1..28).toList()
        val match = match(lines(*days.map { "${booked(it)} -2.50 BUS" }.toTypedArray()), own(*days.map { "t$it $it -2.50 Bus" }.toTypedArray()))
        assertThat(match.found).hasSize(28)
        assertThat(match.unclear).isEmpty()
    }

    @Test
    fun `two that only come out even with a long wait are a question`() {
        // The pizza of day 3 is on the statement of day 3. The cinema may be missing there, and the parking here
        val match = match(lines("3 -12.00 RESTAURANT", "8 -12.00 PARKING"), own("cinema 1 -12.00", "pizza 3 -12.00"))
        assertThat(match.found).isEmpty()
        assertThat(match.unclear.single().lines).hasSize(2)
    }

    // Texts

    @Test
    fun `a name that both have decides between equal amounts`() {
        val match = match(
            lines("2 -20.00 CARD PAYMENT LIDL SAGT DANKE 4711", "1 -1.00"),
            own("a 1 -20.00 Cinema", "b 1 -20.00 Lidl", "x 1 -1.00")
        )
        assertThat(match.pairs()).containsExactly(0, "b", 1, "x")
        assertThat(match.here()).containsExactly("a")
    }

    @Test
    fun `names in other scripts`() {
        val arabic = match(lines("2 -20.00 شراء كارفور القاهرة"), own("a 1 -20.00 قهوة", "b 1 -20.00 كارفور"))
        assertThat(arabic.pairs()).containsExactly(0, "b")
        val chinese = match(lines("2 -20.00 上海星巴克咖啡有限公司"), own("a 1 -20.00 午餐", "b 1 -20.00 星巴克"))
        assertThat(chinese.pairs()).containsExactly(0, "b")
        val russian = match(lines("2 -20.00 ОПЛАТА ПЯТЕРОЧКА 5512"), own("a 1 -20.00 Аптека", "b 1 -20.00 Пятёрочка"))
        assertThat(russian.pairs()).containsExactly(0, "b")
    }

    @Test
    fun `words that say nothing decide nothing`() {
        val match = match(lines("2 -20.00 CARD PAYMENT 4711"), own("a 1 -20.00 Card payment", "b 1 -20.00 Lunch"))
        assertThat(match.found).isEmpty()
        assertThat(match.unclear).hasSize(1)
        // The bank writes it on every line
        val often = match(
            lines("2 -20.00 KONTAKTLOS 1", "2 -7.00 KONTAKTLOS 2", "2 -8.00 KONTAKTLOS 3"),
            own("a 1 -20.00 Kontaktlos", "b 1 -20.00 Lunch", "c 1 -7.00", "d 1 -8.00")
        )
        assertThat(often.asked()).containsExactly(UnclearGroup.Reason.SAME_AMOUNT to (listOf(0) to listOf("a", "b")))
    }

    @Test
    fun `a name that two lines have decides nothing`() {
        val match = match(lines("1 -5.00 TRAM", "2 -5.00 TRAM"), own("a 1 -5.00 Tram"))
        assertThat(match.found).isEmpty()
        assertThat(match.unclear).hasSize(1)
    }

    @Test
    fun `other words on both sides are no reason against it`() {
        assertThat(match(lines("2 -20.00 SUMUP *J MILLER"), own("a 1 -20.00 Haircut")).pairs()).containsExactly(0, "a")
    }

    // Several transactions that are one line

    @Test
    fun `a bill split with friends is one line of all that was paid`() {
        val match = match(
            lines("2 -60.00 RESTAURANT", "3 -15.00 BOOKS"),
            own("mine 1 -15.00 Dinner", "ali 1 -15.00 Ali", "mona 1 -15.00 Mona", "sam 1 -15.00 Sam", "book 3 -15.00 Book"),
            groups = listOf(EntryGroup(listOf("mine", "ali", "mona", "sam")))
        )
        assertThat(match.pairs()).containsExactly(0, "mine+ali+mona+sam", 1, "book")
        assertThat(match.onlyHere).isEmpty()
    }

    @Test
    fun `a loan payment is one line, and never found by its parts`() {
        val own = own("principal 1 -400.00", "interest 1 -52.30")
        val groups = listOf(EntryGroup(listOf("principal", "interest")))
        assertThat(match(lines("2 -452.30 LOAN"), own, groups).pairs()).containsExactly(0, "principal+interest")
        val other = match(lines("2 -400.00 SOMETHING"), own, groups)
        assertThat(other.missingOnes()).containsExactly(0)
        assertThat(other.unclear).isEmpty()
    }

    @Test
    fun `the fee of a transfer is in the line or has one of its own`() {
        val own = own("transfer 1 -100.00", "fee 1 -1.50")
        val groups = listOf(EntryGroup(listOf("transfer", "fee"), mayBeApart = true))
        assertThat(match(lines("1 -101.50 TRANSFER"), own, groups).pairs()).containsExactly(0, "transfer+fee")
        assertThat(match(lines("1 -100.00 TRANSFER", "1 -1.50 FEE"), own, groups).pairs()).containsExactly(0, "transfer", 1, "fee")
        val without = match(lines("1 -100.00 TRANSFER"), own, groups)
        assertThat(without.pairs()).containsExactly(0, "transfer")
        assertThat(without.here()).containsExactly("fee")
    }

    @Test
    fun `amounts are not added up without being told`() {
        val match = match(lines("1 -30.00 SHOP"), own("a 1 -10.00 Food", "b 1 -20.00 Clothes"))
        assertThat(match.found).isEmpty()
        assertThat(match.missingOnes()).containsExactly(0)
    }

    // Other currencies

    @Test
    fun `the bank has another rate`() {
        val own = listOf(OwnEntry("a", 1, BigDecimal("92.00"), isConverted = true), OwnEntry("b", 1, BigDecimal("-50.00")))
        val match = match(lines("2 91.37 FROM USD ACCOUNT", "1 -49.50 SHOP"), own)
        assertThat(match.asked()).containsExactly(UnclearGroup.Reason.OTHER_RATE to (listOf(0) to listOf("a")))
        // Without another currency nearly the same is not the same
        assertThat(match.missingOnes()).containsExactly(1)
        assertThat(match.here()).containsExactly("b")
    }

    @Test
    fun `a purchase abroad is known by the code of its currency`() {
        val lines = lines("2 -21.87 MUSEO PRADO EUR 20,00")
        assertThat(match(lines, own("a 1 -21.50 Museum"), foreign = setOf("EUR")).unclear.single().reason).isEqualTo(UnclearGroup.Reason.OTHER_RATE)
        assertThat(match(lines, own("a 1 -21.50 Museum"), foreign = setOf("GBP")).unclear).isEmpty()
        // Too far from it for a rate
        assertThat(match(lines, own("a 1 -25.00 Museum"), foreign = setOf("EUR")).unclear).isEmpty()
    }

    @Test
    fun `two that could be it at another rate are only pointed out`() {
        val match = match(lines("2 -21.87 PRADO EUR 20,00"), own("a 2 -21.50", "b 2 -22.00"), foreign = setOf("EUR"))
        assertThat(match.unclear).isEmpty()
        assertThat(match.missing.single().doubt).isEqualTo(Doubt.Similar("a"))
        assertThat(match.here()).containsExactly("a", "b")
    }

    // Around the edges

    @Test
    fun `lines from before the wallet began are set aside`() {
        val match = match(lines("1 -9.00", "4 -7.00", "5 -8.00", "6 -6.00"), own("a 6 -6.00", "b 5 -7.00"), startDay = 5)
        assertThat(match.beforeStart.map { it.index }).containsExactly(0)
        assertThat(match.pairs()).containsExactly(1, "b", 3, "a")
        assertThat(match.missing.single().doubt).isEqualTo(Doubt.FirstDay)
    }

    @Test
    fun `only what is in the time of the statement can be missing there`() {
        val match = match(lines("10 -1.00", "30 -2.00"), own("early 7 -5.00", "in 15 -6.00", "late 28 -7.00", "after 31 -8.00", "x 10 -1.00", "y 30 -2.00"))
        assertThat(match.onlyHere.associate { it.unit.ids.single() to it.isAtEdge }).containsExactly("in", false, "late", true)
    }

    @Test
    fun `pending lines are found, and never added without a look`() {
        val match = match(lines("1? -5.00 CAFE", "1? -6.00 BAR"), own("a 1 -5.00"))
        assertThat(match.found.single().line.isPending).isTrue()
        assertThat(match.missing.single().doubt).isEqualTo(Doubt.Pending)
    }

    @Test
    fun `another wallet that has it is pointed out`() {
        val match = match(lines("2 -40.00 SHOP"), emptyList(), elsewhere = own("cash 1 -40.00 Shoes", "far 20 -40.00"))
        assertThat(match.missing.single().doubt).isEqualTo(Doubt.OtherWallet("cash"))
    }

    @Test
    fun `a card whose bill has the signs the other way round`() {
        val own = own("a 1 -5.00", "b 2 -6.00", "c 3 -7.00", "pay 4 18.00")
        val turned = lines("1 5.00", "2 6.00", "3 7.00", "4 -18.00")
        assertThat(StatementMatcher.areSignsReversed(turned, own, emptyList())).isTrue()
        assertThat(StatementMatcher.areSignsReversed(lines("1 -5.00", "2 -6.00", "3 -7.00"), own, emptyList())).isFalse()
        assertThat(StatementMatcher.areSignsReversed(lines("1 5.00", "2 6.00"), own, emptyList())).isFalse()
    }

    @Test
    fun `nothing on one side`() {
        assertThat(match(emptyList(), own("a 1 -5.00")).onlyHere).isEmpty()
        assertThat(match(lines("1 -5.00"), emptyList()).missingOnes()).containsExactly(0)
    }

    // What is planned, and what was found before

    private fun planned(vararg texts: String) = texts.mapIndexed { index, text ->
        val (day, change) = text.split(' ')
        OpenPayment(LineTarget.RuleDate("rule", index), day.toLong(), BigDecimal(change), "Rent")
    }

    private fun StatementMatch.plannedOnes() = doubts.mapNotNull { (line, doubt) -> (doubt as? Doubt.Planned)?.let { line to it.payment.day } }.toMap()

    @Test
    fun `a planned payment goes with one line only, and only around its day`() {
        fun match(vararg lines: String, planned: List<OpenPayment>) = StatementMatcher(lines(*lines), emptyList(), planned = planned).match().plannedOnes()
        assertThat(match("14 -600.00", planned = planned("16 -600.00"))).containsExactly(0, 16L)
        assertThat(match("14 -600.01", planned = planned("16 -600.00"))).isEmpty()
        assertThat(match("14 600.00", planned = planned("16 -600.00"))).isEmpty()
        assertThat(match("10 -600.00", "27 -600.00", planned = planned("16 -600.00"))).isEmpty()
        // As many as possible find theirs
        assertThat(match("14 -600.00", "15 -600.00", "18 -600.00", planned = planned("9 -600.00", "20 -600.00"))).containsExactly(0, 9L, 2, 20L)
    }

    @Test
    fun `what was found before a day that was checked is no later line, whatever else there is`() {
        fun ticked(vararg texts: String) = own(*texts).map { OwnEntry(it.id, it.day, it.change, it.text, isTicked = true) }
        fun match(lines: List<BankLine>, own: List<OwnEntry>, until: Long?) = StatementMatcher(lines, own, checkedUntil = until).match()
        val next = match(lines("11 -1.00", "12 -2.90"), ticked("bus 9 -2.90") + own("x 11 -1.00"), until = 10)
        assertThat(next.missingOnes()).containsExactly(1)
        assertThat(next.here()).isEmpty()
        assertThat(match(lines("10 -2.90", "12 -2.90"), ticked("bus 9 -2.90"), until = 10).pairs()).containsExactly(0, "bus")
        assertThat(match(lines("10 -2.90", "12 -2.90"), ticked("bus 9 -2.90") + own("new 11 -2.90"), until = 10).pairs()).containsExactly(0, "bus", 1, "new")
        // One that still waits for its line leaves the old ones to those that were found with them
        val waiting = match(lines("9 -2.90", "15 -2.90"), ticked("bus 9 -2.90") + own("late 10 -2.90"), until = 9)
        assertThat(waiting.pairs()).containsExactly(0, "bus", 1, "late")
        // Found after that day: the same file once more
        assertThat(match(lines("9 -1.00", "12 -2.90"), ticked("bus 11 -2.90"), until = 5).pairs()).containsExactly(1, "bus")
        // Dated after it, but found with a line from before it. The one of day 14 may be the next ticket
        val rightAfter = match(lines("9 -1.00", "14 -2.90"), ticked("bus 12 -2.90"), until = 10)
        assertThat(rightAfter.unclear.single().reason).isEqualTo(UnclearGroup.Reason.FOUND_BEFORE)
        // Nobody has said until when it was checked, and the line may be the next one
        val unsure = match(lines("11 -2.90"), ticked("bus 9 -2.90"), until = null)
        assertThat(unsure.unclear.single().reason).isEqualTo(UnclearGroup.Reason.FOUND_BEFORE)
    }

    private fun bill(id: String, day: Long, change: String, name: String, vararg category: String) =
        OpenPayment(LineTarget.RuleDate(id, 0), day, BigDecimal(change), name, categoryNames = category.toList())

    @Test
    fun `of two plans with one price the name decides, and then the day`() {
        val planned = listOf(bill("a", 13, "-10.00", "Music"), bill("b", 18, "-10.00", "Films"))
        val doubts = StatementMatcher(lines("14 -10.00 FILMS ONLINE", "17 -10.00 MUSIC CLUB"), emptyList(), planned = planned).match().doubts
        assertThat(doubts.mapValues { (it.value as Doubt.Planned).payment.name }).containsExactly(0, "Films", 1, "Music")
        assertThat((doubts.getValue(0) as Doubt.Planned).others.map { it.name }).containsExactly("Music")
        val nameless = StatementMatcher(lines("14 -10.00 X", "17 -10.00 Y"), emptyList(), planned = planned).match().doubts
        assertThat(nameless.mapValues { (it.value as Doubt.Planned).payment.name }).containsExactly(0, "Music", 1, "Films")
    }

    @Test
    fun `a line from the time that was checked is not simply added`() {
        val match = StatementMatcher(lines("9 -5.00", "10 -6.00", "11 -7.00"), emptyList(), checkedUntil = 10).match()
        assertThat(match.missing.filter { it.doubt == null }.map { it.line.index }).containsExactly(2)
    }

    private fun StatementMatch.payments() = missing.associate { it.line.index to (it.doubt as? Doubt.Planned)?.let { doubt -> doubt.payment.name to doubt.isLikely } }

    @Test
    fun `a planned payment with another amount needs a text that agrees`() {
        fun match(lines: List<BankLine>, vararg planned: OpenPayment) = StatementMatcher(lines, emptyList(), planned = planned.toList()).match().payments()
        val power = bill("p", 16, "-80.00", "Electricity", "Utilities", "Strom")
        assertThat(match(lines("14 -73.20 CITY ELECTRICITY 4711"), power)).containsExactly(0, "Electricity" to true)
        assertThat(match(lines("14 -73.20 STROM 03/26"), power)).containsExactly(0, "Electricity" to true)
        assertThat(match(lines("14 -73.20 BOOKSHOP"), power)).containsExactly(0, null)
        assertThat(match(lines("14 73.20 ELECTRICITY BACK"), power)).containsExactly(0, null)
        assertThat(match(lines("2 -73.20 ELECTRICITY"), power)).containsExactly(0, null)
        // Far apart it is only asked, and by the category alone not even that
        assertThat(match(lines("14 -200.00 CITY ELECTRICITY"), power)).containsExactly(0, "Electricity" to false)
        assertThat(match(lines("14 -200.00 STROM"), power)).containsExactly(0, null)
        // Two lines for one bill, and two bills for one line
        assertThat(match(lines("14 -73.20 ELECTRICITY A", "15 -60.00 ELECTRICITY B"), power)).containsExactly(0, "Electricity" to false, 1, "Electricity" to false)
        assertThat(match(lines("14 -73.20 STROM"), power, bill("w", 15, "-70.00", "Water", "Strom"))).containsExactly(0, "Water" to false)
        // The name says more than the category
        assertThat(match(lines("14 -73.20 WATER STROM"), power, bill("w", 15, "-20.00", "Water"))).containsExactly(0, "Water" to false)
    }

    @Test
    fun `the line of last month tells what a payment is called at the bank`() {
        val before = OwnEntry("feb", 3, BigDecimal("-80.00"), "Power", bookedBy = BookedBy("p", emptyList()))
        val lines = lines("3 -80.00 VATTENFALL BERLIN 111", "33 -91.00 VATTENFALL BERLIN 222")
        val match = StatementMatcher(lines, listOf(before), planned = listOf(bill("p", 34, "-80.00", "Power"))).match()
        assertThat(match.payments()).containsExactly(1, "Power" to true)
    }

    @Test
    fun `what the app has booked with the planned amount is a question`() {
        fun booked(id: String, day: Long, change: String) = OwnEntry(id, day, BigDecimal(change), "Water", bookedBy = BookedBy("w", emptyList()))
        val match = StatementMatcher(lines("18 -42.10 CITY WATER", "18 -12.00 OTHER"), listOf(booked("a", 16, "-50.00"))).match()
        val group = match.unclear.single()
        assertThat(group.reason).isEqualTo(UnclearGroup.Reason.OTHER_AMOUNT)
        assertThat(group.lines.single().index).isEqualTo(0)
        // What the user has written down is not touched by this
        val own = StatementMatcher(lines("18 -42.10 CITY WATER"), own("a 18 -50.00 Water")).match()
        assertThat(own.unclear).isEmpty()
    }

    @Test
    fun `the bill of a credit card, by its amount or by the only line with its name`() {
        val bill = OpenCardBill("card", "Visa", days = 10L..30L, amounts = listOf(BigDecimal("523.10")), dueDay = 20)
        fun match(vararg lines: String) = StatementMatcher(lines(*lines), emptyList(), cardBills = listOf(bill)).match().missing.filter { it.doubt is Doubt.CardBill }.map { it.line.index }
        assertThat(match("19 -523.1 DIRECT DEBIT 88", "19 -5.00 VISA LIDL")).containsExactly(0)
        assertThat(match("19 -480.00 VISA", "19 -5.00 LIDL")).containsExactly(0)
        assertThat(match("19 -480.00 VISA", "21 -5.00 VISA LIDL")).isEmpty()
        assertThat(match("9 -523.10 VISA", "19 523.10 VISA")).isEmpty()
    }

    @Test
    fun `the other half of a transfer is named once`() {
        val halves = own("a 14 200.00", "b 14 200.00").map { OwnEntry(it.id, it.day, it.change, canBeHalf = true) }
        val match = match(lines("15 -200.00", "15 -200.00", "15 -200.00"), emptyList(), elsewhere = halves)
        assertThat(match.missing.map { it.doubt }).containsExactly(Doubt.OtherHalf("a"), Doubt.OtherHalf("b"), null)
    }

    // Whatever comes

    @Test
    fun `everything ends up in one place, and what is certain is certain in every order`() {
        val random = Random(7)
        repeat(6_000) { round ->
            // In every second one some were found before
            val until = random.nextLong(1, 20).takeIf { round % 2 == 1 }
            val own = List(random.nextInt(0, 9)) {
                OwnEntry("o$it", random.nextLong(1, 20), BigDecimal(-random.nextInt(1, 4)), isTicked = until != null && random.nextBoolean())
            }
            fun canBe(line: BankLine, entry: OwnEntry) =
                line.day - entry.day in -2L..5L && !(entry.isTicked && until != null && entry.day <= until && line.day > until)
            val lines = List(random.nextInt(1, 9)) { BankLine(it, random.nextLong(1, 20), BigDecimal(-random.nextInt(1, 4))) }
            val match = StatementMatcher(lines, own, checkedUntil = until).match()
            val places = match.found.map { it.line.index } + match.missingOnes() + match.unclear.flatMap { group -> group.lines.map { it.index } }
            assertWithMessage("round $round").that(places).containsExactlyElementsIn(lines.indices)
            val ids = match.found.flatMap { it.unit.ids } + match.here() + match.unclear.flatMap { group -> group.units.flatMap { it.ids } }
            assertThat(ids).containsNoDuplicates()
            match.found.forEach { assertThat(it.line.day - it.unit.day).isIn(-2L..5L) }

            // What was found before is no later line, and no question is asked about a time that was checked
            match.found.filter { it.unit.isTicked && until != null && it.unit.day <= until }.forEach { assertThat(it.line.day).isAtMost(until) }
            if (until != null) return@repeat

            // No other way of finding as many leaves one of them out, by trying all of them
            for (amount in 1..3) {
                val change = BigDecimal(-amount)
                val someLines = lines.filter { it.change == change }
                val someOwn = own.filter { it.change == change }
                val always = alwaysFound(someLines, someOwn, ::canBe)
                val sure = match.found.filter { it.line.change == change }
                assertWithMessage("round $round").that(always.first).containsAtLeastElementsIn(sure.map { it.line.index })
                assertWithMessage("round $round").that(always.second).containsAtLeastElementsIn(sure.map { it.unit.ids.single() })
                // And what is called missing is left over in all of them
                val possible = someLines.filter { line -> someOwn.any { canBe(line, it) } }.map { it.index }
                assertThat(match.missingOnes().filter { it in possible }).isEmpty()
            }
        }
    }

    /** The lines and the transactions that every largest set of pairs has. */
    private fun alwaysFound(lines: List<BankLine>, own: List<OwnEntry>, canBe: (BankLine, OwnEntry) -> Boolean): Pair<Set<Int>, Set<String>> {
        var most = -1
        var always: Pair<Set<Int>, Set<String>> = emptySet<Int>() to emptySet()
        fun go(index: Int, pairs: List<Pair<Int, String>>) {
            if (index == lines.size) {
                val these = pairs.map { it.first }.toSet() to pairs.map { it.second }.toSet()
                if (pairs.size > most) {
                    most = pairs.size
                    always = these
                } else if (pairs.size == most) {
                    always = (always.first intersect these.first) to (always.second intersect these.second)
                }
                return
            }
            go(index + 1, pairs)
            for (entry in own) {
                if (canBe(lines[index], entry) && pairs.none { it.second == entry.id }) go(index + 1, pairs + (lines[index].index to entry.id))
            }
        }
        go(0, emptyList())
        return always
    }

    @Test(timeout = 20_000)
    fun `many amounts that are nearly or just turned the same, with long texts, do not either`() {
        val text = "EUR " + "long text ".repeat(400)
        val lines = List(2_000) { BankLine(it, 1, BigDecimal("1.00") + BigDecimal(it).movePointLeft(5), text) }
        val own = List(2_000) { OwnEntry("o$it", 1, BigDecimal("1.01") + BigDecimal(it).movePointLeft(6), text) }
        match(lines, own, foreign = setOf("EUR"))
        val turned = List(50_000) { BankLine(it, 1, BigDecimal("1.00")) }
        val other = List(20_000) { OwnEntry("o$it", 1, BigDecimal("-1.00")) }
        assertThat(match(turned, other, elsewhere = other).missing).hasSize(50_000)
    }

    @Test(timeout = 20_000)
    fun `a file made to take forever does not`() {
        val lines = List(100_000) { BankLine(it, it % 3L, BigDecimal("-1.00"), "word$it same text") }
        val own = List(2_000) { OwnEntry("o$it", it % 3L, BigDecimal("-1.00"), "word$it") }
        assertThat(match(lines, own).unclear).hasSize(1)
        val plans = List(500) { OpenPayment(LineTarget.RuleDate("rule$it", 0), it % 3L, BigDecimal("-1.00"), "Plan $it") }
        assertThat(StatementMatcher(lines, emptyList(), planned = plans).match().doubts.values.count { it is Doubt.Planned }).isEqualTo(500)
        val years = List(20_000) { BankLine(it, it / 6L, BigDecimal(-(it % 50) - 1), "SHOP $it EUR 5") }
        val entries = List(20_000) { OwnEntry("o$it", it / 6L, BigDecimal(-(it % 50) - 1), "Shop") }
        assertThat(match(years, entries, foreign = setOf("EUR")).found.size).isAtLeast(19_000)
    }
}
