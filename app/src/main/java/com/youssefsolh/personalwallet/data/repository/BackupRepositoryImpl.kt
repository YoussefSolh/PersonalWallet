package com.youssefsolh.personalwallet.data.repository

import android.util.Log
import com.youssefsolh.personalwallet.data.local.BackupTimeStore
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.dao.BudgetDao
import com.youssefsolh.personalwallet.data.local.dao.CategoryDao
import com.youssefsolh.personalwallet.data.local.dao.CurrencyDao
import com.youssefsolh.personalwallet.data.local.dao.BelongingDao
import com.youssefsolh.personalwallet.data.local.dao.DebitCardDao
import com.youssefsolh.personalwallet.data.local.dao.LoanDao
import com.youssefsolh.personalwallet.data.local.dao.SavingsCircleDao
import com.youssefsolh.personalwallet.data.local.dao.PersonDebtDao
import com.youssefsolh.personalwallet.data.local.dao.RecurringTransactionDao
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.dao.WalletDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.remote.drive.DriveConnection
import com.youssefsolh.personalwallet.data.remote.drive.DriveFiles
import com.youssefsolh.personalwallet.data.remote.drive.DriveStorage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackedUpReminders
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.BackupFlaw
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.OtherAccount
import com.youssefsolh.personalwallet.domain.model.RecordKind
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.countedFrom
import com.youssefsolh.personalwallet.domain.util.isStorable
import com.youssefsolh.personalwallet.domain.util.mended
import com.youssefsolh.personalwallet.domain.util.requireStorableRates
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.resultWithinMemory
import com.youssefsolh.personalwallet.domain.util.withCurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.withDestinationAmounts
import com.youssefsolh.personalwallet.domain.util.withFreshIds
import com.youssefsolh.personalwallet.domain.util.withOpeningBalances
import com.youssefsolh.personalwallet.domain.util.withSoundAccounts
import com.youssefsolh.personalwallet.domain.util.withSoundCards
import com.youssefsolh.personalwallet.domain.util.withSoundParts
import com.youssefsolh.personalwallet.domain.util.withSoundRecords
import com.youssefsolh.personalwallet.domain.util.withTransactionCurrencies
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.mapLatest

