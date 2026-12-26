package com.youssefsolh.personalwallet.domain.matching

import com.youssefsolh.personalwallet.domain.util.cutTo
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Finds the lines of a bank statement among the transactions of a wallet.
 *
 * It is strict in the amount and tolerant in the date, because banks book some days later, and people write things down some
 * days later. What is called found is found in every way the two can be put together. Where one coffee is missing among three
 * of the same price, nobody can say which, and the user is asked.
 */
class StatementMatcher(
    private val lines: List<BankLine>,
    entries: List<OwnEntry>,
    groups: List<EntryGroup> = emptyList(),
    /** Transactions of other wallets in the same currency, seen from those. */
    private val elsewhere: List<OwnEntry> = emptyList(),
    /** The day the wallet began, or null when nobody knows. */
    private val startDay: Long? = null,
    /** Codes of currencies other than that of the wallet. */
    private val foreignCodes: Set<String> = emptySet(),
    /** Called again and again while it is working, and may throw to stop. */
    private val onStep: () -> Unit = {}
) {
    private val firstDay = lines.minOfOrNull { it.day }
    private val lastDay = lines.maxOfOrNull { it.day }
    private val evidence = TextEvidence(lines)
    private val texts = HashMap<BankLine, TextEvidence.Bank>()
    private val ownTexts = HashMap<OwnUnit, TextEvidence.Own>()
    private var textsLeft = MOST_TEXTS_IN_ALL
    private val units = unitsOf(entries.filter { it.change.signum() != 0 }, groups)

    private val found = ArrayList<FoundLine>()
    private val unclear = ArrayList<UnclearGroup>()

    fun match(): StatementMatch {
        found.clear()
        unclear.clear()
        textsLeft = MOST_TEXTS_IN_ALL
        if (firstDay == null || lastDay == null) return StatementMatch(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        var openLines = ArrayList<BankLine>()
        var openUnits = ArrayList<OwnUnit>()
        val unitsByChange = units.groupBy { it.change.stripTrailingZeros() }
        val linesByChange = lines.groupBy { it.change.stripTrailingZeros() }
        for ((change, same) in linesByChange) {
            onStep()
            val rest = matchSameAmount(same.sortedBy { it.day }, unitsByChange[change].orEmpty().sortedBy { it.day })
            openLines += rest.first
            openUnits += rest.second
        }
        unitsByChange.forEach { (change, same) -> if (change !in linesByChange) openUnits += same }

        askAboutFarOnes(openLines, openUnits)
        val asked = unclear.flatMapTo(HashSet()) { it.lines }
        val askedUnits = unclear.flatMapTo(HashSet()) { it.units }
        openLines = openLines.filterTo(ArrayList()) { it !in asked }
        openUnits = openUnits.filterTo(ArrayList()) { it !in askedUnits }
        val similar = askAboutOtherRates(openLines, openUnits)
        val pairs = unclear.filter { it.reason == UnclearGroup.Reason.OTHER_RATE }
        openLines.removeAll(pairs.flatMapTo(HashSet()) { it.lines })
        openUnits.removeAll(pairs.flatMapTo(HashSet()) { it.units })

        val (before, missing) = openLines.partition { startDay != null && it.day < startDay }
        // What lies outside the time of the statement can't be on it
        val onlyHere = openUnits.filter { it.day in firstDay..lastDay }
        val doubts = Doubts(onlyHere, similar)
        return StatementMatch(
            found = found.sortedWith(compareByDescending<FoundLine> { it.line.day }.thenBy { it.line.index }),
            missing = missing.sortedWith(NEWEST_FIRST).map { MissingLine(it, doubts.about(it)) },
            onlyHere = onlyHere.sortedByDescending { it.day }.map { unit ->
                OnlyHere(unit, isAtEdge = unit.day > lastDay - NEAR.last || unit.day < firstDay - NEAR.first)
            },
            unclear = unclear.sortedByDescending { group -> group.lines.maxOf { it.day } },
            beforeStart = before.sortedWith(NEWEST_FIRST)
        )
    }

    // What belongs together here

    /** A transfer and its fee are one line or two. Whatever the statement has decides. */
    private fun unitsOf(entries: List<OwnEntry>, groups: List<EntryGroup>): List<OwnUnit> {
        if (groups.isEmpty()) return entries.map { OwnUnit(listOf(it)) }
        val byId = entries.associateBy { it.id }
        val grouped = HashSet<String>()
        val units = ArrayList<OwnUnit>()
        val days = lines.groupBy({ it.change.stripTrailingZeros() }, { it.day }).mapValues { (_, days) -> days.toLongArray().apply { sort() } }
        fun isThere(unit: OwnUnit): Boolean {
            val ofThisAmount = days[unit.change.stripTrailingZeros()] ?: return false
            val next = firstFrom(ofThisAmount, unit.day + NEAR.first)
            return next < ofThisAmount.size && ofThisAmount[next] - unit.day in NEAR
        }
        for (group in groups) {
            onStep()
            val members = group.ids.distinct().filter { it !in grouped }.mapNotNull { byId[it] }
            if (members.size < 2) continue
            val whole = OwnUnit(members)
            if (whole.change.signum() == 0) continue
            val isApart = group.mayBeApart && (!isThere(whole) || members.all { isThere(OwnUnit(listOf(it))) })
            if (isApart) continue
            units += whole
            members.mapTo(grouped) { it.id }
        }
        entries.filter { it.id !in grouped }.mapTo(units) { OwnUnit(listOf(it)) }
        return units
    }

    // The same amount within a few days

    /** Both lists are in the order of their days. Returns what is left without a partner. */
    private fun matchSameAmount(lines: List<BankLine>, units: List<OwnUnit>): Pair<List<BankLine>, List<OwnUnit>> {
        if (units.isEmpty()) return lines to units
        val (openLines, openUnits) = matchByText(lines, units)
        if (openLines.isEmpty() || openUnits.isEmpty()) return openLines to openUnits

        val lineDays = LongArray(openLines.size) { openLines[it].day }
        val unitDays = LongArray(openUnits.size) { openUnits[it].day }
        // Both ends of the time in which a line can come move on from unit to unit, so taking the first free one finds as many as possible
        val lineOf = IntArray(openUnits.size) { -1 }
        val unitOf = IntArray(openLines.size) { -1 }
        var next = 0
        for (unit in openUnits.indices) {
            while (next < lineDays.size && lineDays[next] - unitDays[unit] < NEAR.first) next++
            if (next < lineDays.size && lineDays[next] - unitDays[unit] <= NEAR.last) {
                lineOf[unit] = next
                unitOf[next] = unit
                next++
            }
        }

        // Whatever could change places with one that is left over is not certain
        val doubtfulLines = BooleanArray(openLines.size)
        val doubtfulUnits = BooleanArray(openUnits.size)
        reach(unitOf, lineDays, unitDays, lineOf, -NEAR.last, -NEAR.first, doubtfulLines, doubtfulUnits)
        reach(lineOf, unitDays, lineDays, unitOf, NEAR.first, NEAR.last, doubtfulUnits, doubtfulLines)

        val restLines = ArrayList<BankLine>()
        val restUnits = ArrayList<OwnUnit>()
        for (group in together(openLines.filterIndexed { index, _ -> doubtfulLines[index] }, openUnits.filterIndexed { index, _ -> doubtfulUnits[index] }, NEAR)) {
            if (group.lines.isEmpty() || group.units.isEmpty()) {
                restLines += group.lines
                restUnits += group.units
            } else {
                unclear += UnclearGroup(UnclearGroup.Reason.SAME_AMOUNT, group.lines, group.units)
            }
        }
        val sure = together(openLines.filterIndexed { index, _ -> !doubtfulLines[index] }, openUnits.filterIndexed { index, _ -> !doubtfulUnits[index] }, NEAR)
        for (group in sure) {
            if (isForced(group)) {
                unclear += UnclearGroup(UnclearGroup.Reason.SAME_AMOUNT, group.lines, group.units)
            } else {
                group.lines.zip(group.units) { line, unit -> found += FoundLine(line, unit) }
            }
        }
        return restLines to restUnits
    }

    /** Names that only one line and one transaction share. The rest is matched without these two. */
    private fun matchByText(lines: List<BankLine>, units: List<OwnUnit>): Pair<List<BankLine>, List<OwnUnit>> {
        val comparisons = lines.size.toLong() * units.size
        if (comparisons == 1L || comparisons > MOST_TEXTS || comparisons > textsLeft) return lines to units
        textsLeft -= comparisons
        val linesOf = units.map { unit ->
            onStep()
            lines.filter { it.day - unit.day in NEAR && speakOfTheSame(it, unit) }
        }
        val times = linesOf.flatten().groupingBy { it }.eachCount()
        val matchedLines = HashSet<BankLine>()
        val openUnits = units.filterIndexed { index, unit ->
            val line = linesOf[index].singleOrNull()?.takeIf { times[it] == 1 } ?: return@filterIndexed true
            found += FoundLine(line, unit)
            matchedLines += line
            false
        }
        return lines.filter { it !in matchedLines } to openUnits
    }

    private fun speakOfTheSame(line: BankLine, unit: OwnUnit): Boolean =
        ownTexts.getOrPut(unit) { evidence.Own(unit) }.isIn(texts.getOrPut(line) { TextEvidence.Bank(line) })

    /**
     * A few that only come out even because one of them would have been booked many days later, while it has another one right
     * beside it. More of the same price are a habit, a bus ticket for example, and a bank that always takes three days.
     */
    private fun isForced(group: Together): Boolean {
        if (group.units.size !in 2..FEW) return false
        return group.lines.zip(group.units).any { (line, unit) ->
            line.day - unit.day !in CLOSE && (group.lines.any { abs(it.day - unit.day) <= 1 } || group.units.any { abs(it.day - line.day) <= 1 })
        }
    }

    /**
     * Marks everything of side A that is left over and has a neighbour on side B, and all that could take turns with it.
     * A neighbour is from [low] to [high] days after. Those left over without any neighbour are marked as well.
     */
    private fun reach(
        partnerOfA: IntArray, daysOfA: LongArray, daysOfB: LongArray, partnerOfB: IntArray, low: Long, high: Long,
        markedA: BooleanArray, markedB: BooleanArray
    ) {
        // Each of side B is looked at once, however many of side A have it for a neighbour
        val nextOpen = IntArray(daysOfB.size + 1) { it }
        fun open(from: Int): Int {
            var end = from
            while (nextOpen[end] != end) end = nextOpen[end]
            var step = from
            while (nextOpen[step] != step) step = nextOpen[step].also { nextOpen[step] = end }
            return end
        }
        val waiting = ArrayDeque<Int>()
        partnerOfA.indices.filter { partnerOfA[it] < 0 }.forEach {
            markedA[it] = true
            waiting += it
        }
        while (waiting.isNotEmpty()) {
            onStep()
            val a = waiting.removeFirst()
            var b = open(firstFrom(daysOfB, daysOfA[a] + low))
            while (b < daysOfB.size && daysOfB[b] <= daysOfA[a] + high) {
                nextOpen[b] = b + 1
                markedB[b] = true
                val partner = partnerOfB[b]
                if (partner >= 0 && !markedA[partner]) {
                    markedA[partner] = true
                    waiting += partner
                }
                b = open(b + 1)
            }
        }
    }

    private fun firstFrom(days: LongArray, day: Long): Int {
        var low = 0
        var high = days.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (days[middle] < day) low = middle + 1 else high = middle
        }
        return low
    }

    private class Together(val lines: List<BankLine>, val units: List<OwnUnit>)

    /** Puts everything together that is connected by lines a few days after a transaction. Both lists are in the order of their days. */
    private fun together(lines: List<BankLine>, units: List<OwnUnit>, window: LongRange): List<Together> {
        val groups = ArrayList<Together>()
        var line = 0
        var unit = 0
        while (line < lines.size || unit < units.size) {
            onStep()
            val fromLine = line
            val fromUnit = unit
            // The last day on which something can still belong to this group, seen from each side
            var linesUntil = Long.MIN_VALUE
            var unitsUntil = Long.MIN_VALUE
            if (unit >= units.size || line < lines.size && lines[line].day - window.first < units[unit].day) {
                unitsUntil = lines[line++].day - window.first
            } else {
                linesUntil = units[unit++].day + window.last
            }
            while (true) {
                val hasLine = line < lines.size && lines[line].day <= linesUntil && fromUnit < unit && isNear(lines[line], units, fromUnit, unit, window)
                if (hasLine) {
                    unitsUntil = maxOf(unitsUntil, lines[line++].day - window.first)
                    continue
                }
                val hasUnit = unit < units.size && units[unit].day <= unitsUntil && fromLine < line && isNear(units[unit], lines, fromLine, line, window)
                if (!hasUnit) break
                linesUntil = maxOf(linesUntil, units[unit++].day + window.last)
            }
            groups += Together(lines.subList(fromLine, line), units.subList(fromUnit, unit))
        }
        return groups
    }

    // The newest one of the group is the nearest, so the others need no look

    private fun isNear(line: BankLine, units: List<OwnUnit>, from: Int, until: Int, window: LongRange): Boolean =
        (until - 1 downTo from).any { line.day - units[it].day in window }

    private fun isNear(unit: OwnUnit, lines: List<BankLine>, from: Int, until: Int, window: LongRange): Boolean =
        (until - 1 downTo from).any { lines[it].day - unit.day in window }

    // What needs a question

    private fun askAboutFarOnes(lines: List<BankLine>, units: List<OwnUnit>) {
        val unitsByChange = units.groupBy { it.change.stripTrailingZeros() }
        for ((change, same) in lines.groupBy { it.change.stripTrailingZeros() }) {
            val candidates = unitsByChange[change] ?: continue
            together(same.sortedBy { it.day }, candidates.sortedBy { it.day }, FAR)
                .filter { it.lines.isNotEmpty() && it.units.isNotEmpty() }
                .forEach { unclear += UnclearGroup(UnclearGroup.Reason.FAR_APART, it.lines, it.units) }
        }
    }

    /** Returns the lines that could be one of several transactions at another rate. */
    private fun askAboutOtherRates(lines: List<BankLine>, units: List<OwnUnit>): Map<BankLine, OwnUnit> {
        if (lines.size.toLong() * units.size > MOST_RATES) return emptyMap()
        val changeable = units.filter { it.entries.size == 1 && !it.entries.single().isFixed }
        val foreignUnits = changeable.filterTo(HashSet()) { it.isConverted || namesForeignCurrency(it.entries.single().text) }
        val candidates = lines.associateWith { line ->
            onStep()
            val isForeign = namesForeignCurrency(line.text)
            changeable.filter { unit ->
                (isForeign || unit in foreignUnits) && line.day - unit.day in NEAR && isSimilar(line.change, unit.change)
            }
        }.filterValues { it.isNotEmpty() }
        val times = candidates.values.flatten().groupingBy { it }.eachCount()
        val left = HashMap<BankLine, OwnUnit>()
        for ((line, similar) in candidates) {
            val only = similar.singleOrNull()?.takeIf { times[it] == 1 }
            if (only == null) left[line] = similar.first() else unclear += UnclearGroup(UnclearGroup.Reason.OTHER_RATE, listOf(line), listOf(only))
        }
        return left
    }

    private fun namesForeignCurrency(text: String): Boolean =
        foreignCodes.isNotEmpty() && text.cutTo(COMPARED_CHARACTERS).split(NO_LETTERS).any { it.length == 3 && it in foreignCodes }

    private fun isSimilar(first: BigDecimal, second: BigDecimal): Boolean = first.signum() == second.signum() &&
        (first - second).abs() <= second.abs().multiply(RATE_MARGIN).setScale(maxOf(2, second.scale()), RoundingMode.HALF_UP)

    private inner class Doubts(onlyHere: List<OwnUnit>, private val similar: Map<BankLine, OwnUnit>) {
        // By the amount and then by the day: of several on one day the first is as good as any other
        private val others = byDay(elsewhere) { it.day to it.change }
        private val turned = byDay(onlyHere) { it.day to it.change.negate() }

        private fun <T> byDay(items: List<T>, place: (T) -> Pair<Long, BigDecimal>): Map<BigDecimal, Map<Long, T>> {
            val byAmount = HashMap<BigDecimal, HashMap<Long, T>>()
            for (item in items) {
                val (day, change) = place(item)
                byAmount.getOrPut(change.stripTrailingZeros()) { HashMap() }.putIfAbsent(day, item)
            }
            return byAmount
        }

        private fun <T> Map<Long, T>.nearest(line: BankLine, window: LongRange): T? =
            window.sortedBy { abs(it) }.firstNotNullOfOrNull { this[line.day - it] }

        fun about(line: BankLine): Doubt? {
            onStep()
            if (line.isPending) return Doubt.Pending
            val change = line.change.stripTrailingZeros()
            similar[line]?.let { return Doubt.Similar(it.ids.first()) }
            turned[change]?.nearest(line, FAR)?.let { return Doubt.OtherDirection(it.ids.first()) }
            others[change]?.nearest(line, NEAR)?.let { return Doubt.OtherWallet(it.id) }
            return Doubt.FirstDay.takeIf { line.day == startDay }
        }
    }

    companion object {
        /** How many days after the transaction here the bank can have it. Shorter than a week, so that what is paid every week stays apart. */
        private val NEAR = -2L..5L

        /** Possible, but nothing to rely on. */
        private val FAR = -5L..10L

        /** Nobody wonders about these. */
        private val CLOSE = -1L..2L
        private const val FEW = 4

        /** How far the rate of a bank or a card can be from the one the app has. */
        private val RATE_MARGIN = BigDecimal("0.05")

        // A file can be made to take forever. Beyond this there is no comparing of texts and rates
        private const val MOST_TEXTS = 40_000L
        private const val MOST_TEXTS_IN_ALL = 2_000_000L
        private const val COMPARED_CHARACTERS = 300
        private const val MOST_RATES = 4_000_000L
        private val NO_LETTERS = Regex("[^A-Za-z]+")
        private val NEWEST_FIRST = compareByDescending<BankLine> { it.day }.thenBy { it.index }

        /** How many days before and after a statement a transaction can belong to one of its lines. */
        const val DAYS_AROUND = 10L

        /**
         * Whether the bank writes what is spent without a minus and what comes in with one, as some do for credit cards.
         * Only when that is clear from what is found.
         */
        fun areSignsReversed(lines: List<BankLine>, entries: List<OwnEntry>, groups: List<EntryGroup>, onStep: () -> Unit = {}): Boolean {
            fun count(lines: List<BankLine>) = StatementMatcher(lines, entries, groups, onStep = onStep).match().found.size
            val turned = count(lines.map { BankLine(it.index, it.day, it.change.negate(), it.text, it.isPending) })
            return turned >= 3 && turned >= 3 * count(lines)
        }
    }
}
