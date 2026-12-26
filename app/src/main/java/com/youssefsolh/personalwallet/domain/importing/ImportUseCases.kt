package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.AddCurrencyUseCase
import com.youssefsolh.personalwallet.domain.util.TagSpelling
import com.youssefsolh.personalwallet.domain.util.requireStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject

/** Looks up what the app has that matters for importing [FileContent]. */
class GetImportSurroundingsUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val categoryRepository: CategoryRepository,
    private val currencyRepository: CurrencyRepository,
    private val importRepository: ImportRepository
) {
    suspend operator fun invoke(content: FileContent): ImportSurroundings {
        val wallets = walletRepository.getAllWallets().first()
        val times = content.entries.map { it.time }
        return ImportSurroundings(
            wallets = wallets,
            categories = categoryRepository.getAllCategoriesIncludingDeleted().first(),
            currencies = currencyRepository.getAllCurrencies().first(),
            // A day more on both ends: the same day may have been saved with another time
            saved = if (times.isEmpty()) {
                emptyList()
            } else {
                importRepository.getEntriesBetween(times.min() - DAY_MILLIS, times.max() + DAY_MILLIS)
            }
        )
    }

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}

/**
 * Writes what an [ImportPlan] says: all of it, or nothing when something goes wrong or the user
 * stops it. Every balance is what the wallet started with and its transactions add up to.
 */
class SaveImportUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val categoryRepository: CategoryRepository,
    private val currencyRepository: CurrencyRepository,
    private val addCurrency: AddCurrencyUseCase,
    private val importRepository: ImportRepository,
    private val lastImportStore: LastImportStore,
    private val transactionRunner: TransactionRunner
) {
    /** [onStep] is told how much is done, from 0 to 1. */
    suspend operator fun invoke(plan: ImportPlan, app: SourceApp?, onStep: (Float) -> Unit = {}): Result<LastImport> = resultOf {
        val previous = lastImportStore.get()
        try {
            transactionRunner.runInTransaction { save(plan, app, onStep) }
        } catch (e: Throwable) {
            withContext(NonCancellable) { runCatching { lastImportStore.set(previous) } }
            throw e
        }
    }

    private suspend fun save(plan: ImportPlan, app: SourceApp?, onStep: (Float) -> Unit): LastImport {
        val now = System.currentTimeMillis()
        val importId = UUID.randomUUID().toString()

        // Read again: something may have changed while the user was looking at the preview
        val existing = plan.wallets.filter { it.wallet != null }.associate { wallet ->
            val planned = wallet.wallet!!
            val stored = walletRepository.getWalletById(planned.id)?.takeIf { it.currency == planned.currency }
            wallet.file to (stored ?: throw ImportException(ImportFailure.CHOICE_OUTDATED))
        }
        val known = categoryRepository.getAllCategoriesIncludingDeleted().first().filterNot { it.isDeleted }.associateBy { it.id }
        if (plan.categories.any { it.category != null && it.category.id !in known }) throw ImportException(ImportFailure.CHOICE_OUTDATED)

        val newCurrencies = plan.newCurrencies.filter { currencyRepository.getCurrencyByCode(it.code) == null }
        newCurrencies.forEach { addCurrency(it.copy(createdAt = now, updatedAt = now)).getOrThrow() }
        val currencies = currencyRepository.getAllCurrencies().first()

        val newWallets = createWallets(plan, now)
        val newCategories = createCategories(plan, known, isOwnFile = app == SourceApp.THIS_APP, now)
        val booking = Booking(
            importId = importId,
            now = now,
            wallets = existing + newWallets,
            categoryIds = plan.categories.associate { category ->
                category.use to ((category.choice as? CategoryChoice.Existing)?.categoryId ?: newCategories[category.use]?.id)
            },
            currencies = currencies,
            tagSpelling = TagSpelling(importRepository.getTags())
        )
        val chunks = plan.entries.chunked(CHUNK)
        chunks.forEachIndexed { index, chunk ->
            onStep(index.toFloat() / chunks.size)
            importRepository.insertTransactions(chunk.map(booking::transactionOf))
        }
        val startChanges = updateBalances(plan, existing, now)

        val import = LastImport(
            id = importId,
            time = now,
            count = plan.entries.size,
            app = app,
            newWalletIds = newWallets.values.map { it.id },
            startChanges = startChanges.mapValues { it.value.toPlainString() },
            newCategoryIds = newCategories.values.map { it.id },
            newCurrencyCodes = newCurrencies.map { it.code }
        )
        lastImportStore.set(import)
        onStep(1f)
        return import
    }

    private suspend fun createWallets(plan: ImportPlan, now: Long): Map<FileWallet, Wallet> {
        val created = LinkedHashMap<FileWallet, Wallet>()
        for (wallet in plan.wallets) {
            val choice = wallet.choice as? WalletChoice.Create ?: continue
            val opening = ImportPlanner.openingOf(choice, wallet.changeUntilToday)
            // The list of wallets is in the order they were created in
            val createdAt = now + created.size
            created[wallet.file] = Wallet(
                id = UUID.randomUUID().toString(),
                name = choice.name.trim(),
                balance = (opening + wallet.change).requireStorable(),
                openingBalance = opening.requireStorable(),
                currency = wallet.file.currency,
                createdAt = createdAt,
                updatedAt = createdAt
            ).also { walletRepository.insertWallet(it) }
        }
        return created
    }

    /** Parents come first, so that those below can refer to them. */
    private suspend fun createCategories(
        plan: ImportPlan,
        known: Map<String, Category>,
        isOwnFile: Boolean,
        now: Long
    ): Map<CategoryUse, Category> {
        val planned = plan.categories.associateBy { it.use }
        val created = LinkedHashMap<CategoryUse, Category>()
        for (category in plan.categories.filter { it.isNew }.sortedBy { it.use.parent != null }) {
            val parent = category.use.parent?.let { created[it] ?: planned[it]?.category }?.let { it.parentId?.let(known::get) ?: it }
            val text = category.use.category?.name ?: continue
            // In this app the icon is not a part of the name
            val name = if (isOwnFile) NameWithIcon(text, icon = null) else NameWithIcon.of(text)
            created[category.use] = Category(
                id = UUID.randomUUID().toString(),
                name = name.name,
                icon = name.icon ?: parent?.icon ?: DEFAULT_ICON,
                color = parent?.color ?: COLORS[created.size % COLORS.size],
                type = if (category.use.isIncome) TransactionType.INCOME else TransactionType.EXPENSE,
                isCustom = true,
                createdAt = now,
                updatedAt = now,
                parentId = parent?.id
            ).also { categoryRepository.insertCategory(it) }
        }
        return created
    }

    /** Returns by how much the start of the wallets that keep their balance has changed. */
    private suspend fun updateBalances(plan: ImportPlan, existing: Map<FileWallet, Wallet>, now: Long): Map<String, BigDecimal> {
        val startChanges = LinkedHashMap<String, BigDecimal>()
        // Several wallets of the file may have gone into one
        for (parts in plan.wallets.filter { it.file in existing }.groupBy { existing.getValue(it.file).id }.values) {
            val wallet = existing.getValue(parts.first().file)
            val change = parts.fold(BigDecimal.ZERO) { sum, part -> sum + part.change }
            // Where the balance was right before, the wallet must have started with as much less
            val keeping = parts.filter { it.keepsBalance }
            val startChange = keeping.fold(BigDecimal.ZERO) { sum, part -> sum - part.changeUntilToday }
            if (keeping.isNotEmpty()) startChanges[wallet.id] = startChange
            walletRepository.updateWallet(
                wallet.copy(
                    balance = (wallet.balance + change + startChange).requireStorable(),
                    openingBalance = (wallet.openingBalance + startChange).requireStorable(),
                    updatedAt = now
                )
            )
        }
        return startChanges
    }

    /** Turns entries into transactions. */
    private class Booking(
        private val importId: String,
        private val now: Long,
        private val wallets: Map<FileWallet, Wallet>,
        private val categoryIds: Map<CategoryUse, String?>,
        currencies: List<Currency>,
        private val tagSpelling: TagSpelling
    ) {
        private val byCode = currencies.associateBy { it.code }
        private val default = currencies.firstOrNull { it.isDefault }

        fun transactionOf(entry: FileEntry): Transaction {
            // Null when somebody else has paid. The debt to them is not in the file
            val wallet = if (entry.isPaidByOthers) null else wallets.getValue(entry.wallet)
            val code = wallet?.currency ?: entry.wallet.currency
            val isIn = entry.kind == EntryKind.INCOME || entry.kind == EntryKind.BALANCE_UP
            val toWallet = if (entry.kind == EntryKind.TRANSFER) wallets.getValue(entry.toWallet!!) else wallet.takeIf { isIn }
            val currency = byCode[code]
            val inDefault = default?.let { currency?.convert(entry.amount, it) }
            return Transaction(
                id = UUID.randomUUID().toString(),
                amount = entry.amount,
                type = when (entry.kind) {
                    EntryKind.TRANSFER -> TransactionType.TRANSFER
                    else -> if (isIn) TransactionType.INCOME else TransactionType.EXPENSE
                },
                description = entry.description,
                categoryId = categoryOf(entry),
                fromWalletId = wallet?.id.takeUnless { isIn },
                toWalletId = toWallet?.id,
                timestamp = entry.time,
                createdAt = now,
                updatedAt = now,
                originalCurrency = code,
                defaultCurrency = default?.code ?: code,
                amountInDefaultCurrency = inDefault ?: BigDecimal.ZERO,
                // Zero when there is no rate, so that nobody takes the amount for one in the default currency
                exchangeRate = if (inDefault == null || currency == null) BigDecimal.ZERO else currency.rateInUse,
                destinationAmount = if (entry.kind == EntryKind.TRANSFER) entry.receivedAmount ?: entry.amount else null,
                importId = importId,
                tags = tagSpelling.of(entry.tags),
                parts = entry.parts.map { TransactionPart(categoryOf(entry.copy(category = it.category)), it.amount, it.note) },
                // In a wallet it is an ordinary expense without the debts of the friends. What was lent is a correction of the balance
                sharedTotal = entry.sharedTotal.takeIf { entry.isPaidByOthers }
            ).requireStorable()
        }

        private fun categoryOf(entry: FileEntry): String = when (entry.kind) {
            EntryKind.TRANSFER -> SystemCategories.TRANSFER
            EntryKind.BALANCE_UP -> SystemCategories.ADJUSTMENT_INCOME
            EntryKind.BALANCE_DOWN -> SystemCategories.ADJUSTMENT_EXPENSE
            EntryKind.INCOME, EntryKind.EXPENSE ->
                checkNotNull(categoryIds[CategoryUse(entry.category, entry.kind == EntryKind.INCOME)]) { "An entry without a category" }
        }
    }

    private companion object {
        const val CHUNK = 500
        const val DEFAULT_ICON = "📌"

        /** Some of the colours that the form for categories offers. */
        val COLORS = listOf("#2196F3", "#FF9800", "#4CAF50", "#E91E63", "#009688", "#673AB7", "#795548", "#00BCD4", "#FF5722", "#607D8B")
    }
}

