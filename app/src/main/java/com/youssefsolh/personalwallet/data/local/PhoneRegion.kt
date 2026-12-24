package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.telephony.TelephonyManager
import androidx.core.app.LocaleManagerCompat
import androidx.core.content.getSystemService
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject

/** Where the phone is from, as far as it tells without asking anyone. Nothing of it is stored. */
class PhoneRegion @Inject constructor(@ApplicationContext private val context: Context) {
    /**
     * The country of the SIM card, then those of the phone's languages, the preferred one first.
     * The card goes first because many phones are set to American English wherever they are used.
     */
    fun countries(): List<String> = (listOfNotNull(simCountry()) + languageCountries()).distinct()

    private fun simCountry(): String? =
        // Newer Android versions throw on devices that take no card
        runCatching { context.getSystemService<TelephonyManager>()?.simCountryIso }.getOrNull()
            ?.takeIf { it.length == 2 }
            ?.uppercase(Locale.ROOT)

    private fun languageCountries(): List<String> {
        // The phone's own, because a language chosen only for this app often has no country
        val languages = LocaleManagerCompat.getSystemLocales(context)
        return (0 until languages.size()).mapNotNull { index -> languages[index]?.country?.takeIf { it.isNotEmpty() } }
    }
}
