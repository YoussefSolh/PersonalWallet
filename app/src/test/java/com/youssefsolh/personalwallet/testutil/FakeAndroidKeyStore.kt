package com.youssefsolh.personalwallet.testutil

import android.security.keystore.KeyGenParameterSpec
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.UnrecoverableKeyException
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey

/**
 * An Android Keystore for code that asks for the real one by its name, such as the library for encrypted preferences.
 * The JVM has none. The keys lie in memory.
 */
object FakeAndroidKeyStore {
    private const val NAME = "AndroidKeyStore"

    val keys = mutableMapOf<String, SecretKey>()

    /** The Keystore does not answer. As on a phone, asking whether there is a key then gets a "no", not an error. */
    var isFailing = false

    fun install() {
        keys.clear()
        isFailing = false
        Security.removeProvider(NAME)
        Security.addProvider(Keystore())
    }

    fun uninstall() = Security.removeProvider(NAME)

    class Keystore : Provider(NAME, 1.0, "Keys in memory, for tests") {
        init {
            put("KeyStore.$NAME", Keys::class.java.name)
            put("KeyGenerator.AES", Generator::class.java.name)
        }
    }

    class Keys : KeyStoreSpi() {
        override fun engineGetKey(alias: String, password: CharArray?): Key? {
            if (isFailing) throw UnrecoverableKeyException("Failed to obtain information about key")
            return keys[alias]
        }

        override fun engineContainsAlias(alias: String) = !isFailing && alias in keys
        override fun engineIsKeyEntry(alias: String) = engineContainsAlias(alias)
        override fun engineAliases(): Enumeration<String> = Collections.enumeration(keys.keys)
        override fun engineSize() = keys.size
        override fun engineDeleteEntry(alias: String) {
            keys.remove(alias)
        }

        override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
        override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
        override fun engineIsCertificateEntry(alias: String) = false
        override fun engineGetCertificate(alias: String): Certificate? = null
        override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null
        override fun engineGetCertificateAlias(certificate: Certificate?): String? = null
        override fun engineGetCreationDate(alias: String): Date? = null
        override fun engineSetCertificateEntry(alias: String, certificate: Certificate?) = Unit
        override fun engineSetKeyEntry(alias: String, key: ByteArray?, chain: Array<out Certificate>?) = Unit
        override fun engineSetKeyEntry(alias: String, key: Key?, password: CharArray?, chain: Array<out Certificate>?) = Unit
    }

    /** Like the real one it replaces a key of the same name without a word, also while asking for keys fails. */
    class Generator : KeyGeneratorSpi() {
        private lateinit var alias: String

        override fun engineInit(params: AlgorithmParameterSpec, random: SecureRandom?) {
            alias = (params as KeyGenParameterSpec).keystoreAlias
        }

        override fun engineInit(random: SecureRandom?) = Unit
        override fun engineInit(keySize: Int, random: SecureRandom?) = Unit
        override fun engineGenerateKey(): SecretKey {
            val ordinary = Security.getProviders("KeyGenerator.AES")!!.first { it.name != NAME }
            return KeyGenerator.getInstance("AES", ordinary).apply { init(256) }.generateKey().also { keys[alias] = it }
        }
    }
}
