package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.model.BigDecimalSerializer
import kotlinx.serialization.Serializable
import java.math.BigDecimal

/** What becomes of a wallet in the file. */
@Serializable
sealed interface WalletChoice {

    /** A new wallet. [balanceToday] is what is in it now; without one it is what the entries add up to. */
    @Serializable
    data class Create(
        val name: String,
        val balanceToday: @Serializable(with = BigDecimalSerializer::class) BigDecimal? = null
    ) : WalletChoice

    /**
     * One of the user's wallets. With [keepsBalance] its balance is right already and the entries
     * only tell how it came about, otherwise they change it. Null when the user has not said.
     */
    @Serializable
    data class Existing(val walletId: String, val keepsBalance: Boolean? = null) : WalletChoice

    /** Its entries are not imported. */
    @Serializable
    data object LeaveOut : WalletChoice
}

/** What becomes of a category in the file. */
@Serializable
sealed interface CategoryChoice {

    /** A new category with the name it has in the file, below the category the file has it in. */
    @Serializable
    data object Create : CategoryChoice

    @Serializable
    data class Existing(val categoryId: String) : CategoryChoice

    /** Its entries are not imported. */
    @Serializable
    data object LeaveOut : CategoryChoice
}

/**
 * A category of the file with the direction the money went. Categories of this app are for income
 * or for spending, and in the files of others one can be both. Null stands for entries without one.
 */
@Serializable
data class CategoryUse(val category: FileCategory?, val isIncome: Boolean)

/** What the user has decided. Everything they left alone is up to the app. */
@Serializable
data class ImportChoices(
    val wallets: Map<FileWallet, WalletChoice> = emptyMap(),
    val categories: Map<CategoryUse, CategoryChoice> = emptyMap(),
    /** Import what the app seems to have already. */
    val withDuplicates: Boolean = false,
    /** Import what is dated after today. */
    val withFuture: Boolean = false
)
