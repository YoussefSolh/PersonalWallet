package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class PhoneRegionTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sim = shadowOf(context.getSystemService(TelephonyManager::class.java))

    @Test
    @Config(qualifiers = "en-rUS")
    fun `the SIM card knows better than the language`() {
        sim.setSimCountryIso("eg")
        assertThat(PhoneRegion(context).countries()).containsExactly("EG", "US").inOrder()
    }

    @Test
    @Config(qualifiers = "de-rCH")
    fun `without a SIM card the language has to do`() {
        sim.setSimCountryIso("")
        assertThat(PhoneRegion(context).countries()).containsExactly("CH")

        sim.setSimCountryIso("ch")
        assertThat(PhoneRegion(context).countries()).containsExactly("CH")
    }
}
