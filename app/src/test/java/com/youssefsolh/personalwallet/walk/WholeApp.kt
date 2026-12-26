package com.youssefsolh.personalwallet.walk

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.content.getSystemService
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.youssefsolh.personalwallet.MainActivity
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.WalletApplication
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dataStore
import com.youssefsolh.personalwallet.di.DatabaseModule
import com.youssefsolh.personalwallet.testutil.whileMainGoesOn
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.rules.ExternalResource
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import java.util.Locale

/**
 * The whole app as it is right after it was installed, used the way a person uses it: by what
 * stands on the screen. Everything behind it is real, except that the database is not encrypted.
 *
 * What to tap is given by the name of its text, so that a walk can be done in every language.
 */
@OptIn(ExperimentalTestApi::class)
class WholeApp(private val rule: ComposeTestRule, private val timeoutMs: Long = TIMEOUT_MS) : ExternalResource() {

    val context: Context = ApplicationProvider.getApplicationContext<WalletApplication>()
    lateinit var database: WalletDatabase
        private set
    private var activity: ActivityController<MainActivity>? = null

    override fun before() {
        database = WalletDatabase.buildDatabase(context)
        mockkObject(DatabaseModule, WorkManager.Companion)
        every { DatabaseModule.provideWalletDatabase(any()) } returns database
        // On a phone it is started by a provider, and there is none in these tests
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
        whileMainGoesOn {
            // The settings outlive a test, and what one has been asked for before would never be asked for again
            context.dataStore.edit { it.clear() }
            UserPreferences(context, context.dataStore).setAppLockEnabled(false)
        }
    }

    override fun after() {
        activity?.close()
        unmockkObject(DatabaseModule, WorkManager.Companion)
    }

    /** Opens the app on a phone that is set to the language and the country [tag], with a SIM card from there. */
    fun open(tag: String = "en-US") {
        val locale = Locale.forLanguageTag(tag)
        val direction = if (locale.language == "ar") "ldrtl" else "ldltr"
        RuntimeEnvironment.setQualifiers("+${locale.language}-r${locale.country}-$direction")
        Locale.setDefault(locale)
        shadowOf(context.getSystemService<TelephonyManager>()).setSimCountryIso(locale.country.lowercase(Locale.ROOT))
        activity = Robolectric.buildActivity(
            MainActivity::class.java, Intent.makeMainActivity(ComponentName(context, MainActivity::class.java))
        ).setup()
    }

    /** Past the first screen, with the currency it suggests. */
    fun setUp(tag: String = "en-US") {
        open(tag)
        tap(R.string.first_start_begin)
        tap(R.string.guide_offer_later)
        waitFor(hasText(text(R.string.nav_home)) and isSelected())
    }

    /** What Android was asked to allow last, or null when nothing was asked for. */
    val askedPermissions: List<String> get() = shadowOf(activity!!.get()).lastRequestedPermission?.requestedPermissions?.toList().orEmpty()

    fun pressBack() {
        rule.runOnIdle { activity!!.get().onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    fun text(@StringRes id: Int, vararg args: Any): String = localized().getString(id, *args)

    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String = localized().resources.getQuantityString(id, count, *args)

    private fun localized(): Context = activity?.get() ?: context

    /** A button, a row or a chip by its text or by the description of its icon. */
    fun button(name: String): SemanticsMatcher = (hasText(name) or hasContentDescription(name)) and hasClickAction()

    fun button(@StringRes id: Int): SemanticsMatcher = button(text(id))

    /** A line of a list, by a part of what a screen reader says for it. */
    fun line(part: String): SemanticsMatcher =
        (hasContentDescription(part, substring = true) or hasText(part, substring = true)) and hasClickAction()

    fun field(label: String): SemanticsMatcher = hasText(label) and hasSetTextAction()

    fun waitFor(matcher: SemanticsMatcher) = rule.waitUntilAtLeastOneExists(matcher, timeoutMs)

    /** Waits until something is somewhere on the page, also where one has to scroll to. */
    fun find(matcher: SemanticsMatcher) = rule.waitUntil(timeoutMs) {
        rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() ||
            runCatching { rule.onNode(hasScrollToNodeAction()).performScrollToNode(matcher) }.isSuccess
    }

    fun see(text: String) = find(hasText(text, substring = true) or hasContentDescription(text, substring = true))

    fun see(@StringRes id: Int, vararg args: Any) = see(text(id, *args))

    fun tap(matcher: SemanticsMatcher) {
        // A dialog lies over what has the same name on the page behind it
        find(matcher and !isNotEnabled())
        val inDialog = matcher and hasAnyAncestor(isDialog())
        val found = if (rule.onAllNodes(inDialog).fetchSemanticsNodes().isNotEmpty()) inDialog else matcher
        val node = rule.onAllNodes(found and !isNotEnabled()).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
        rule.waitForIdle()
    }

    fun tap(@StringRes id: Int) = tap(button(id))

    fun type(@StringRes label: Int, value: String) = type(text(label), value)

    fun type(label: String, value: String) {
        find(field(label))
        val node = rule.onAllNodes(field(label)).onFirst()
        runCatching { node.performScrollTo() }
        if (SemanticsActions.SetText in node.fetchSemanticsNode().config) node.performTextReplacement(value) else node.performTextInput(value)
        rule.waitForIdle()
    }

    /**
     * Saves a form with [button] and waits until it has closed, which is when its field [label] is
     * gone. Saving happens on another thread, so a test would otherwise be ahead of the app.
     */
    fun submit(@StringRes button: Int, label: String) {
        tap(button)
        rule.waitUntil(timeoutMs) { !isShown(field(label)) }
        rule.waitForIdle()
    }

    fun submit(@StringRes button: Int, @StringRes label: Int) = submit(button, text(label))

    /** Into the only field of a page. */
    fun search(words: String) {
        waitFor(hasSetTextAction())
        rule.onNode(hasSetTextAction()).performTextInput(words)
        rule.waitForIdle()
    }

    fun waitUntilGone(@StringRes id: Int, vararg args: Any) = rule.waitUntil(timeoutMs) { !isShown(id, *args) }

    fun isShown(matcher: SemanticsMatcher): Boolean = rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    fun isShown(@StringRes id: Int, vararg args: Any): Boolean = isShown(hasText(text(id, *args)) or hasContentDescription(text(id, *args)))

    companion object {
        /** The first start loads the whole app, which takes long on a busy machine. */
        const val TIMEOUT_MS = 60_000L
    }
}
