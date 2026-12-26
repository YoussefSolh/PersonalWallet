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
    /** What is planned in this wallet and still open. */
    private val planned: List<OpenPayment> = emptyList(),
    /** Up to this day the wallet was checked with earlier statements. */
    private val checkedUntil: Long? = null,
    /** Bills of credit cards that may be paid from this wallet. */
    private val cardBills: List<OpenCardBill> = emptyList(),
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

        askAboutThoseFoundBefore(firstDay)
        askAboutFarOnes(openLines, openUnits)
        val asked = unclear.flatMapTo(HashSet()) { it.lines }
        val askedUnits = unclear.flatMapTo(HashSet()) { it.units }
        openLines = openLines.filterTo(ArrayList()) { it !in asked }
        openUnits = openUnits.filterTo(ArrayList()) { it !in askedUnits }
        val similar = askAboutOtherRates(openLines, openUnits)
        val pairs = unclear.filter { it.reason == UnclearGroup.Reason.OTHER_RATE }
        openLines.removeAll(pairs.flatMapTo(HashSet()) { it.lines })
        openUnits.removeAll(pairs.flatMapTo(HashSet()) { it.units })

        askAboutBookedOnes(openLines, openUnits)
        val booked = unclear.filter { it.reason == UnclearGroup.Reason.OTHER_AMOUNT }
        openLines.removeAll(booked.flatMapTo(HashSet()) { it.lines })
        openUnits.removeAll(booked.flatMapTo(HashSet()) { it.units })

        val (before, missing) = openLines.partition { startDay != null && it.day < startDay }
        // What lies outside the time of the statement can't be on it, and what was checked right before it was on another one
        val onlyHere = openUnits.filter { it.day in firstDay..lastDay && !(isSettled(it) && it.day + NEAR.first < firstDay) }
        val doubts = Doubts(onlyHere.filterNot(::isSettled), similar).of(missing, unclear.flatMap { it.lines })
        return StatementMatch(
            found = found.sortedWith(compareByDescending<FoundLine> { it.line.day }.thenBy { it.line.index }),
            missing = missing.sortedWith(NEWEST_FIRST).map { MissingLine(it, doubts[it.index]) },
            onlyHere = onlyHere.sortedByDescending { it.day }.map { unit ->
                OnlyHere(unit, isAtEdge = unit.day > lastDay - NEAR.last || unit.day < firstDay - NEAR.first)
            },
            unclear = unclear.sortedByDescending { group -> group.lines.maxOf { it.day } },
            beforeStart = before.sortedWith(NEWEST_FIRST),
            doubts = doubts,
            startDay = startDay
        )
    }

    // What was found on an earlier statement

    /** Ticked, and from the time that was checked. A later line is about something else: the next bus ticket for example. */
    private fun isSettled(unit: OwnUnit): Boolean = checkedUntil != null && unit.isTicked && unit.day <= checkedUntil

    private fun canBe(line: BankLine, unit: OwnUnit): Boolean = !isSettled(unit) || line.day <= checkedUntil!!

    /**
     * Ticked in a time that nobody has called checked, and so early that it may have been for a line before this file. Or dated
     * right after the time that was checked: the bank can have a line some days earlier, so that it may have been for one of those.
     */
    private fun askAboutThoseFoundBefore(firstDay: Long) {
        val (doubtful, sure) = found.partition { (line, unit) ->
            val isEarly = unit.day < firstDay && line.day != unit.day
            val isRightAfter = checkedUntil != null && line.day > checkedUntil && unit.day <= checkedUntil - NEAR.first
            unit.isTicked && !isSettled(unit) && (isEarly || isRightAfter)
        }
        if (doubtful.isEmpty()) return
        found.clear()
        found += sure
        doubtful.mapTo(unclear) { UnclearGroup(UnclearGroup.Reason.FOUND_BEFORE, listOf(it.line), listOf(it.unit)) }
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
        if (openUnits.any { unit -> isSettled(unit) && openLines.any { !canBe(it, unit) && it.day - unit.day in NEAR } }) {
            return matchWithSettled(openLines, openUnits)
        }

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

    /**
     * The same where some transactions were found before and can't be later lines. Then the days alone don't say who is a
     * neighbour of whom, so each pair is looked at.
     */
    private fun matchWithSettled(lines: List<BankLine>, units: List<OwnUnit>): Pair<List<BankLine>, List<OwnUnit>> {
        if (lines.size.toLong() * units.size > MOST_PAIRS) {
            // Only a made-up file has so many of one amount
            val settled = units.filter(::isSettled)
            val (earlier, later) = lines.partition { it.day <= checkedUntil!! }
            val (restLines, restUnits) = matchSameAmount(earlier, settled)
            val rest = matchSameAmount((restLines + later).sortedBy { it.day }, units.filterNot(::isSettled))
            return rest.first to rest.second + restUnits
        }
        val linesOf = units.map { unit ->
            onStep()
            lines.indices.filter { lines[it].day - unit.day in NEAR && canBe(lines[it], unit) }
        }
        val unitsOf = List(lines.size) { ArrayList<Int>() }
        linesOf.forEachIndexed { unit, near -> near.forEach { unitsOf[it] += unit } }
        val lineOf = IntArray(units.size) { -1 }
        val unitOf = IntArray(lines.size) { -1 }
        fun findLine(unit: Int, seen: BooleanArray): Boolean = linesOf[unit].any { line ->
            if (seen[line]) return@any false
            seen[line] = true
            (unitOf[line] < 0 || findLine(unitOf[line], seen)).also {
                if (it) {
                    unitOf[line] = unit
                    lineOf[unit] = line
                }
            }
        }
        for (unit in units.indices) {
            onStep()
            findLine(unit, BooleanArray(lines.size))
        }

        // Whatever could change places with one that is left over is not certain, as above
        val isUnitInDoubt = BooleanArray(units.size)
        val isLineInDoubt = BooleanArray(lines.size)
        fun spread(partner: IntArray, neighbours: List<List<Int>>, marked: BooleanArray, others: BooleanArray, partnerOfOther: IntArray) {
            val waiting = ArrayDeque(partner.indices.filter { partner[it] < 0 })
            waiting.forEach { marked[it] = true }
            val seen = BooleanArray(others.size)
            while (waiting.isNotEmpty()) {
                for (other in neighbours[waiting.removeFirst()]) {
                    if (seen[other]) continue
                    seen[other] = true
                    others[other] = true
                    val next = partnerOfOther[other]
                    if (next >= 0 && !marked[next]) {
                        marked[next] = true
                        waiting += next
                    }
                }
            }
        }
        spread(unitOf, unitsOf, isLineInDoubt, isUnitInDoubt, lineOf)
        spread(lineOf, linesOf, isUnitInDoubt, isLineInDoubt, unitOf)

        val restLines = ArrayList<BankLine>()
        val restUnits = ArrayList<OwnUnit>()
        val isDone = BooleanArray(units.size)
        fun groupOf(first: Int): Pair<Set<Int>, Set<Int>> {
            val inUnits = linkedSetOf(first)
            val inLines = linkedSetOf<Int>()
            val waiting = ArrayDeque(listOf(first))
            while (waiting.isNotEmpty()) {
                val unit = waiting.removeFirst()
                for (line in linesOf[unit]) if (isLineInDoubt[line] == isUnitInDoubt[first] && inLines.add(line)) {
                    for (other in unitsOf[line]) if (isUnitInDoubt[other] == isUnitInDoubt[first] && inUnits.add(other)) waiting += other
                }
            }
            inUnits.forEach { isDone[it] = true }
            return inLines to inUnits
        }
        for (unit in units.indices) {
            if (isDone[unit]) continue
            val (inLines, inUnits) = groupOf(unit)
            val group = Together(inLines.sorted().map { lines[it] }, inUnits.sorted().map { units[it] })
            when {
                inLines.isEmpty() -> restUnits += group.units
                isUnitInDoubt[unit] || isForced(group) -> unclear += UnclearGroup(UnclearGroup.Reason.SAME_AMOUNT, group.lines, group.units)
                else -> inUnits.forEach { found += FoundLine(lines[lineOf[it]], units[it]) }
            }
        }
        lines.indices.filterTo(ArrayList()) { isLineInDoubt[it] && unitsOf[it].isEmpty() }.mapTo(restLines) { lines[it] }
        return restLines to restUnits
    }

    /** Names that only one line and one transaction share. The rest is matched without these two. */
    private fun matchByText(lines: List<BankLine>, units: List<OwnUnit>): Pair<List<BankLine>, List<OwnUnit>> {
        val comparisons = lines.size.toLong() * units.size
        if (comparisons == 1L || comparisons > MOST_TEXTS || comparisons > textsLeft) return lines to units
        textsLeft -= comparisons
        val linesOf = units.map { unit ->
            onStep()
            lines.filter { it.day - unit.day in NEAR && canBe(it, unit) && speakOfTheSame(it, unit) }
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
        ownTexts.getOrPut(unit) { evidence.Own(unit) }.isIn(textOf(line))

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
        val settled = units.filterTo(HashSet(), ::isSettled)
        askAboutFarOnesAmong(lines, units.filter { it !in settled })
        if (settled.isEmpty()) return
        val asked = unclear.flatMapTo(HashSet()) { it.lines }
        askAboutFarOnesAmong(lines.filter { it.day <= checkedUntil!! && it !in asked }, settled.toList())
    }

    private fun askAboutFarOnesAmong(lines: List<BankLine>, units: List<OwnUnit>) {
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
                (isForeign || unit in foreignUnits) && line.day - unit.day in NEAR && canBe(line, unit) && isSimilar(line.change, unit.change)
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

    // Payments that cost something else than planned

    /** How well a text fits a payment: by its name or an earlier line of the same payment, by its category, or not at all. */
    private enum class Agreement { NONE, CATEGORY, NAME }

    /** What a payment can be called by the bank. */
    private inner class Names(name: String, categoryNames: List<String>, private val source: String) {
        private val byName = evidence.Own(name)
        private val byCategory = evidence.Own(categoryNames)

        fun agreeWith(line: BankLine): Agreement {
            val bank = textOf(line)
            return when {
                byName.isIn(bank) || linesOfRules[source].orEmpty().any { evidence.areAlike(bank, textOf(it)) } -> Agreement.NAME
                byCategory.isIn(bank) -> Agreement.CATEGORY
                else -> Agreement.NONE
            }
        }
    }

    private fun textOf(line: BankLine) = texts.getOrPut(line) { TextEvidence.Bank(line) }

    /** Lines of this file that were found for payments of a rule, the one of last month for example. */
    private val linesOfRules: Map<String, List<BankLine>> by lazy {
        found.filter { it.unit.entries.size == 1 }.mapNotNull { pair -> pair.unit.entries.single().bookedBy?.let { it.ruleId to pair.line } }
            .groupBy({ it.first }, { it.second })
    }

    private fun isFarApart(first: BigDecimal, second: BigDecimal): Boolean =
        minOf(first.abs(), second.abs()) * FAR_TIMES < maxOf(first.abs(), second.abs())

    /** How far two amounts are from each other, seen from the planned one. */
    private fun distance(line: BankLine, planned: BigDecimal): BigDecimal = (line.change - planned).abs()

    /** What the app has booked by itself on its day, while the bank took another amount. */
    private fun askAboutBookedOnes(lines: List<BankLine>, units: List<OwnUnit>) {
        val booked = units.filter { unit -> unit.entries.size == 1 && unit.entries.single().let { it.bookedBy != null && !it.isFixed } && !unit.isTicked }
        if (booked.isEmpty() || lines.size.toLong() * booked.size > MOST_RATES) return
        val names = booked.associateWith { unit -> unit.entries.single().let { Names(it.text, it.bookedBy!!.categoryNames, it.bookedBy.ruleId) } }
        val linesOf = LinkedHashMap<OwnUnit, MutableList<BankLine>>()
        for (line in lines) {
            onStep()
            if (startDay != null && line.day < startDay) continue
            val best = booked.filter { line.day - it.day in FAR && it.change.signum() == line.change.signum() }
                .map { it to names.getValue(it).agreeWith(line) }
                .filter { (unit, agreement) -> agreement != Agreement.NONE && !isFarApart(line.change, unit.change) }
                .maxWithOrNull(compareBy<Pair<OwnUnit, Agreement>> { it.second }.thenByDescending { distance(line, it.first.change) })
                ?: continue
            linesOf.getOrPut(best.first) { ArrayList() } += line
        }
        linesOf.forEach { (unit, its) -> unclear += UnclearGroup(UnclearGroup.Reason.OTHER_AMOUNT, its.sortedBy { it.day }, listOf(unit)) }
    }

    private fun namesForeignCurrency(text: String): Boolean =
        foreignCodes.isNotEmpty() && text.cutTo(COMPARED_CHARACTERS).split(NO_LETTERS).any { it.length == 3 && it in foreignCodes }

    private fun isSimilar(first: BigDecimal, second: BigDecimal): Boolean = first.signum() == second.signum() &&
        (first - second).abs() <= second.abs().multiply(RATE_MARGIN).setScale(maxOf(2, second.scale()), RoundingMode.HALF_UP)

    private inner class Doubts(onlyHere: List<OwnUnit>, private val similar: Map<BankLine, OwnUnit>) {
        // By the amount and then by the day: of several on one day the first is as good as any other
        private val others = byDay(elsewhere) { it.day to it.change }
        /** Each is half of one transfer only, so it goes once it was named. */
        private val otherHalves = elsewhere.filter { it.canBeHalf }.groupBy { it.change.negate().stripTrailingZeros() }
            .mapValues { (_, same) -> same.groupByTo(HashMap()) { it.day } }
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

        /** For all lines by their place. Those that are certainly [missing] come first where only one can be a payment. */
        fun of(missing: List<BankLine>, unclear: List<BankLine>): Map<Int, Doubt> {
            val candidates = (missing + unclear).filter { startDay == null || it.day >= startDay }
            val payments = paymentsOfThisAmount(missing.filter { it in candidates }, unclear.filter { it in candidates })
            val taken = payments.values.toSet()
            val others = paymentsOfOtherAmounts(candidates.filter { it !in payments }, planned.filter { it !in taken })
            val bills = cardBillsAmong(candidates.filter { it !in payments && it !in others })
            val doubts = HashMap<Int, Doubt>()
            for (line in missing + unclear) {
                val doubt = payments[line]?.let { Doubt.Planned(it, others = alternativesTo(it, line)) } ?: others[line] ?: bills[line] ?: about(line)
                if (doubt != null) doubts[line.index] = doubt
            }
            return doubts
        }

        private val names = HashMap<String, Names>()

        private fun namesOf(payment: OpenPayment) = names.getOrPut(payment.source) { Names(payment.name, payment.categoryNames, payment.source) }

        /**
         * Each payment goes with one line. Of two plans with one price the name decides, and then the day. As many lines as possible
         * get a payment, and those that are certainly [missing] before the others.
         */
        private fun paymentsOfThisAmount(missing: List<BankLine>, unclear: List<BankLine>): Map<BankLine, OpenPayment> {
            val byAmount = planned.groupBy { it.change.stripTrailingZeros() }
            val lineOf = HashMap<OpenPayment, BankLine>()
            for (lines in listOf(missing, unclear)) {
                val pairs = ArrayList<Triple<BankLine, OpenPayment, Agreement>>()
                for (line in lines) {
                    onStep()
                    if (pairs.size > MOST_PAIRS) break
                    byAmount[line.change.stripTrailingZeros()].orEmpty().filter { line.day - it.day in FAR }.mapTo(pairs) { Triple(line, it, namesOf(it).agreeWith(line)) }
                }
                pairs.sortWith(compareByDescending<Triple<BankLine, OpenPayment, Agreement>> { it.third }.thenBy { abs(it.first.day - it.second.day) })
                val paymentsOf = pairs.groupBy({ it.first }, { it.second })
                val done = HashSet<BankLine>()
                for ((line, payment) in pairs) {
                    if (line !in done && payment !in lineOf) {
                        lineOf[payment] = line
                        done += line
                    }
                }
                // Whoever has a choice leaves the only one to somebody who hasn't
                fun make(line: BankLine, seen: HashSet<OpenPayment>): Boolean = paymentsOf[line].orEmpty().any { payment ->
                    seen.add(payment) && (lineOf[payment].let { it == null || it in done && make(it, seen) }).also { if (it) lineOf[payment] = line }
                }
                for (line in paymentsOf.keys) {
                    onStep()
                    if (line !in done && make(line, HashSet())) done += line
                }
            }
            return lineOf.entries.associate { (payment, line) -> line to payment }
        }

        /** What else a line could be, for whoever knows better: payments of this amount, or with a name that agrees. */
        private fun alternativesTo(chosen: OpenPayment, line: BankLine): List<OpenPayment> = planned.filter { payment ->
            payment != chosen && line.day - payment.day in FAR && payment.change.signum() == line.change.signum() &&
                (payment.change.compareTo(line.change) == 0 || (payment.most == null || line.change.abs() <= payment.most) && namesOf(payment).agreeWith(line) == Agreement.NAME)
        }.take(MOST_ALTERNATIVES)

        /** A bill for power is another one each time, so here the text has to speak for it. */
        private fun paymentsOfOtherAmounts(lines: List<BankLine>, open: List<OpenPayment>): Map<BankLine, Doubt> {
            if (open.isEmpty() || lines.size.toLong() * open.size > MOST_RATES) return emptyMap()
            val chosen = LinkedHashMap<BankLine, Pair<OpenPayment, Boolean>>()
            for (line in lines) {
                onStep()
                if (startDay != null && line.day < startDay) continue
                val fitting = open.filter { payment ->
                    line.day - payment.day in FAR && payment.change.signum() == line.change.signum() && (payment.most == null || line.change.abs() <= payment.most)
                }
                    // Of each rule only the date that is nearest
                    .groupBy { it.source }.map { (_, dates) -> dates.minBy { abs(line.day - it.day) } }
                    .map { it to namesOf(it).agreeWith(line) }
                    .filter { (payment, agreement) -> agreement == Agreement.NAME || agreement == Agreement.CATEGORY && !isFarApart(line.change, payment.change) }
                val best = fitting.maxOfOrNull { it.second } ?: continue
                val candidates = fitting.filter { it.second == best }.map { it.first }
                val nearest = candidates.minBy { distance(line, it.change) }
                chosen[line] = nearest to (candidates.size == 1 && !isFarApart(line.change, nearest.change))
            }
            val times = chosen.values.groupingBy { it.first.target }.eachCount()
            return chosen.mapValues { (line, choice) -> Doubt.Planned(choice.first, isLikely = choice.second && times[choice.first.target] == 1, others = alternativesTo(choice.first, line)) }
        }

        /** By what is due, or else by the name of the card. By the name only when a single line has it around that time. */
        private fun cardBillsAmong(lines: List<BankLine>): Map<BankLine, Doubt> {
            val bills = HashMap<BankLine, Doubt>()
            for (bill in cardBills) {
                onStep()
                val around = lines.filter { it.day in bill.days && it.change.signum() < 0 && it !in bills && (startDay == null || it.day >= startDay) }
                val name = evidence.Own(listOf(bill.cardName), takesGeneral = true)
                val line = around.firstOrNull { line -> bill.amounts.any { it.compareTo(line.change.negate()) == 0 } }
                    ?: around.singleOrNull { name.isIn(textOf(it)) }
                    ?: continue
                bills[line] = Doubt.CardBill(bill)
            }
            return bills
        }

        private fun about(line: BankLine): Doubt? {
            onStep()
            val change = line.change.stripTrailingZeros()
            if (line.isPending) return Doubt.Pending
            similar[line]?.let { return Doubt.Similar(it.ids.first()) }
            turned[change]?.nearest(line, FAR)?.let { return Doubt.OtherDirection(it.ids.first()) }
            otherHalves[change]?.let { byDay ->
                byDay.nearest(line, NEAR_HALF)?.let { halves ->
                    val half = halves.removeFirst()
                    if (halves.isEmpty()) byDay.remove(half.day)
                    return Doubt.OtherHalf(half.id)
                }
            }
            others[change]?.nearest(line, NEAR)?.let { return Doubt.OtherWallet(it.id) }
            // It was looked at once, and found nothing here, or was left out
            if (checkedUntil != null && line.day <= checkedUntil) return Doubt.CheckedBefore
            return Doubt.FirstDay.takeIf { line.day == startDay }
        }
    }

    companion object {
        /** How many days after the transaction here the bank can have it. Shorter than a week, so that what is paid every week stays apart. */
        private val NEAR = -2L..5L

        /** Possible, but nothing to rely on. */
        private val FAR = -5L..10L

        /** The two halves of a transfer were written down by hand, or booked by two banks. Either can be the later one. */
        private val NEAR_HALF = -5L..5L

        /** Nobody wonders about these. */
        private val CLOSE = -1L..2L
        private const val FEW = 4

        /** How far the rate of a bank or a card can be from the one the app has. */
        private val RATE_MARGIN = BigDecimal("0.05")

        /** Twice as much, or half of it, is no longer the bill that was expected. */
        private val FAR_TIMES = BigDecimal(2)

        // A file can be made to take forever. Beyond this there is no comparing of texts and rates
        private const val MOST_TEXTS = 40_000L
        private const val MOST_ALTERNATIVES = 5
        private const val MOST_PAIRS = 250_000L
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
