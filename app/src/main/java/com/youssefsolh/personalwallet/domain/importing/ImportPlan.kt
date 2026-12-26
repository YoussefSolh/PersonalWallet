package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import java.math.BigDecimal

/** What the app has before the import, as far as it matters for it. */
class ImportSurroundings(
    val wallets: List<Wallet>,
    val categories: List<Category>,
    val currencies: List<Currency>,
    /** The transactions of the days that the file is about. */
    val saved: List<SavedEntry>
)

/** A wallet of the file and what will become of it. */
class WalletPlan(
    val file: FileWallet,
    /** Null when only the user can tell. */
    val choice: WalletChoice?,
    /** How many entries of the file are about it. */
    val count: Int,
    /** The wallet it is, when the user has it. */
    val wallet: Wallet?,
    /** The wallets it could be. */
    val candidates: List<Wallet>,
    /** What the entries that will be imported change in it. */
    val change: BigDecimal,
    /** The same for the entries up to today, which is what a balance of today is made of. */
    val changeUntilToday: BigDecimal,
    /** The balance after the import, once it is known what becomes of the wallet. */
    val balance: BigDecimal?,
    /** The newest balance that the file itself has for it. */
    val statedBalance: BigDecimal?,
    /** What it would be as a new wallet, as far as the file tells. */
    val asNew: WalletChoice.Create
) {
    val isNew: Boolean get() = choice is WalletChoice.Create
    val keepsBalance: Boolean get() = (choice as? WalletChoice.Existing)?.keepsBalance == true

    /** The balance after the import, should the user see it the other way: that it is right already, or that the entries are missing in it. */
    fun balanceIf(keeps: Boolean): BigDecimal? = when {
        balance == null || keeps == keepsBalance -> balance
        keeps -> balance - changeUntilToday
        else -> balance + changeUntilToday
    }

    /** A wallet needs a name. */
    val isDecided: Boolean get() = choice != null && (choice as? WalletChoice.Create)?.name?.isNotBlank() != false
}

/** A category of the file and what will become of it. */
class CategoryPlan(
    val use: CategoryUse,
    val choice: CategoryChoice,
    /** How many entries it has. A category may have none and is only there for those below it. */
    val count: Int,
    /** The category it is, when the app has it. */
    val category: Category?
) {
    val isNew: Boolean get() = choice == CategoryChoice.Create
}

/** Everything an import would do. Nothing of it is written yet. */
class ImportPlan(
    val wallets: List<WalletPlan>,
    /** Each followed by those below it. */
    val categories: List<CategoryPlan>,
    /** Currencies the app does not have yet. They have no exchange rate. */
    val newCurrencies: List<Currency>,
    /** What will be imported, in the order of the file. A transfer to a wallet that is left out is a change of the balance here. */
    val entries: List<FileEntry>,
    /** What the app seems to have already. It is left out unless the user wants it. */
    val duplicates: List<FileEntry>,
    /** What is dated after today. It is left out unless the user wants it. */
    val future: List<FileEntry>,
    /** Left out with a wallet or a category. */
    val leftOutCount: Int
) {
    val incomeCount: Int = entries.count { it.kind == EntryKind.INCOME }
    val expenseCount: Int = entries.count { it.kind == EntryKind.EXPENSE }
    val transferCount: Int = entries.count { it.kind == EntryKind.TRANSFER }
    val balanceCount: Int = entries.size - incomeCount - expenseCount - transferCount

    /** Shared with friends in the app that wrote the file. The debts that go with that are not in it. */
    val sharedCount: Int = entries.count { it.sharedTotal != null }
    val firstTime: Long? = entries.minOfOrNull { it.time }
    val lastTime: Long? = entries.maxOfOrNull { it.time }

    /** Whether nothing is left for the user to decide, and there is something to import. */
    val isReady: Boolean get() = entries.isNotEmpty() && wallets.all { it.isDecided }
}
