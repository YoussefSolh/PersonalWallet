package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind

/*
 * Which wallets count where. Everyday wallets and savings goals are the same kind of record, but
 * people use them for different things:
 *
 * - A credit card is an everyday wallet: people buy things with it. Only where it matters that its money
 *   is not there but owed, or that it has bills, it is asked for: isCard.
 * - Money reaches and leaves a goal only by transfers, so that saving is never income or spending.
 *   Whatever is about income, spending or debts with people offers everyday() wallets: the list and
 *   the form of wallets, the forms for transactions, debts and recurring entries, imports.
 * - A transfer, once or regularly, goes from and to both: forTransfers().
 * - The total counts both, except what the user has left out of it: TotalBalance.
 * - What is about the data and not about its use takes every wallet there is: names in a history,
 *   currencies in reports, exports of everything, backup and restore, the check of balances, the
 *   rule that an empty app makes no automatic backup, "Delete all my data".
 */

val Wallet.isGoal: Boolean get() = kind == WalletKind.SAVINGS || kind == WalletKind.FINISHED_GOAL

val Wallet.isCard: Boolean get() = kind == WalletKind.CARD

/**
 * Closed by the user. A goal that got money again afterwards, because the transfer that emptied it
 * was deleted, is open again: no money may be where no list shows it.
 */
val Wallet.isFinishedGoal: Boolean get() = kind == WalletKind.FINISHED_GOAL && balance.signum() == 0

val Wallet.isOpenGoal: Boolean get() = isGoal && !isFinishedGoal

fun List<Wallet>.everyday(): List<Wallet> = filterNot { it.isGoal }

/** The everyday wallets first, then the goals. */
fun List<Wallet>.forTransfers(): List<Wallet> = everyday() + filter { it.isOpenGoal }
