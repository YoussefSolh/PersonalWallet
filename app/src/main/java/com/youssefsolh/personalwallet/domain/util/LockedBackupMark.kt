package com.youssefsolh.personalwallet.domain.util

/**
 * What every backup begins with that is locked with a password. No other backup does: they begin with a bracket or as a
 * ZIP archive. Whoever finds such a file after years can read what it is. See docs/BACKUP_FORMAT.md.
 */
const val LOCKED_BACKUP_MARK = "locked wallet backup"
