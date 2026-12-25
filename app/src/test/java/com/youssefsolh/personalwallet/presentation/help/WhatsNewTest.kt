package com.youssefsolh.personalwallet.presentation.help

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class WhatsNewTest {

    private class Settings : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private val settings = Settings()
    private var isFirstInstall = false

    private val memory get() = WhatsNewMemory(settings) { isFirstInstall }
    private val notice get() = WhatsNewNotice(memory)
    private suspend fun shown(): HomeNotice? = notice.observe().first()

    @Test
    fun `a new user is not told what is new, also not later`() = runTest {
        isFirstInstall = true
        assertThat(shown()).isNull()
        // Android knows that the app was updated, for example by a version that only mends something
        isFirstInstall = false
        assertThat(shown()).isNull()
    }

    @Test
    fun `after an update Home points to the news until they have been seen`() = runTest {
        val notice = shown()!!
        assertThat(notice.destination).isEqualTo(WhatsNewRoute)
        assertThat(notice.importance).isEqualTo(HomeNotice.Importance.HINT)
        assertThat(shown()).isNotNull()

        memory.markSeen()
        assertThat(shown()).isNull()
    }

    @Test
    fun `whoever closes the hint does not see it again`() = runTest {
        assertThat(shown()).isNotNull()
        notice.onDismissed()
        assertThat(shown()).isNull()
    }

    @Test
    fun `where sentences are not read, they are no news`() {
        assertThat(WhatsNew.shownIn("en")).isEqualTo(WhatsNew.entries)
        assertThat(WhatsNew.shownIn("de")).doesNotContain(WhatsNew.V0_5_0)
        assertThat(WhatsNew.shownIn("de")).contains(WhatsNew.V0_4_0)
    }

    @Test
    fun `the newest version comes first, and this version is not newer than the list`() {
        val versions = WhatsNew.entries.map { it.version.split('.').map(String::toInt) }
        val comparator = compareBy<List<Int>>({ it[0] }, { it[1] }, { it[2] })
        assertThat(versions).isInOrder(comparator.reversed())

        // A version that only mends something, such as 0.3.1, does without an entry
        val app = BuildConfig.VERSION_NAME.split('.').take(2).map(String::toInt) + 0
        assertWithMessage("WhatsNew.kt needs an entry for version ${BuildConfig.VERSION_NAME}")
            .that(comparator.compare(app, versions.first())).isAtMost(0)
    }
}