/** The last import as far as it can be undone. */
data class UndoableImport(val import: LastImport, val state: ImportState)

/** What undoing an import did. */
data class UndoneImport(
    /** How many transactions are gone. */
    val count: Int,
    /** Wallets that came with the import and stay, because the user has used them since. */
    val stayingWallets: List<String>
)

/**
 * Takes the last import back as a whole: its transactions, and the wallets, categories and
 * currencies it brought, as far as nothing else uses them by now.
 */
class UndoImportUseCase @Inject constructor(
    private val walletRepository: WalletRepository,
    private val importRepository: ImportRepository,
    private val lastImportStore: LastImportStore,
    private val transactionRunner: TransactionRunner
) {
    /** The import that [invoke] would take back, or null when there is none. */
    suspend fun find(): UndoableImport? {
        val import = lastImportStore.get() ?: return null
        val state = importRepository.getStateOf(import.id) ?: return null
        // A backup that was restored brings its transactions with it, but its wallets are others
        return UndoableImport(import, state).takeIf { importRepository.hasWallets(import.newWalletIds + import.startChanges.keys) }
    }

    suspend operator fun invoke(importId: String): Result<UndoneImport> = resultOf {
        val undone = transactionRunner.runInTransaction {
            val import = find()?.import?.takeIf { it.id == importId } ?: throw ImportException(ImportFailure.UNDO_NOT_POSSIBLE)
            val entries = importRepository.getEntriesOf(import.id)
            importRepository.deleteEntriesOf(import.id)
            importRepository.deleteUnusedWallets(import.newWalletIds)
            val staying = updateBalances(import, entries)
            importRepository.deleteUnusedCategories(import.newCategoryIds)
            importRepository.deleteUnusedCurrencies(import.newCurrencyCodes)
            UndoneImport(entries.size, staying)
        }
        // Should this fail, nothing is wrong: an import without transactions is not offered any more
        resultOf { lastImportStore.set(null) }
        undone
    }

    /** Returns the names of the wallets that came with the import and are still there. */
    private suspend fun updateBalances(import: LastImport, entries: List<SavedEntry>): List<String> {
        val now = System.currentTimeMillis()
        val staying = ArrayList<String>()
        val imported = import.newWalletIds.toSet()
        val changes = entries.changes()
        // What was still to come on the day of the import was no part of a balance, and is taken back
        val zone = TimeZone.getDefault()
        val untilThen = entries.filter { localDay(it.time, zone) <= localDay(import.time, zone) }.changes()
        // A wallet that kept its balance starts again with what it had, whatever has become of the transactions
        // since. One that came with the import, and that the user goes on using, keeps the balance it has
        val startChanges = untilThen.filterKeys { it in imported } + import.startChanges.mapValues { BigDecimal(it.value).negate() }
        for (id in changes.keys + imported + startChanges.keys) {
            val wallet = walletRepository.getWalletById(id) ?: continue
            if (id in imported) staying.add(wallet.name)
            val change = changes[id] ?: BigDecimal.ZERO
            val startChange = startChanges[id] ?: BigDecimal.ZERO
            if (change.signum() == 0 && startChange.signum() == 0) continue
            walletRepository.updateWallet(
                wallet.copy(
                    balance = (wallet.balance - change + startChange).requireStorable(),
                    openingBalance = (wallet.openingBalance + startChange).requireStorable(),
                    updatedAt = now
                )
            )
        }
        return staying
    }
}
