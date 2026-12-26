package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.withNote
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.everyday
import java.math.BigDecimal
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/**
 * Works out what importing [content] would do to the wallets and categories in [surroundings].
 * The user's choices come on top of what the planner suggests, and can change as often as they like.
 */
class ImportPlanner(
    private val content: FileContent,
    private val reading: FileReading,
    private val surroundings: ImportSurroundings,
    builtInNames: Map<String, Set<String>>,
    /** For naming the wallet of a file that holds only one and does not say which. */
    fileName: String,
    now: Long,
    zone: TimeZone = TimeZone.getDefault(),
    private val locale: Locale = Locale.getDefault()
) {
    private val isOwnFile = reading.app == SourceApp.THIS_APP
    private val matcher = CategoryMatcher(surroundings.categories, builtInNames, isExact = isOwnFile)
    private val known = KnownEntries(surroundings.saved, zone)
    private val today = localDay(now, zone)
    private val isFuture = BooleanArray(content.entries.size) { localDay(content.entries[it].time, zone) > today }
    private val currencies = surroundings.currencies.associateBy { it.code }

    /** Savings goals are filled by transfers only, so nothing is imported into them. */
    private val walletsById = surroundings.wallets.everyday().associateBy { it.id }
    private val accountName = NameFromFile.of(fileName)

    /** The wallets of the file with the number of their entries, in the order they turn up. */
    private val fileWallets: Map<FileWallet, Int> = LinkedHashMap<FileWallet, Int>().apply {
        for (entry in content.entries) {
            if (entry.isPaidByOthers) continue
            put(entry.wallet, (get(entry.wallet) ?: 0) + 1)
            entry.toWallet?.let { put(it, (get(it) ?: 0) + 1) }
        }
    }
    private val byName: Map<String, List<FileWallet>> = fileWallets.keys.groupBy { it.name }

    init {
        // With this many, the column holds something else, and there is no point in looking any further
        if (fileWallets.size > ImportLimits.MAX_NEW_WALLETS + walletsById.size) throw ImportException(ImportFailure.TOO_MANY_WALLETS)
    }

    private val candidates: Map<FileWallet, List<Wallet>> = fileWallets.keys.associateWith { file ->
        // Where the file does not say what the amounts are in, they are in whatever the wallet is in
        walletsById.values.filter { !reading.isCurrencyKnown || it.currency == file.currency }
    }
    private val walletSuggestions: Map<FileWallet, WalletChoice?> = fileWallets.keys.associateWith(::suggestWallet)

    /** Two plans may be made at the same time: one with a choice, and one for a choice the user only thinks about. */
    private val categorySuggestions = ConcurrentHashMap<CategoryUse, CategoryChoice>()

    /** The categories of the app that an entry can go into. */
    val selectableCategories: List<Category> get() = matcher.categories.values.toList()

    /** For telling what a category is mostly used for. */
    private val useCounts: Map<CategoryUse, Int> = HashMap<CategoryUse, Int>().apply {
        for (entry in content.entries) for (use in usesOf(entry)) put(use, (get(use) ?: 0) + 1)
    }

    init {
        val isTooMany = useCounts.size > 2 * (ImportLimits.MAX_NEW_CATEGORIES + matcher.categories.size) ||
            useCounts.keys.count { it.category != null && suggestCategory(it) == CategoryChoice.Create } > ImportLimits.MAX_NEW_CATEGORIES
        if (isTooMany) throw ImportException(ImportFailure.TOO_MANY_CATEGORIES)
    }

    fun plan(choices: ImportChoices): ImportPlan {
        val walletChoices = HashMap<FileWallet, WalletChoice?>()
        for (file in fileWallets.keys) {
            val chosen = choices.wallets[file]
            // What was chosen before the file was read in another way may not be there any more
            val isPossible = chosen !is WalletChoice.Existing || candidates.getValue(file).any { it.id == chosen.walletId }
            walletChoices[file] = if (chosen != null && isPossible) chosen else walletSuggestions[file]
        }

        val search = known.Search()
        val entries = ArrayList<FileEntry>(content.entries.size)
        val duplicates = ArrayList<FileEntry>()
        val future = ArrayList<FileEntry>()
        var leftOut = 0
        val counts = LinkedHashMap<CategoryUse, Int>()
        val past = HashMap<FileWallet, BigDecimal>()
        val total = HashMap<FileWallet, BigDecimal>()

        content.entries.forEachIndexed { index, original ->
            val settled = settle(original, walletChoices)
            if (settled == null) {
                leftOut++
                return@forEachIndexed
            }
            if (isFuture[index]) {
                future.add(settled)
                if (!choices.withFuture) return@forEachIndexed
            }
            if (search.has(settled, changesOfExisting(settled, walletChoices))) {
                duplicates.add(settled)
                if (!choices.withDuplicates) return@forEachIndexed
            }
            val uses = usesOf(settled)
            uses.forEach { counts[it] = (counts[it] ?: 0) + 1 }
            val entry = settled.without(uses.filter { choiceFor(it, choices) == CategoryChoice.LeaveOut })
            if (entry == null) {
                leftOut++
                return@forEachIndexed
            }
            entries.add(entry)
            entry.forEachChange { wallet, change ->
                total[wallet] = (total[wallet] ?: BigDecimal.ZERO) + change
                if (!isFuture[index]) past[wallet] = (past[wallet] ?: BigDecimal.ZERO) + change
            }
        }

        val wallets = planWallets(walletChoices, past, total)
        return ImportPlan(
            wallets = wallets,
            categories = planCategories(counts, choices),
            newCurrencies = newCurrencies(wallets, entries),
            entries = entries,
            duplicates = duplicates,
            future = future,
            leftOutCount = leftOut
        )
    }

    // Wallets

    private fun suggestWallet(file: FileWallet): WalletChoice? {
        val name = file.name.ifEmpty { if (reading.app == SourceApp.MY_EXPENSES) accountName else "" }
        val possible = candidates.getValue(file)
        // Only the user can tell which of their wallets a nameless file is about
        if (name.isEmpty()) return newWallet(file).takeIf { possible.isEmpty() }
        val folded = name.fold()
        val match = possible.firstOrNull { it.name == name } ?: possible.firstOrNull { it.name.fold() == folded && folded.isNotEmpty() }
        return if (match != null) WalletChoice.Existing(match.id) else newWallet(file)
    }

    private fun newWallet(file: FileWallet): WalletChoice.Create {
        val name = file.name.ifEmpty { accountName }
        // One name with two currencies becomes two wallets. The one with more entries keeps the name
        val isMain = byName.getValue(file.name).maxBy { fileWallets.getValue(it) } == file
        return WalletChoice.Create(if (isMain) name else "$name (${file.currency})", content.balances[file])
    }

    /** The entry as it is after the wallets have been chosen, or null when nothing of it is left. */
    private fun settle(entry: FileEntry, choices: Map<FileWallet, WalletChoice?>): FileEntry? {
        val isOut = choices[entry.wallet] == WalletChoice.LeaveOut
        val to = entry.toWallet ?: return entry.takeUnless { isOut }
        val isToOut = choices[to] == WalletChoice.LeaveOut
        val target = (choices[entry.wallet] as? WalletChoice.Existing)?.walletId
        if ((isOut && isToOut) || (target != null && target == (choices[to] as? WalletChoice.Existing)?.walletId)) return null
        if (isOut) {
            // Money still arrived in the other wallet
            return entry.copy(
                kind = EntryKind.BALANCE_UP, amount = entry.receivedAmount ?: entry.amount, wallet = to, toWallet = null, receivedAmount = null
            )
        }
        fun without() = entry.copy(kind = EntryKind.BALANCE_DOWN, toWallet = null, receivedAmount = null)
        if (isToOut) return without()

        val from = currencyOf(entry.wallet, choices)
        val into = currencyOf(to, choices)
        if (from == into || entry.receivedAmount != null) return entry
        // The file does not say what arrived, and the wallets the user chose have different currencies
        val received = currencies[into]?.let { currencies[from]?.convert(entry.amount, it) }?.takeIf { it.signum() > 0 } ?: return without()
        return entry.copy(receivedAmount = received)
    }

    private fun currencyOf(file: FileWallet, choices: Map<FileWallet, WalletChoice?>): String =
        (choices[file] as? WalletChoice.Existing)?.let { walletsById[it.walletId]?.currency } ?: file.currency

    private fun changesOfExisting(entry: FileEntry, choices: Map<FileWallet, WalletChoice?>): List<Pair<String, BigDecimal>> {
        if (walletsById.isEmpty()) return emptyList()
        val changes = ArrayList<Pair<String, BigDecimal>>(2)
        entry.forEachChange { wallet, change -> (choices[wallet] as? WalletChoice.Existing)?.let { changes.add(it.walletId to change) } }
        return changes
    }

    private fun planWallets(
        choices: Map<FileWallet, WalletChoice?>,
        past: Map<FileWallet, BigDecimal>,
        total: Map<FileWallet, BigDecimal>
    ): List<WalletPlan> {
        fun changeOf(file: FileWallet) = total[file] ?: BigDecimal.ZERO
        fun changeUntilTodayOf(file: FileWallet) = past[file] ?: BigDecimal.ZERO
        val settled = choices.mapValues { (file, choice) ->
            if (choice is WalletChoice.Existing && choice.keepsBalance == null) {
                choice.copy(keepsBalance = keepsBalance(file, choice, changeOf(file)))
            } else {
                choice
            }
        }
        // Several wallets of the file may go into one
        val changes = HashMap<String, BigDecimal>()
        for ((file, choice) in settled) {
            if (choice !is WalletChoice.Existing) continue
            val change = if (choice.keepsBalance == true) changeOf(file) - changeUntilTodayOf(file) else changeOf(file)
            changes[choice.walletId] = (changes[choice.walletId] ?: BigDecimal.ZERO) + change
        }
        return fileWallets.map { (file, count) ->
            val choice = settled[file]
            val wallet = (choice as? WalletChoice.Existing)?.let { walletsById[it.walletId] }
            WalletPlan(
                file = file,
                choice = choice,
                count = count,
                wallet = wallet,
                candidates = candidates.getValue(file),
                change = changeOf(file),
                changeUntilToday = changeUntilTodayOf(file),
                balance = when {
                    wallet != null -> wallet.balance + changes.getValue(wallet.id)
                    choice is WalletChoice.Create -> openingOf(choice, changeUntilTodayOf(file)) + changeOf(file)
                    else -> null
                },
                statedBalance = content.balances[file],
                asNew = newWallet(file)
            )
        }
    }

    /** The balance stays as it is, unless the file says that the entries lead on from there. */
    private fun keepsBalance(file: FileWallet, choice: WalletChoice.Existing, change: BigDecimal): Boolean {
        val stated = content.balances[file] ?: return true
        return change.signum() == 0 || (walletsById.getValue(choice.walletId).balance + change).compareTo(stated) != 0
    }

    // Categories

    /** Each category of an entry once. A transfer has none. */
    private fun usesOf(entry: FileEntry): List<CategoryUse> {
        if (entry.kind != EntryKind.INCOME && entry.kind != EntryKind.EXPENSE) return emptyList()
        val isIncome = entry.kind == EntryKind.INCOME
        if (entry.parts.isEmpty()) return listOf(CategoryUse(entry.category, isIncome))
        return entry.parts.map { CategoryUse(it.category, isIncome) }.distinct()
    }

    /** What remains when some categories are not to be imported: maybe some of its parts, or null. */
    private fun FileEntry.without(uses: List<CategoryUse>): FileEntry? {
        if (uses.isEmpty()) return this
        val rest = parts.filter { part -> uses.none { it.category == part.category } }
        val first = rest.firstOrNull() ?: return null
        if (rest.size == 1) return copy(amount = first.amount, category = first.category, description = withNote(description, first.note), parts = rest.drop(1))
        return copy(amount = rest.fold(BigDecimal.ZERO) { sum, part -> sum + part.amount }, category = first.category, parts = rest)
    }

    private fun typeOf(use: CategoryUse) = if (use.isIncome) TransactionType.INCOME else TransactionType.EXPENSE

    private fun suggestCategory(use: CategoryUse): CategoryChoice = categorySuggestions.getOrPut(use) {
        val category = use.category ?: return@getOrPut CategoryChoice.Existing(if (use.isIncome) OTHER_INCOME else OTHER_EXPENSE)
        matcher.find(category, typeOf(use))?.let { return@getOrPut CategoryChoice.Existing(it.id) }
        if (isOwnFile) return@getOrPut CategoryChoice.Create
        if (matcher.saysNothing(category)) {
            val parent = suggestCategory(CategoryUse(FileCategory(category.parent!!), use.isIncome))
            if (parent is CategoryChoice.Existing) return@getOrPut parent
        }
        // Money back for groceries is no income from groceries
        val opposite = useCounts[use.copy(isIncome = !use.isIncome)] ?: 0
        if (opposite > (useCounts[use] ?: 0)) existing(if (use.isIncome) REFUND else OTHER_EXPENSE)?.let { return@getOrPut it }
        CategoryChoice.Create
    }

    private fun existing(id: String): CategoryChoice? = if (id in matcher.categories) CategoryChoice.Existing(id) else null

    private fun choiceFor(use: CategoryUse, choices: ImportChoices): CategoryChoice {
        val chosen = choices.categories[use]
        val isPossible = chosen !is CategoryChoice.Existing || matcher.categories[chosen.categoryId]?.type == typeOf(use)
        return if (chosen != null && isPossible) chosen else suggestCategory(use)
    }

    private fun planCategories(counts: Map<CategoryUse, Int>, choices: ImportChoices): List<CategoryPlan> {
        fun planOf(use: CategoryUse): CategoryPlan {
            val choice = choiceFor(use, choices)
            return CategoryPlan(use, choice, counts[use] ?: 0, (choice as? CategoryChoice.Existing)?.let { matcher.categories[it.categoryId] })
        }
        // A new category goes below the one it had above it, which may have no entries of its own
        val plans = counts.keys.associateWithTo(LinkedHashMap(), ::planOf)
        for (plan in plans.values.toList()) {
            val parent = plan.use.parent ?: continue
            if (plan.isNew && parent !in plans) plans[parent] = planOf(parent)
        }
        val children = plans.values.filter { it.use.parent in plans }.groupBy { it.use.parent }
        fun weight(plan: CategoryPlan) = plan.count + children[plan.use].orEmpty().sumOf { it.count }
        return plans.values.filter { it.use.parent !in plans }
            .sortedWith(compareBy<CategoryPlan> { it.use.isIncome }.thenByDescending(::weight).thenBy { it.use.category == null })
            .flatMap { plan -> listOf(plan) + children[plan.use].orEmpty().sortedByDescending { it.count } }
    }

    // Currencies

    /** The most used one comes first: in an app without any currency it becomes the default. */
    private fun newCurrencies(wallets: List<WalletPlan>, entries: List<FileEntry>): List<Currency> {
        val uses = LinkedHashMap<String, Int>()
        for (wallet in wallets) if (wallet.isNew) uses[wallet.file.currency] = (uses[wallet.file.currency] ?: 0) + wallet.count
        // These are in no wallet
        for (entry in entries) if (entry.isPaidByOthers) uses[entry.wallet.currency] = (uses[entry.wallet.currency] ?: 0) + 1
        return uses.filterKeys { it !in currencies }.entries.sortedByDescending { it.value }.map { newCurrency(it.key) }
    }

    private fun newCurrency(code: String): Currency {
        val known = CurrencyCatalog.find(code, locale)
        return Currency(
            code = code,
            name = known?.name ?: code,
            symbol = known?.symbol ?: code,
            // Nobody has entered one yet
            exchangeRateToDefault = BigDecimal.ZERO,
            decimals = known?.decimals ?: CurrencyDecimals.of(code)
        )
    }

    companion object {
        /** What a new wallet starts with. Entries still to come are not in the balance of today. */
        fun openingOf(wallet: WalletChoice.Create, changeUntilToday: BigDecimal): BigDecimal =
            if (wallet.balanceToday == null) BigDecimal.ZERO else wallet.balanceToday - changeUntilToday

        const val OTHER_INCOME = "income_other"
        const val OTHER_EXPENSE = "expense_other"
        const val REFUND = "income_refund"
    }
}

