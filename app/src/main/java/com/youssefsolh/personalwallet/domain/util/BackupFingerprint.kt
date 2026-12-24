package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.BackupData
import java.io.OutputStream
import java.math.BigDecimal
import java.security.DigestOutputStream
import java.security.MessageDigest

/** A short text that is the same for two backups with the same data in them. */
object BackupFingerprint {

    fun of(backup: BackupData): String {
        val digest = MessageDigest.getInstance("SHA-256")
        DigestOutputStream(Nowhere, digest).buffered().use { BackupFormat.write(backup.withoutWhatChangesByItself(), it) }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * The time of the backup, and the exchange rates that come from the internet every day. If those counted, an app that
     * nobody uses would push out its older backups with new ones that hold nothing new.
     */
    private fun BackupData.withoutWhatChangesByItself() = copy(
        timestamp = 0L,
        currencies = currencies.map {
            if (it.isManualRate) it else it.copy(exchangeRateToDefault = BigDecimal.ZERO, lastRateUpdate = null, updatedAt = 0L)
        }
    )

    private object Nowhere : OutputStream() {
        override fun write(byte: Int) = Unit
        override fun write(piece: ByteArray, offset: Int, length: Int) = Unit
    }
}
