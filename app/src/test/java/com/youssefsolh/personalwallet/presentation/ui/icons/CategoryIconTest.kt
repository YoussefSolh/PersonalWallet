package com.youssefsolh.personalwallet.presentation.ui.icons

import android.app.Application
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.GoalLabel
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.util.Emoji
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class CategoryIconTest {

    private fun names(language: String): (Int) -> String {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val configuration = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
        return app.createConfigurationContext(configuration)::getString
    }

    private fun search(text: String, language: String = "en") =
        IconSearch.find(text, names(language)).flatMap { it.second }

    @Test
    fun `everything the app comes with has a drawn icon`() {
        (DefaultCategories.getDefaultCategories().map { it.icon } + SystemCategories.all().map { it.icon } + GoalLabel.DEFAULT_SYMBOL + "💰" + "🤝" + "💳").forEach {
            assertWithMessage(it).that(CategoryIcon.of(it)).isNotNull()
        }
    }

    /** What is chosen on the page of icons has to come back as the same icon, also from a backup. */
    @Test
    fun `an emoji belongs to one icon only`() {
        val all = CategoryIcon.entries.flatMap { icon -> icon.others.toList() + icon.emoji }
        assertThat(all).containsNoDuplicates()
        CategoryIcon.entries.forEach { icon -> assertThat(CategoryIcon.of(icon.emoji)).isEqualTo(icon) }
        // A goal's emoji is the first word of the name of its wallet, and is only recognised when it is one
        all.forEach { assertWithMessage(it).that(Emoji.isEmoji(it)).isTrue() }
    }

    @Test
    fun `the style of an emoji and the colour of a skin make no difference`() {
        assertThat(CategoryIcon.of("✈")).isEqualTo(CategoryIcon.PLANE)
        assertThat(CategoryIcon.of("✈️")).isEqualTo(CategoryIcon.PLANE)
        assertThat(CategoryIcon.of("👶🏽")).isEqualTo(CategoryIcon.BABY)
    }

    @Test
    fun `an emoji without a drawn icon stays as it is`() {
        listOf("🐼", "👨‍👩‍👧‍👦", "🇪🇬", "", "abc").forEach { assertWithMessage(it).that(CategoryIcon.of(it)).isNull() }
    }

    @Test
    fun `without a search every icon is there once`() {
        assertThat(search("")).containsExactlyElementsIn(CategoryIcon.entries)
        assertThat(search("  ")).hasSize(CategoryIcon.entries.size)
    }

    @Test
    fun `icons are found by their name, their group and their emoji`() {
        assertThat(search("COFF")).containsExactly(CategoryIcon.COFFEE)
        assertThat(search("transport")).containsExactlyElementsIn(CategoryIcon.entries.filter { it.group == IconGroup.TRANSPORT })
        assertThat(search("🚙")).containsExactly(CategoryIcon.CAR)
        assertThat(search("zzz")).isEmpty()
    }

    @Test
    fun `the search works in the language of the user`() {
        assertThat(search("سيارة", "ar")).contains(CategoryIcon.CAR)
        assertThat(search("електр", "ru")).isEmpty()
        assertThat(search("электр", "ru")).containsExactly(CategoryIcon.ELECTRICITY)
        assertThat(search("cafe", "fr")).contains(CategoryIcon.COFFEE)
        assertThat(search("披萨", "zh")).containsExactly(CategoryIcon.PIZZA)
    }

    @Test
    fun `no two icons have the same name`() {
        listOf("en", "ar", "bn", "es", "fr", "hi", "id", "pt", "ru", "zh").forEach { language ->
            assertWithMessage(language).that(CategoryIcon.entries.map { names(language)(it.nameRes) }).containsNoDuplicates()
        }
    }

    @Test
    fun `a field takes over an emoji and nothing else`() {
        // The field held the target already, so the new one comes behind it
        assertThat(IconSearch.emojiIn("🎯👨‍👩‍👧‍👦")).isEqualTo("👨‍👩‍👧‍👦")
        assertThat(IconSearch.emojiIn("👨‍👩‍👧‍👦a")).isEqualTo("👨‍👩‍👧‍👦")
        assertThat(IconSearch.emojiIn("abc")).isNull()
        assertThat(IconSearch.emojiIn("")).isNull()
    }
}
