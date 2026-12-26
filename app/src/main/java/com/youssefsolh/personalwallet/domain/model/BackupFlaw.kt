package com.youssefsolh.personalwallet.domain.model

/** The lists of the app, for saying where something is. */
enum class RecordKind { WALLET, TRANSACTION, CATEGORY, CURRENCY, BUDGET, RECURRING, DEBT, DEBIT_CARD, CIRCLE, LOAN, BELONGING, PHOTO }

/** A record that is not in the backup as it is stored, because it has a number or a day that no backup has room for. */
data class BackupFlaw(
    val kind: RecordKind,
    /** What the user calls it. May be empty. */
    val name: String,
    /** False when it is there with the nearest number or day that there is room for. */
    val isLeftOut: Boolean
)
