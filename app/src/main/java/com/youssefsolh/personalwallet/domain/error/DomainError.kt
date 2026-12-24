package com.youssefsolh.personalwallet.domain.error

/**
 * Failures the app can explain to the user. The screens turn each one into a message
 * from the string resources; the exception text itself is only for logs.
 */
enum class DomainError {
    WALLET_NOT_FOUND,
    TRANSACTION_NOT_FOUND,
    CATEGORY_NOT_FOUND,
    CATEGORY_PARENT_NOT_POSSIBLE,
    PHOTO_UNREADABLE,
    PHOTO_DAMAGED,
    TOO_MANY_PHOTOS,
    STORAGE_FULL,
    CURRENCY_NOT_FOUND,
    CURRENCY_ALREADY_EXISTS,
    WALLET_CURRENCY_LOCKED,
    DEBT_SETTLED_CANNOT_DELETE,
    DEBT_SETTLED_CANNOT_EDIT,
    SETTLEMENT_CANNOT_EDIT,
    CURRENCY_IN_USE,
    CURRENCY_CANNOT_BE_DELETED,
    CURRENCY_HAS_NO_RATE,
    NO_RATE_FOR_TRANSFER,
    NO_INTERNET,
    DRIVE_NOT_CONNECTED,
    DRIVE_PERMISSION_NEEDED,
    DRIVE_FULL,
    DRIVE_NO_ANSWER,
    DRIVE_NOT_SET_UP,
    NO_GOOGLE_SERVICES,
    BACKUP_GONE,
    BACKUP_FROM_NEWER_VERSION,
    NOT_A_BACKUP_FILE,
    NOTHING_TO_UNDO,
    UNDO_NOT_POSSIBLE,
    DEFAULT_CURRENCY_HAS_NO_ONLINE_RATE,
    CURRENCY_HAS_NO_ONLINE_RATE,
    DEBT_NOT_FOUND,
    DEBT_NOT_OPEN,
    PAYMENT_TOO_LARGE,
    WALLET_CURRENCY_DIFFERS,
    TRANSACTION_BELONGS_TO_DEBT,
    AMOUNT_TOO_LARGE,
    RATES_OUT_OF_RANGE,
    BACKUP_TOO_LARGE,
    GOAL_NOT_FOUND,
    GOAL_HOLDS_MONEY,
    GOAL_TAKES_ONLY_TRANSFERS,
    MORE_THAN_IN_GOAL,
    PASSWORD_NEEDED,
    WRONG_PASSWORD
}

class DomainException(
    val error: DomainError,
    message: String? = null,
    cause: Throwable? = null
) : Exception(message ?: error.name, cause)
