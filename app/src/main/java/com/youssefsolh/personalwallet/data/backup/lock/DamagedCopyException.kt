package com.youssefsolh.personalwallet.data.backup.lock

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import java.io.IOException

/**
 * A locked backup is not as the app has written it: something is missing, or was changed. Trying again does not help,
 * unlike with other errors while reading. Everything that was read before is right.
 */
class DamagedCopyException : IOException("The backup is damaged", DomainException(DomainError.BACKUP_DAMAGED))
