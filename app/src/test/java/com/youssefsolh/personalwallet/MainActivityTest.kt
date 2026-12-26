package com.youssefsolh.personalwallet

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavController
import androidx.navigation.NavDeepLinkBuilder
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.DeletionNoteFile
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dataStore
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.di.DatabaseModule
import com.youssefsolh.personalwallet.di.PreferencesModule
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.UnfinishedDeletion
import com.youssefsolh.personalwallet.presentation.navigation.BackupRoute
import com.youssefsolh.personalwallet.presentation.navigation.HomeRoute
import com.youssefsolh.personalwallet.presentation.navigation.OpenRequests
import com.youssefsolh.personalwallet.presentation.navigation.ReceiptText
import com.youssefsolh.personalwallet.presentation.ui.common.HIDDEN_AMOUNT
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import com.youssefsolh.personalwallet.testutil.ShownAmounts
import com.youssefsolh.personalwallet.testutil.put
import com.youssefsolh.personalwallet.testutil.tapInItsWindow
import com.youssefsolh.personalwallet.testutil.whileMainGoesOn
import com.youssefsolh.personalwallet.widget.BalanceWidgetState
import com.youssefsolh.personalwallet.widget.BalanceWidgetViews
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.spyk
import io.mockk.unmockkObject
import java.io.File
import java.math.BigDecimal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

