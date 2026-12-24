package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.data.local.KeyVault
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** A Keystore in memory that can fail in the ways the real one does. */
class FakeKeyVault : KeyVault {
    val keys = mutableMapOf<String, SecretKey>()

    /** Every call fails with it. */
    var error: Exception? = null

    /** The keys are there, but it says that there are none, as old Android versions do for some errors. */
    var showsNothing = false

    override fun find(alias: String): SecretKey? {
        error?.let { throw it }
        return keys[alias].takeUnless { showsNothing }
    }

    override fun create(alias: String) {
        error?.let { throw it }
        check(alias !in keys) { "The key $alias would be replaced" }
        keys[alias] = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    }

    override fun delete(alias: String) {
        error?.let { throw it }
        keys.remove(alias)
    }
}