/** The use of the category above, or null when it stands on its own. */
internal val CategoryUse.parent: CategoryUse?
    get() = category?.parent?.let { CategoryUse(FileCategory(it), isIncome) }

/** What the entry changes in the wallets of the file. */
internal inline fun FileEntry.forEachChange(action: (wallet: FileWallet, change: BigDecimal) -> Unit) {
    if (isPaidByOthers) return
    when (kind) {
        EntryKind.INCOME, EntryKind.BALANCE_UP -> action(wallet, amount)
        EntryKind.EXPENSE, EntryKind.BALANCE_DOWN -> action(wallet, amount.negate())
        EntryKind.TRANSFER -> {
            action(wallet, amount.negate())
            action(toWallet!!, receivedAmount ?: amount)
        }
    }
}

/** The name of the account that a file is named after: "Savings-20260315-103000.csv" is "Savings". */
internal object NameFromFile {
    private val EXTENSION = Regex("\\.[A-Za-z]{2,5}$")
    private val DATE_AND_TIME = Regex("[ _-]*\\d{8}([ _-]?\\d{4,6})?$")
    private val COPY = Regex(" ?\\(\\d+\\)$")

    fun of(fileName: String): String {
        val bare = fileName.replace(EXTENSION, "").replace(COPY, "").trim()
        return bare.replace(DATE_AND_TIME, "").replace('_', ' ').trim().ifEmpty { bare }.cutTo(Limits.NAME_LENGTH)
    }
}