@Singleton
class BackupRepositoryImpl @Inject constructor(
    private val walletDao: WalletDao,
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val currencyDao: CurrencyDao,
    private val budgetDao: BudgetDao,
    private val recurringTransactionDao: RecurringTransactionDao,
    private val personDebtDao: PersonDebtDao,
    private val attachmentDao: AttachmentDao,
    private val debitCardDao: DebitCardDao,
    private val savingsCircleDao: SavingsCircleDao,
    private val loanDao: LoanDao,
    private val belongingDao: BelongingDao,
    private val userDataRepository: UserDataRepository,
    private val driveFiles: DriveFiles,
    private val driveConnection: DriveConnection,
    private val owner: DataOwner,
    private val transactionRunner: TransactionRunner,
    private val backupTimeStore: BackupTimeStore,
    private val reminderStore: ReminderStore
) : BackupRepository {

    companion object {
        private const val TAG = "BackupRepository"
        private const val DAY_MILLIS = 24L * 60 * 60 * 1000

        /** So many transactions are written at a time. */
        private const val CHUNK = 500

        /** What everything was in before the app knew currencies. */
        private const val FIRST_CURRENCY = "USD"
    }

    override suspend fun createBackup(): Result<BackupData> = resultWithinMemory {
        // Settings belong to the phone, so only the data that is shown there comes with them
        val userId = owner.id()
        val backup = backupOf(userId).copy(reminders = BackedUpReminders.of(reminderStore.settings.first()))
        // Only for telling the user. A full phone is no reason to have no backup
        resultOf { backupTimeStore.setFlaws(userId, backup.flaws.size) }.onFailure { Log.w(TAG, "The flaws of a backup could not be noted", it) }
        backup
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeFlaws(): Flow<List<BackupFlaw>> = flow {
        val userId = owner.id()
        // Reading everything takes a while, so only when the last backup has said that there is something
        emitAll(backupTimeStore.flaws(userId).mapLatest { count -> if (count == 0) emptyList() else backupOf(userId).flaws })
    }

    private suspend fun backupOf(userId: String): BackupData {
        // One look at the database: a transaction saved half way through would be in the history
        // but not in the balance
        return transactionRunner.runInTransaction {
            // A row that nobody can make sense of is no reason to save none of the others
            val unreadable = ArrayList<BackupFlaw>()
            fun <R, T> List<R>.read(kind: RecordKind, toDomain: (R) -> T): List<T> = mapNotNull { row ->
                try {
                    toDomain(row)
                } catch (e: RuntimeException) {
                    Log.w(TAG, "A row could not be read: ${e.javaClass.simpleName}")
                    unreadable += BackupFlaw(kind, name = "", isLeftOut = true)
                    null
                }
            }
            val wallets = walletDao.getAllWalletsSync(userId).read(RecordKind.WALLET) { it.toDomain() }
            val transactions = transactionDao.getAllTransactions(userId).first().read(RecordKind.TRANSACTION) { it.toDomain() }
            val categories = categoryDao.getAllCategoriesIncludingDeleted(userId).first().read(RecordKind.CATEGORY) { it.toDomain() }
            val currencies = currencyDao.getAllCurrencies().first().read(RecordKind.CURRENCY) { it.toDomain() }

            val debts = personDebtDao.getDebts(userId).first().read(RecordKind.DEBT) { it.toDomain() }
            val circles = savingsCircleDao.getCircles(userId).first().read(RecordKind.CIRCLE) { it.toDomain() }
            val loans = loanDao.getLoans(userId).first().read(RecordKind.LOAN) { it.toDomain() }
            val belongings = belongingDao.getBelongings(userId).first().read(RecordKind.BELONGING) { it.toDomain() }
            // Of what was deleted the parts are still there, for bringing it back
            val debtIds = debts.mapTo(HashSet()) { it.id }
            val circleIds = circles.mapTo(HashSet()) { it.id }
            val loanIds = loans.mapTo(HashSet()) { it.id }
            val belongingIds = belongings.mapTo(HashSet()) { it.id }

            BackupData(
                wallets = wallets,
                transactions = transactions,
                categories = categories,
                currencies = currencies,
                budgets = budgetDao.getBudgets(userId).first().read(RecordKind.BUDGET) { it.toDomain() },
                recurring = recurringTransactionDao.getAll(userId).first().read(RecordKind.RECURRING) { it.toDomain() },
                personDebts = debts,
                debtPayments = personDebtDao.getPayments(userId).first().filter { it.debtId in debtIds }.read(RecordKind.DEBT) { it.toDomain() },
                attachments = attachmentDao.getAll(userId).first().read(RecordKind.PHOTO) { it.toDomain() },
                debitCards = debitCardDao.getAllIncludingDeleted(userId).first().read(RecordKind.DEBIT_CARD) { it.toDomain() },
                circles = circles,
                circleMembers = savingsCircleDao.getMembers(userId).first().filter { it.circleId in circleIds }.read(RecordKind.CIRCLE) { it.toDomain() },
                circlePayments = savingsCircleDao.getPayments(userId).first().filter { it.circleId in circleIds }.read(RecordKind.CIRCLE) { it.toDomain() },
                loans = loans,
                loanPayments = loanDao.getPayments(userId).first().filter { it.loanId in loanIds }.read(RecordKind.LOAN) { it.toDomain() },
                belongings = belongings,
                belongingValues = belongingDao.getValues(userId).first().filter { it.belongingId in belongingIds }.read(RecordKind.BELONGING) { it.toDomain() }
            ).let { it.copy(flaws = unreadable) }.mended()
        }
    }

    override suspend fun restoreBackup(backupData: BackupData): Result<Unit> = resultWithinMemory {
        BackupFormat.requireReadable(backupData.version)
        replaceUserData(owner.id(), backupData)
        backupTimeStore.releaseAutoBackup()
    }

    /**
     * All-or-nothing: a failure part way through leaves the existing data intact.
     *
     * The data that is there is not deleted but set aside under an owner of its own, where
     * no screen finds it, so that the restore can be undone. What restores before this one have
     * replaced moves one place further, so that they can be undone after it.
     *
     * The backup goes in under new ids. The data that is set aside often has the same ones, and
     * so can that of another account on this phone. And in a file they can be anything, while the
     * lists on the screens rely on ids that are not used for something else.
     */
    private suspend fun replaceUserData(userId: String, backupData: BackupData) {
        // Noted before the data is moved: replaced data without a time counts as expired
        val earlier = restores(userId)
        val reminders = backupData.reminders?.let { reminderStore.settings.first() }
        setRestores(userId, listOf(Restore(System.currentTimeMillis(), reminders?.let { BackedUpReminders.of(it) })) + earlier)
        var keptReplacedData = false
        try {
            replaceInTransaction(userId, backupData) { keptReplacedData = it }
        } catch (e: Throwable) {
            withContext(NonCancellable) { setRestores(userId, earlier) }
            throw e
        }
        if (!keptReplacedData) setRestores(userId, earlier)
        backupData.reminders?.let { setReminders(it) }
    }

    /** The data is where it belongs already. Reminders that can't be saved are no reason to say that it is not. */
    private suspend fun setReminders(reminders: BackedUpReminders) {
        resultOf { reminderStore.update(reminders::over) }.onFailure { Log.w(TAG, "The settings of the reminders could not be saved", it) }
    }

    private suspend fun replaceInTransaction(userId: String, data: BackupData, onKept: (Boolean) -> Unit) {
        val backupData = data.withCurrencyDecimals()
        transactionRunner.runInTransaction {
            addMissingCurrencies(backupData)
            val keptReplacedData = userDataRepository.hasRecords(userId)
            onKept(keptReplacedData)
            val backup = backupData.withSoundParts().withSoundRecords().withFreshIds()
                .withTransactionCurrencies()
                .withDestinationAmounts(currencyDao.getAllCurrencies().first().map { it.toDomain() })
                .withOpeningBalances()
                .withSoundCards()
                .withSoundAccounts()

            // Only the data that is shown; that of another account on this phone is untouched
            if (keptReplacedData) {
                val taken = listOf(userId) + placesInUse(userId)
                userDataRepository.deleteAllData(replacedDataId(taken.last()))
                // The oldest first, so that each finds an empty place
                for (place in taken.asReversed()) userDataRepository.moveData(listOf(place), replacedDataId(place))
            } else {
                // Nothing worth keeping: at most some categories
                userDataRepository.deleteAllData(userId)
            }

            backup.wallets.forEach { walletDao.insertWallet(it.toEntity(userId)) }
            backup.debitCards.forEach { debitCardDao.insert(it.toEntity(userId)) }
            backup.transactions.chunked(CHUNK).forEach { some -> transactionDao.insertTransactions(some.map { it.toEntity(userId) }) }

            // Built-in categories belong to nobody (userId = 'default') and already exist
            backup.categories.filterNot { it.isDefault }.forEach { categoryDao.insertCategory(it.toEntity(userId)) }
            backup.budgets.forEach { budgetDao.insertBudget(it.toEntity(userId)) }
            backup.recurring.forEach { recurringTransactionDao.insert(it.toEntity(userId)) }
            backup.personDebts.forEach { personDebtDao.insertDebt(it.toEntity(userId)) }
            backup.debtPayments.forEach { personDebtDao.insertPayment(it.toEntity(userId)) }
            backup.circles.forEach { savingsCircleDao.insertCircle(it.toEntity(userId)) }
            savingsCircleDao.insertMembers(backup.circleMembers.map { it.toEntity(userId) })
            savingsCircleDao.insertPayments(backup.circlePayments.map { it.toEntity(userId) })
            backup.loans.forEach { loanDao.insertLoan(it.toEntity(userId)) }
            loanDao.insertPayments(backup.loanPayments.map { it.toEntity(userId) })
            backup.belongings.forEach { belongingDao.insertBelonging(it.toEntity(userId)) }
            belongingDao.putValues(backup.belongingValues.map { it.toEntity(userId) })
            backup.attachments.forEach { attachmentDao.insert(it.toEntity(userId)) }
        }
    }

    /**
     * Where the data of [owner] is kept once a restore has replaced it. That is a place like any
     * other: what is there can have replaced data of its own, from the restore before.
     */
    private fun replacedDataId(owner: String) = UserDataRepository.REPLACED_PREFIX + owner

    /** Where there is something to bring back: from the last restore first, then from the one before it, and so on. */
    private suspend fun placesInUse(userId: String): List<String> = buildList {
        var place = replacedDataId(userId)
        while (userDataRepository.hasRecords(place)) {
            add(place)
            place = replacedDataId(place)
        }
    }

    /** When a restore was, and how the reminders were set before it, if it has changed that. */
    private class Restore(val time: Long, val remindersBefore: BackedUpReminders?)

    /** These restores, in the same order. Each is noted for whoever's data was replaced then. */
    private suspend fun restores(userId: String): List<Restore> = buildList {
        var owner = userId
        while (true) {
            val time = backupTimeStore.restoreTime(owner).first() ?: break
            add(Restore(time, backupTimeStore.remindersBefore(owner)?.let(::readReminders)))
            owner = replacedDataId(owner)
        }
    }

    private suspend fun setRestores(userId: String, restores: List<Restore>) {
        val owners = generateSequence(userId) { replacedDataId(it) }.take(restores.size + 1).toList()
        backupTimeStore.setRestoreTimes(
            times = owners.zip(restores.map { it.time } + null).toMap(),
            remindersBefore = owners.zip(restores.map { restore -> restore.remindersBefore?.let { Json.encodeToString(it) } }).toMap()
        )
    }

    private fun readReminders(text: String): BackedUpReminders? = try {
        Json.decodeFromString<BackedUpReminders>(text)
    } catch (e: SerializationException) {
        null
    }

    override fun observeUndoableRestore(): Flow<Long?> = flow {
        emitAll(backupTimeStore.restoreTime(owner.id()))
    }

    override suspend fun undoSetsReminders(): Boolean = backupTimeStore.remindersBefore(owner.id()) != null

    override suspend fun undoRestore(): Result<Unit> = resultOf {
        val userId = owner.id()
        val restores = restores(userId)
        var kept = 0
        val isDone = transactionRunner.runInTransaction {
            val places = placesInUse(userId)
            kept = places.size
            // The time of a restore is noted before it replaces anything. One without replaced data is from a
            // restore that was cut off, and undoing the one before it is not what anybody has asked for
            if (places.isEmpty() || restores.size > places.size) return@runInTransaction false
            userDataRepository.deleteAllData(userId)
            // Everything moves back by one place
            (listOf(userId) + places).zipWithNext { to, from -> userDataRepository.moveData(listOf(from), to) }
            true
        }
        if (isDone) restores.firstOrNull()?.remindersBefore?.let { setReminders(it) }
        setRestores(userId, if (isDone) restores.drop(1) else restores.takeLast(kept))
        if (!isDone) throw DomainException(DomainError.NOTHING_TO_UNDO, "The last restore has replaced nothing")
    }

    override suspend fun deleteExpiredReplacedData(now: Long) {
        // Of every owner: another account on this phone may have left some too
        // From the oldest restore to the last one, because only the last one leads to the others
        for (replacedId in userDataRepository.ownersOfReplacedData().sortedByDescending { it.length }) {
            val userId = replacedId.removePrefix(UserDataRepository.REPLACED_PREFIX)
            val restoredAt = backupTimeStore.restoreTime(userId).first()
            if (restoredAt != null && now - restoredAt < BackupRepository.KEEP_REPLACED_DATA_DAYS * DAY_MILLIS) continue
            if (userDataRepository.hasRecords(replacedDataId(replacedId))) continue
            // The time goes first: replaced data without one counts as expired, so what was cut off goes on next time
            backupTimeStore.setRestoreTime(userId, null)
            transactionRunner.runInTransaction { userDataRepository.deleteAllData(replacedId) }
        }
    }

    /**
     * Currencies are per device. A restore adds the ones this device lacks, and a rate where it has
     * none. It never changes a local rate; a second rate is added where there is none, but not put to use. Rates in the backup are relative to the backup's default
     * currency, so they are re-based on this device's default through a currency that both have:
     * the device's default if possible, any other if not.
     */
    private suspend fun addMissingCurrencies(backup: BackupData) {
        val backupCurrencies = backup.currencies.ifEmpty { currenciesOfWallets(backup) }
        val localDefaultCode = currencyDao.getDefaultCurrencySync()?.code
            ?: return startWith(backupCurrencies.ifEmpty { listOf(withoutRate(FIRST_CURRENCY)) })
        val shared = backupCurrencies
            .filter { it.hasRate }
            .sortedByDescending { it.code == localDefaultCode }
            .firstNotNullOfOrNull { inBackup ->
                currencyDao.getCurrencyByCode(inBackup.code)?.toDomain()
                    ?.takeIf { it.hasRate }
                    ?.let { local -> inBackup to local }
            }

        backupCurrencies.forEach { currency ->
            val local = currencyDao.getCurrencyByCode(currency.code)?.toDomain()
            // Counted from a currency this app has no rate for, there is none for this one either
            val counted = shared?.let { (there, here) -> currency.countedFrom(there, here) }
                ?: currency.copy(exchangeRateToDefault = BigDecimal.ZERO, secondRate = null, usesSecondRate = false)
            if (local?.hasRate == true) {
                // What amounts are converted with stays what it is here
                val second = counted.secondRate?.takeIf { !local.isDefault && !local.hasSecondRate && it.isStorable() }
                if (second != null) currencyDao.updateCurrency(local.copy(secondRate = second, usesSecondRate = false).toEntity())
                return@forEach
            }
            val rate = counted.exchangeRateToDefault
            val restored = (local ?: currency).copy(
                exchangeRateToDefault = rate,
                secondRate = counted.secondRate,
                usesSecondRate = counted.usesSecondRate,
                isDefault = false,
                isSystemCurrency = false,
                // Without a rate the next update from the internet may bring one
                isManualRate = currency.isManualRate && rate.signum() > 0,
                lastRateUpdate = null
            ).requireStorableRates().toEntity()
            if (local == null) currencyDao.insertCurrency(restored) else currencyDao.updateCurrency(restored)
        }
    }

    /**
     * The oldest backups hold no currencies. Their wallets tell which there have to be, the most
     * used one first, but not at what rates.
     */
    private fun currenciesOfWallets(backup: BackupData): List<Currency> =
        backup.wallets.groupingBy { it.currency }.eachCount().entries
            .sortedByDescending { it.value }
            .map { withoutRate(it.key) }

    private fun withoutRate(code: String): Currency {
        val known = CurrencyCatalog.find(code)
        return Currency(
            code = code,
            name = known?.name ?: code,
            symbol = known?.symbol ?: code,
            exchangeRateToDefault = BigDecimal.ZERO,
            decimals = CurrencyDecimals.of(code)
        )
    }

    /** An app that was not set up yet has no currency. It takes over those of a backup, with the same default and rates. */
    private suspend fun startWith(currencies: List<Currency>) {
        val default = currencies.firstOrNull { it.isDefault } ?: currencies.first()
        currencies.distinctBy { it.code }.forEach { currency ->
            val isDefault = currency.code == default.code
            currencyDao.insertCurrency(
                currency.copy(
                    exchangeRateToDefault = if (isDefault) BigDecimal.ONE else currency.exchangeRateToDefault,
                    isDefault = isDefault,
                    secondRate = currency.secondRate.takeUnless { isDefault },
                    usesSecondRate = currency.usesSecondRate && !isDefault
                ).toEntity()
            )
        }
    }

    override suspend fun deleteAllDriveBackups(): Result<Unit> = resultOf {
        DriveStorage(driveFiles, driveConnection, owner).deleteEverything()
        backupTimeStore.setLastBackupTime(owner.id(), null)
    }

    override suspend fun otherAccounts(): List<OtherAccount> {
        val shown = owner.id()
        return userDataRepository.lastChanges()
            .filterKeys { it != shown && !it.startsWith(UserDataRepository.REPLACED_PREFIX) && userDataRepository.hasRecords(it) }
            .map { (id, lastChange) -> OtherAccount(id, userDataRepository.countWallets(id), lastChange) }
            .sortedByDescending { it.lastChange }
    }

    override suspend fun createBackupOf(otherOwner: String): Result<BackupData> = resultWithinMemory { backupOf(otherOwner) }

    override suspend fun deleteDataOf(otherOwner: String): Result<Unit> = resultOf {
        require(otherOwner != owner.id()) { "This is the data that is shown" }
        transactionRunner.runInTransaction {
            (placesInUse(otherOwner) + replacedDataId(otherOwner) + otherOwner).forEach { userDataRepository.deleteAllData(it) }
        }
    }
}