/**
 * The app's one activity, started the way Android and other apps start it. Everything behind it
 * is real, except that the database is not encrypted: that is native code, which can't run here.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = WalletApplication::class, qualifiers = "h1200dp")
class MainActivityTest {

    @get:Rule(order = 0)
    val shownAmounts = ShownAmounts()

    @get:Rule(order = 1)
    val rule = createEmptyComposeRule()

    private val app: WalletApplication = ApplicationProvider.getApplicationContext()
    private val database = WalletDatabase.buildDatabase(app)
    private val preferences = UserPreferences(app, app.dataStore)
    private val launcherIcon = Intent.makeMainActivity(ComponentName(app, MainActivity::class.java))
    private val started = mutableListOf<ActivityController<MainActivity>>()

    /** An app that was set up already. */
    @Before
    fun setUp() {
        mockkObject(DatabaseModule, WorkManager.Companion)
        every { DatabaseModule.provideWalletDatabase(any()) } returns database
        // On a phone it is started by a provider, and there is none in these tests
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
        whileMainGoesOn {
            database.currencyDao().insertCurrency(Currency("USD", "US Dollar", "$", isDefault = true).toEntity())
            preferences.setAppLockEnabled(false)
            HiddenAmountsStore(app, app.dataStore).setHidden(false)
        }
    }

    private fun asJustInstalled() = whileMainGoesOn { database.currencyDao().deleteAll() }

    @After
    fun tearDown() {
        started.forEach { it.close() }
        unmockkObject(DatabaseModule, WorkManager.Companion, PreferencesModule)
    }

    private fun prepare(request: Intent): ActivityController<MainActivity> =
        Robolectric.buildActivity(MainActivity::class.java, request).also { started += it }

    private fun start(request: Intent): ActivityController<MainActivity> = prepare(request).setup()

    /** A request for the backup screen as the navigation library writes them for apps with deep links. */
    private fun deepLink(): Intent {
        val controller = NavController(app).apply { navigatorProvider.addNavigator(ComposeNavigator()) }
        controller.graph = controller.createGraph(startDestination = HomeRoute) {
            composable<HomeRoute> { }
            composable<BackupRoute> { }
        }
        val request = NavDeepLinkBuilder(app)
            .setGraph(controller.graph)
            .setDestination(controller.graph.first { it.hasRoute<BackupRoute>() }.id)
            .setComponentName(MainActivity::class.java)
            .createTaskStackBuilder()
            .editIntentAt(0)!!
        // The library itself would follow it
        assertThat(controller.handleDeepLink(request)).isTrue()
        assertThat(controller.currentDestination!!.hasRoute<BackupRoute>()).isTrue()
        return request
    }

    private fun name(@StringRes id: Int): String = app.getString(id)
    private fun tab(@StringRes id: Int): SemanticsMatcher = hasText(name(id)) and isSelected()
    private val home get() = tab(R.string.nav_home)
    /** The title of the screen. The gear that leads to it has a description, but no text. */
    private val settings get() = hasText(name(R.string.settings_title))
    private val lockScreen get() = hasText(app.getString(R.string.lock_title, name(R.string.app_name)))
    private val walletName get() = hasText(name(R.string.wallet_name_label)) and hasSetTextAction()
    private val firstScreen get() = hasText(name(R.string.first_start_begin)) and hasClickAction()
    private val firstWallet get() = hasContentDescription(name(R.string.first_wallet_name), substring = true)

    private fun waitFor(matcher: SemanticsMatcher) = rule.waitUntilAtLeastOneExists(matcher, TIMEOUT_MS)

    private fun tap(@StringRes id: Int) {
        val button = (hasText(name(id)) or hasContentDescription(name(id))) and hasClickAction()
        waitFor(button)
        rule.onNode(button).performClick()
    }

    /** Goes from Home to the form for a new wallet and types a name. */
    private fun beginWallet(name: String) {
        tap(R.string.dashboard_add_wallet)
        tap(R.string.account_bank)
        waitFor(walletName)
        rule.onNode(walletName).performTextInput(name)
        rule.waitForIdle()
    }

    /** The prompt is Android's. After it the app is in front again. */
    private fun ActivityController<MainActivity>.unlock() {
        waitFor(lockScreen)
        AppLock.markUnlocked()
        pause().resume()
    }

    /** What Android does when it needs the memory while the app is in the background. */
    private fun ActivityController<MainActivity>.closedByAndroid(): Bundle =
        Bundle().also { pause().stop().saveInstanceState(it).destroy() }

    private fun Window.blocksScreenshots(): Boolean = attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
    private fun ActivityController<MainActivity>.blocksScreenshots(): Boolean = get().window.blocksScreenshots()

    /** Through a scenario, as the tests on the emulator do. It waits for an activity with the very request it sent. */
    @Test
    fun `the launcher icon opens Home`() {
        ActivityScenario.launch(MainActivity::class.java).use { waitFor(home) }
    }

    @Test
    fun `a new app begins with a currency and a first wallet`() {
        asJustInstalled()
        val activity = start(launcherIcon)
        waitFor(firstScreen)
        tap(R.string.first_start_begin)
        tap(R.string.guide_offer_later)
        waitFor(firstWallet)
        waitFor(home)

        // From now on it opens with Home, also when Android had kept the first screen for it
        prepare(launcherIcon).setup(activity.closedByAndroid())
        waitFor(firstWallet)
    }

    @Test
    fun `deleting all data ends on the first screen, and everything can begin again`() {
        val lastImport = stringPreferencesKey("last_import_someone")
        whileMainGoesOn {
            database.walletDao().insertWallet(Wallet(id = "w", name = "Pocket", balance = BigDecimal.TEN).toEntity("someone"))
            // Other parts of the app keep notes of their own among the settings, such as this one
            app.dataStore.edit { it[lastImport] = "{}" }
        }
        start(launcherIcon)
        deleteAllData()

        assertThat(whileMainGoesOn { database.ownerDao().lastChanges() }).isEmpty()
        assertThat(whileMainGoesOn { app.dataStore.data.first() }.asMap().keys).doesNotContain(lastImport)
        tap(R.string.first_start_begin)
        tap(R.string.guide_offer_later)
        waitFor(firstWallet)
    }

    @Test
    fun `closed while all data is being deleted, the app does the rest before it shows anything`() {
        val lastImport = stringPreferencesKey("last_import_someone")
        whileMainGoesOn {
            database.walletDao().insertWallet(Wallet(id = "w", name = "Pocket", balance = BigDecimal.TEN).toEntity("someone"))
            app.dataStore.edit { it[lastImport] = "{}" }
            DeletionNoteFile(app).write(UnfinishedDeletion(givesBackPermission = false))
        }
        start(launcherIcon)
        waitFor(firstScreen)
        assertThat(whileMainGoesOn { database.ownerDao().lastChanges() }).isEmpty()
        assertThat(whileMainGoesOn { app.dataStore.data.first() }.asMap().keys).doesNotContain(lastImport)
        assertThat(whileMainGoesOn { DeletionNoteFile(app).read() }).isNull()
    }

    @Test
    fun `when the rest can't be deleted either, the app says so once and goes on with what is left`() {
        whileMainGoesOn {
            database.walletDao().insertWallet(Wallet(id = "w", name = "Pocket", balance = BigDecimal.TEN).toEntity("someone"))
            DeletionNoteFile(app).write(UnfinishedDeletion(givesBackPermission = false))
        }
        database.openHelper.writableDatabase.execSQL("CREATE TRIGGER full BEFORE DELETE ON wallets BEGIN SELECT RAISE(ABORT, 'disk full'); END")
        start(launcherIcon)
        waitFor(hasText(name(R.string.deletion_unfinished_title)))
        tap(R.string.action_ok)
        waitFor(home)
        rule.waitUntilDoesNotExist(hasText(name(R.string.deletion_unfinished_title)), TIMEOUT_MS)
        assertThat(whileMainGoesOn { DeletionNoteFile(app).read() }).isNull()
        assertThat(whileMainGoesOn { database.walletDao().countWallets("someone") }).isEqualTo(1)
    }

    /** By way of the settings, until the first screen is there. */
    private fun deleteAllData() {
        tap(R.string.nav_settings)
        waitFor(settings)
        rule.onNode(hasText(name(R.string.settings_delete_data)) and hasClickAction()).performScrollTo().performClick()
        val word = name(R.string.delete_data_word)
        val field = hasText(app.getString(R.string.delete_data_type_word, word)) and hasSetTextAction()
        waitFor(field)
        rule.onNode(field).performTextInput(word)
        tap(R.string.delete_data_confirm)
        waitFor(firstScreen)
    }

    /** Each file that the app has on the phone, and whether this [word] is somewhere in it. */
    private fun filesWith(word: String): Map<String, Boolean> = listOf(app.dataDir, app.getExternalFilesDir(null)!!)
        .flatMap { folder -> folder.walk().filter { it.isFile }.map { it.relativeTo(folder).path to it } }
        .associate { (path, file) -> path to (word in String(file.readBytes(), Charsets.ISO_8859_1)) }

    /** The ids that records and backups of this installation are marked with. */
    private fun ids(): List<String> = whileMainGoesOn { app.dataStore.data.first() }.let { settings ->
        listOf("data_owner", "guest_user_id").mapNotNull { settings[stringPreferencesKey(it)] }
    }

    @Test
    fun `after deleting all data nothing of it is left in any file`() {
        val word = "Zanzibar"
        val now = System.currentTimeMillis()
        whileMainGoesOn {
            for (owner in listOf("someone", "someone else")) {
                database.walletDao().insertWallet(Wallet(id = "w $owner", name = word, balance = BigDecimal.TEN).toEntity(owner))
                database.personDebtDao().insertDebt(PersonDebt("d $owner", word, DebtDirection.LENT, BigDecimal.ONE, "USD", date = 1).toEntity(owner))
            }
            database.attachmentDao().insert(PhotoStore(app).put(word.toByteArray(), recordId = "t").toEntity("someone"))
            app.dataStore.edit { it[stringPreferencesKey("last_import_someone")] = word }
        }
        val databases = app.getDatabasePath("wallet_database").parentFile!!
        val copies = listOf(
            File(app.cacheDir, "exports/transactions.csv"),
            File(databases, "wallet_database.unreadable-$now"),
            File(databases, "wallet_database.unreadable-$now-journal"),
            File(databases, "wallet_database.empty-$now"),
            File(app.noBackupFilesDir, "database_key.unreadable-$now"),
            File(app.noBackupFilesDir, "encrypted_db_prefs.unreadable-$now.xml"),
            File(app.noBackupFilesDir, "crash/$now.txt"),
            File(app.noBackupFilesDir, "backup_lock"),
            // A photo that belongs to a database that was set aside
            File(app.noBackupFilesDir, "photos/${"a".repeat(32)}.photo")
        )
        for (file in copies) {
            file.parentFile!!.mkdirs()
            file.writeText(word)
        }
        start(launcherIcon)
        waitFor(home)
        // In all of them, and in the database itself. The photo of the record is encrypted
        assertThat(filesWith(word).values.count { it }).isEqualTo(copies.size + 1)
        val idsBefore = ids()
        assertThat(idsBefore).isNotEmpty()

        deleteAllData()

        val left = filesWith(word)
        assertThat(left.filterValues { it }.keys).isEmpty()
        // Only what a newly installed app has as well. A file that is new in this list has to be looked at
        assertThat(left.keys.filterNot { it.startsWith("files/datastore/") } - FILES_OF_A_NEW_APP).isEmpty()
        assertThat(whileMainGoesOn { app.dataStore.data.first() }.asMap().values.map { it.toString() }).doesNotContain(word)
        assertThat(ids()).containsNoneIn(idsBefore)
        assertThat(idsBefore.filter { id -> filesWith(id).containsValue(true) }).isEmpty()
    }

    @Test
    fun `hidden amounts stay hidden, also after the app was closed`() {
        whileMainGoesOn {
            app.dataStore.edit { it[stringPreferencesKey("data_owner")] = "someone" }
            database.walletDao().insertWallet(Wallet(id = "w", name = "Pocket", balance = BigDecimal("12.34")).toEntity("someone"))
        }
        val total = hasText("12.34", substring = true)
        val dots = hasText(HIDDEN_AMOUNT)
        val activity = start(launcherIcon)
        waitFor(total)
        tap(R.string.amounts_hide)
        waitFor(dots)
        rule.onNode(total).assertDoesNotExist()

        // A new process knows nothing about it until it has read the settings
        activity.pause().stop().destroy()
        areAmountsHidden = false
        start(launcherIcon)
        waitFor(home)
        waitFor(dots)
        rule.onNode(total).assertDoesNotExist()
        tap(R.string.amounts_show)
        waitFor(total)
    }

    @Test
    fun `an address in the start request is ignored`() {
        val address = "android-app://androidx.navigation/" + BackupRoute::class.java.name
        start(Intent(app, MainActivity::class.java).setData(Uri.parse(address)))
        waitFor(home)
    }

    @Test
    fun `a deep link in the start request is ignored`() {
        start(deepLink())
        waitFor(home)
    }

    @Test
    fun `a request that comes while the app is open changes nothing`() {
        val activity = start(launcherIcon)
        tap(R.string.nav_settings)
        waitFor(settings)
        activity.pause().newIntent(deepLink()).resume()
        rule.waitForIdle()
        waitFor(settings)
    }

    @Test
    fun `after a rotation or a change of language the screen is the same, with what was typed`() {
        val activity = start(deepLink())
        beginWallet("Holiday")
        activity.recreate()
        waitFor(walletName and hasText("Holiday"))
    }

    /** Android then starts the app with the state it had, and with the request it was first started with. */
    @Test
    fun `when Android had closed the app it comes back where it was, with what was typed`() {
        val activity = start(deepLink())
        beginWallet("Holiday")
        prepare(deepLink()).setup(activity.closedByAndroid())
        waitFor(walletName and hasText("Holiday"))
    }

    @Test
    fun `the same behind the app lock`() {
        whileMainGoesOn { preferences.setAppLockEnabled(true) }
        val activity = start(deepLink())
        activity.unlock()
        beginWallet("Holiday")
        prepare(deepLink()).setup(activity.closedByAndroid()).unlock()
        waitFor(walletName and hasText("Holiday"))
    }

    @Test
    fun `the text of a receipt waits behind the app lock, and then fills in the form without saving it`() {
        // The settings are the same for all tests of this class, and one of them may have left an owner there
        val owner = whileMainGoesOn { app.dataStore.data.first()[stringPreferencesKey("data_owner")] } ?: "someone"
        whileMainGoesOn {
            preferences.setAppLockEnabled(true)
            database.walletDao().insertWallet(Wallet(id = "w", name = "Pocket", balance = BigDecimal.TEN, currency = "USD").toEntity(owner))
        }
        val activity = start(launcherIcon)
        waitFor(lockScreen)
        OpenRequests.ask(ReceiptText("Shop\nBread 4.50\nMilk 8.00\nTOTAL 12.50"))
        rule.waitForIdle()
        assertThat(OpenRequests.pending.value).isNotNull()
        rule.onNode(hasText("12.50", substring = true)).assertDoesNotExist()

        activity.unlock()
        waitFor(hasText(name(R.string.transaction_amount_label)) and hasSetTextAction() and hasText("12.50", substring = true))
        assertThat(OpenRequests.pending.value).isNull()
        assertThat(whileMainGoesOn { database.transactionDao().getAllTransactions(owner).first() }).isEmpty()
    }

    /** With the same request Android brings the running app back instead of opening it a second time. */
    @Test
    fun `the widget asks for the same as the launcher icon`() {
        BalanceWidgetViews.build(app, BalanceWidgetState.OpenApp).apply(app, FrameLayout(app)).performClick()
        assertThat(shadowOf(app).nextStartedActivity.filterEquals(launcherIcon)).isTrue()
    }

    @Test
    fun `activities of other apps have no way into the task`() {
        val activity = app.packageManager.getActivityInfo(launcherIcon.component!!, 0)
        assertThat(activity.taskAffinity.orEmpty()).isEmpty()
    }

    @Test
    fun `screenshots are blocked until the app lock is known to be off`() {
        // The settings are read on another thread, which can be done before onCreate is. Here they wait
        val answer = CompletableDeferred<Boolean>()
        val slowPreferences = spyk(preferences) { every { appLockEnabled } returns flow { emit(answer.await()) } }
        mockkObject(PreferencesModule)
        every { PreferencesModule.provideUserPreferences(any(), any()) } returns slowPreferences

        val activity = prepare(launcherIcon)
        var blockedAtFirst = false
        activity.get().lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_CREATE) {
                blockedAtFirst = activity.blocksScreenshots()
                answer.complete(false)
            }
        })
        activity.setup()
        assertThat(blockedAtFirst).isTrue()
        waitFor(home)
        assertThat(activity.blocksScreenshots()).isFalse()
    }

    @Test
    fun `with the app lock off a dialog that a rotation brings back allows them too`() {
        val activity = start(launcherIcon)
        tap(R.string.nav_settings)
        waitFor(settings)
        rule.onNode(hasText(name(R.string.settings_theme)) and hasClickAction()).performScrollTo().performClick()
        waitFor(hasText(name(R.string.theme_dark)))
        activity.recreate()
        waitFor(hasText(name(R.string.theme_dark)))
        assertThat(ShadowDialog.getLatestDialog().window!!.blocksScreenshots()).isFalse()
    }

    @Test
    fun `with the app lock on they are blocked all the time`() {
        whileMainGoesOn { preferences.setAppLockEnabled(true) }
        val activity = start(launcherIcon)
        fun waitBlockedFor(matcher: SemanticsMatcher) = rule.waitUntil(TIMEOUT_MS) {
            assertThat(activity.blocksScreenshots()).isTrue()
            rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
        waitBlockedFor(lockScreen)
        AppLock.markUnlocked()
        waitBlockedFor(home)
        activity.recreate()
        waitBlockedFor(home)
    }

    @Test
    fun `once a share sheet is closed, leaving the app locks it at once again`() {
        whileMainGoesOn { preferences.setAppLockEnabled(true) }
        val activity = start(launcherIcon)
        activity.unlock()
        waitFor(home)

        // A share sheet covers the activity and pauses it, but does not stop it
        AppLock.expectReturn()
        activity.pause().resume()
        activity.pause().stop().start().resume()
        waitFor(lockScreen)
    }

    @Test
    fun `a tap that went through another app's window does not count`() {
        val activity = start(launcherIcon)
        waitFor(home)
        val gear = rule.onNode(hasContentDescription(name(R.string.nav_settings)) and hasClickAction())
            .fetchSemanticsNode().boundsInWindow.center

        repeat(2) { activity.get().touch(gear, MotionEvent.FLAG_WINDOW_IS_OBSCURED) }
        rule.waitForIdle()
        waitFor(home)
        assertThat(ShadowToast.getTextOfLatestToast()).isEqualTo(name(R.string.screen_covered))
        activity.get().touch(gear, flags = 0)
        waitFor(settings)
        assertThat(ShadowToast.shownToastCount()).isEqualTo(1)
    }

    @Test
    fun `nor does it in a dialog`() {
        start(launcherIcon)
        tap(R.string.nav_settings)
        waitFor(settings)
        rule.onNode(hasText(name(R.string.settings_theme)) and hasClickAction()).performScrollTo().performClick()
        val dark = hasText(name(R.string.theme_dark)) and hasAnyAncestor(isDialog())
        waitFor(dark)

        fun touch(flags: Int) {
            val choice = rule.onNode(dark).fetchSemanticsNode()
            rule.runOnUiThread { choice.tapInItsWindow(flags) }
            rule.waitForIdle()
        }
        touch(MotionEvent.FLAG_WINDOW_IS_OBSCURED)
        rule.onNode(dark).assertExists()
        assertThat(whileMainGoesOn { preferences.themeMode.first() }).isNotEqualTo(ThemeMode.DARK)
        touch(flags = 0)
        rule.waitUntil(TIMEOUT_MS) { whileMainGoesOn { preferences.themeMode.first() } == ThemeMode.DARK }
    }

    private fun MainActivity.touch(at: Offset, flags: Int) {
        val finger = MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_FINGER }
        val place = MotionEvent.PointerCoords().apply { x = at.x; y = at.y; pressure = 1f; size = 1f }
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEachIndexed { index, action ->
            val event = MotionEvent.obtain(
                0L, index * 50L, action, 1, arrayOf(finger), arrayOf(place), 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, flags
            )
            window.decorView.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun `an old export and data replaced long ago are deleted, also while the app is not set up`() {
        val export = File(app.cacheDir, "exports/transactions.csv").apply {
            parentFile!!.mkdirs()
            writeText("Date,Amount")
            setLastModified(System.currentTimeMillis() - 2L * 24 * 60 * 60 * 1000)
        }
        val replaced = "replaced_by_restore:alex"
        asJustInstalled()
        whileMainGoesOn {
            database.walletDao().insertWallet(Wallet(id = "w", name = "Pocket", balance = BigDecimal.TEN).toEntity(replaced))
        }
        start(launcherIcon)
        waitFor(firstScreen)
        rule.waitUntil(TIMEOUT_MS) {
            rule.waitForIdle()
            !export.exists() && whileMainGoesOn { database.ownerDao().lastChanges() }.isEmpty()
        }
    }

    private companion object {
        /** The first start loads the whole app, which takes long on a busy machine. */
        const val TIMEOUT_MS = 60_000L

        /** An empty database, new ids, and notes about the start that hold nothing about anyone. */
        val FILES_OF_A_NEW_APP = setOf(
            "databases/wallet_database", "databases/wallet_database-journal", "cache/wallet_database.lck",
            "no_backup/data_owner", "no_backup/guest_id", "no_backup/crash/starts", "shared_prefs/db_recovery.xml"
        )
    }
}
