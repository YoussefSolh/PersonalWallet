package com.youssefsolh.personalwallet.presentation.backup

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.backup.AutoBackupInterval
import com.youssefsolh.personalwallet.data.backup.AutoBackupScheduler
import com.youssefsolh.personalwallet.data.backup.AutoBackupSettings
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.backup.BackupKeeper
import com.youssefsolh.personalwallet.data.backup.BackupRestorer
import com.youssefsolh.personalwallet.data.backup.BackupSource
import com.youssefsolh.personalwallet.data.backup.DriveBackupTarget
import com.youssefsolh.personalwallet.data.backup.FolderBackupTarget
import com.youssefsolh.personalwallet.data.backup.PhotoReturn
import com.youssefsolh.personalwallet.data.backup.StoredBackup
import com.youssefsolh.personalwallet.data.backup.folder.BackupFolder
import com.youssefsolh.personalwallet.data.backup.folder.ChosenFolder
import com.youssefsolh.personalwallet.data.backup.folder.FolderStorage
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.data.remote.drive.DriveConnection
import com.youssefsolh.personalwallet.data.remote.drive.DriveStorage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.AlertKind
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackedUpReminders
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.usecase.SetUpUseCase
import com.youssefsolh.personalwallet.presentation.lockedcopy.PasswordQuestion
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.FakeAlertStore
import com.youssefsolh.personalwallet.testutil.FakeBackupLockControl
import com.youssefsolh.personalwallet.testutil.FakeReminderStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class RestoreViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val restorer: BackupRestorer = mockk()
    private val keeper: BackupKeeper = mockk()
    private val photoReturn: PhotoReturn = mockk()
    private val folder: BackupFolder = mockk()
    private val drive: DriveConnection = mockk()
    private val driveStorage: DriveStorage = mockk()
    private val folderStorage: FolderStorage = mockk()
    private val scheduler: AutoBackupScheduler = mockk(relaxUnitFun = true)
    private val userPreferences: UserPreferences = mockk()
    private val attachmentRepository: AttachmentRepository = mockk()
    private val lockControl = FakeBackupLockControl()
    private val reminders = FakeReminderStore()
    private var isAllowed = true
    private val notifier: ReminderNotifier = mockk { every { isAllowed() } answers { this@RestoreViewModelTest.isAllowed } }
    private val alerts = FakeAlertStore()
    private val setUp: SetUpUseCase = mockk()

    private val automatic = MutableStateFlow(mapOf("u" to AutoBackupSettings(), FolderStorage.RECORD_ID to AutoBackupSettings()))
    private val address = MutableStateFlow<String?>(null)
    private val chosen = MutableStateFlow<ChosenFolder?>(null)
    private val photosBack = MutableStateFlow(PhotoReturn.State())

    private val file: Uri = mockk()
    private val picked: Uri = mockk()
    private val older = stored("b1", time = 1_000)
    private val newer = stored("b2", time = 2_000)
    private val wallet = Wallet(id = "w", name = "Pocket", balance = BigDecimal.ONE)
    private val data = BackupData(
        wallets = listOf(wallet, wallet.copy(id = "g", name = "Holiday", kind = WalletKind.SAVINGS)),
        transactions = emptyList(),
        categories = emptyList(),
        attachments = listOf(Attachment("a", "t", "lunch", "key", "sum", 1)),
        timestamp = 7L
    )
    private val opened = BackupFiles.Opened(data, isArchive = false)

    private val viewModel by lazy {
        RestoreViewModel(
            restorer, keeper, photoReturn, folder, drive, driveStorage, scheduler, userPreferences, attachmentRepository, lockControl, reminders, notifier, alerts, setUp
        )
    }
    private val state get() = viewModel.uiState.value

    private fun stored(name: String, time: Long, isWhole: Boolean = true) = StoredBackup("key of $name", name, time, size = 5, isOwn = true, isWhole = isWhole)
    private fun <T> failure(error: DomainError) = Result.failure<T>(DomainException(error))

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        coEvery { setUp.isNeeded() } returns true
        every { photoReturn.state } returns photosBack
        every { folder.chosen } returns chosen
        coEvery { folder.storageOf(picked) } returns folderStorage
        coEvery { folder.nameOf(picked) } returns "Backups"
        every { folderStorage.place } returns BackupPlace.FOLDER
        every { folderStorage.uri } returns picked
        coEvery { folderStorage.recordId() } returns FolderStorage.RECORD_ID
        coEvery { keeper.list(folderStorage) } returns Result.success(listOf(newer, older))
        every { drive.address } returns address
        every { driveStorage.place } returns BackupPlace.DRIVE
        coEvery { driveStorage.recordId() } returns "u"
        coEvery { keeper.look(driveStorage) } returns Result.success(listOf(newer, older))
        every { userPreferences.autoBackup(any()) } answers { automatic.map { it.getValue(firstArg()) } }
        coEvery { attachmentRepository.countMissing() } returns 0
        coEvery { restorer.open(any(), any()) } returns Result.success(opened)
        coEvery { restorer.restore(any(), any(), any()) } returns Result.success(0)
        coEvery { restorer.hasLockedNeighbors(any()) } returns false
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** There is data on this phone already. */
    private fun withData() = coEvery { setUp.isNeeded() } returns false

    // What there is to restore

    @Test
    fun `a folder shows its backups, and only hints at those that have not arrived`() = runTest(testDispatcher) {
        coEvery { keeper.list(folderStorage) } returns Result.success(listOf(newer, stored("part", 1_500, isWhole = false), older))
        viewModel.openFolder(picked)
        advanceUntilIdle()
        assertThat(state.folder).isEqualTo(OpenedFolder("Backups", listOf(newer, older), hasParts = true))
        assertThat(state.isLoadingFolder).isFalse()
    }

    @Test
    fun `the folder that backups go to is opened by itself`() = runTest(testDispatcher) {
        chosen.value = ChosenFolder(picked, "Backups", isOnThisPhone = false)
        viewModel
        advanceUntilIdle()
        assertThat(state.folder?.backups).containsExactly(newer, older).inOrder()
    }

    @Test
    fun `a folder that can't be read says why`() = runTest(testDispatcher) {
        coEvery { keeper.list(folderStorage) } returns failure(DomainError.FOLDER_NO_ANSWER)
        viewModel.openFolder(picked)
        advanceUntilIdle()
        assertThat(state.folder).isNull()
        assertThat(state.folderError).isEqualTo(UiText.Resource(R.string.error_folder_no_answer))
    }

    @Test
    fun `backups in Google Drive are listed once it is connected`() = runTest(testDispatcher) {
        viewModel
        advanceUntilIdle()
        assertThat(state.driveBackups).isEmpty()
        coVerify(exactly = 0) { keeper.look(any()) }

        coEvery { drive.connect() } answers { address.value = ALEX; null }
        viewModel.connectDrive()
        advanceUntilIdle()
        assertThat(state.driveAccount).isEqualTo(ALEX)
        assertThat(state.driveBackups).containsExactly(newer, older).inOrder()
    }

    @Test
    fun `a missing permission is offered, not explained as an error`() = runTest(testDispatcher) {
        address.value = ALEX
        coEvery { keeper.look(driveStorage) } returns failure(DomainError.DRIVE_PERMISSION_NEEDED)
        viewModel
        advanceUntilIdle()
        assertThat(state.needsPermission).isTrue()
    }

    @Test
    fun `with the last backup in Google Drive the photos go too`() = runTest(testDispatcher) {
        address.value = ALEX
        coEvery { driveStorage.delete(any()) } returns Unit
        coEvery { driveStorage.deleteAllPhotos() } returns Unit
        viewModel
        advanceUntilIdle()

        coEvery { keeper.look(driveStorage) } returns Result.success(listOf(older))
        viewModel.deleteDriveBackup(newer)
        advanceUntilIdle()
        assertThat(state.driveBackups).containsExactly(older)
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_deleted))
        coVerify(exactly = 0) { driveStorage.deleteAllPhotos() }

        coEvery { keeper.look(driveStorage) } returns Result.success(emptyList())
        viewModel.deleteDriveBackup(older)
        advanceUntilIdle()
        coVerify(exactly = 1) { driveStorage.deleteAllPhotos() }
    }

    // On a new phone

    @Test
    fun `where there is no data yet a file is restored right away`() = runTest(testDispatcher) {
        viewModel.restoreFile(file)
        advanceUntilIdle()
        coVerify(exactly = 1) { restorer.restore(BackupSource.File(file), data, null) }
        assertThat(state.opened).isNull()
        assertThat(state.isDone).isTrue()
    }

    @Test
    fun `after a backup from a folder the app offers to go on there`() = runTest(testDispatcher) {
        coEvery { folder.choose(picked) } returns ChosenFolder(picked, "Backups", isOnThisPhone = false)
        viewModel.openFolder(picked)
        advanceUntilIdle()
        viewModel.restoreFromFolder(newer)
        advanceUntilIdle()
        assertThat(state.finished?.goOnIn).isEqualTo(BackupPlace.FOLDER)
        assertThat(state.isDone).isFalse()

        viewModel.onGoOnAnswered(true)
        advanceUntilIdle()
        coVerifyOrder {
            folder.choose(picked)
            scheduler.change(FolderBackupTarget.NAME, match { it(AutoBackupSettings()).interval == AutoBackupInterval.DAILY })
        }
        assertThat(state.isDone).isTrue()
    }

    @Test
    fun `not now is an answer too`() = runTest(testDispatcher) {
        address.value = ALEX
        viewModel
        advanceUntilIdle()
        viewModel.restoreFromDrive(newer)
        advanceUntilIdle()
        assertThat(state.finished?.goOnIn).isEqualTo(BackupPlace.DRIVE)
        viewModel.onGoOnAnswered(false)
        advanceUntilIdle()
        assertThat(state.isDone).isTrue()
        coVerify(exactly = 0) { scheduler.change(any(), any()) }

        // Drive goes on without a folder
        viewModel.onGoOnAnswered(true)
        advanceUntilIdle()
        coVerify(exactly = 1) { scheduler.change(DriveBackupTarget.NAME, any()) }
        coVerify(exactly = 0) { folder.choose(any()) }
    }

    @Test
    fun `photos that are missing are mentioned, and why`() = runTest(testDispatcher) {
        coEvery { attachmentRepository.countMissing() } returns 1
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.finished).isEqualTo(FinishedRestore(photosMissing = 1, isFileWithoutPhotos = true))
        assertThat(state.isDone).isFalse()
        viewModel.finish()
        assertThat(state.isDone).isTrue()
    }

    @Test
    fun `photos that are on their way are no missing ones`() = runTest(testDispatcher) {
        automatic.value += FolderStorage.RECORD_ID to AutoBackupSettings(AutoBackupInterval.DAILY)
        coEvery { attachmentRepository.countMissing() } returns 12
        coEvery { restorer.restore(any(), any(), any()) } answers {
            photosBack.value = PhotoReturn.State(toCome = 12)
            Result.success(12)
        }
        viewModel.openFolder(picked)
        advanceUntilIdle()
        viewModel.restoreFromFolder(newer)
        advanceUntilIdle()
        assertThat(state.finished).isEqualTo(FinishedRestore())
        assertThat(state.photosToCome).isEqualTo(12)
        assertThat(state.isDone).isFalse()
    }

    // Where there is data already

    @Test
    fun `a backup replaces data only after a yes`() = runTest(testDispatcher) {
        withData()
        viewModel.restoreFile(file)
        advanceUntilIdle()
        // A savings goal is not a wallet to the user, and a single file has no photos
        assertThat(state.opened).isEqualTo(PickedBackup(7L, walletCount = 1, transactionCount = 0, photoCount = 1, photosComeAlong = false))

        viewModel.onReplaceAnswered(false)
        advanceUntilIdle()
        assertThat(state.opened).isNull()
        coVerify(exactly = 0) { restorer.restore(any(), any(), any()) }

        viewModel.restoreFile(file)
        advanceUntilIdle()
        viewModel.onReplaceAnswered(true)
        advanceUntilIdle()
        coVerify(exactly = 1) { restorer.restore(BackupSource.File(file), data, null) }
        // It always says that it is done, and asks nothing about new backups
        assertThat(state.finished).isEqualTo(FinishedRestore(isFileWithoutPhotos = true))
        assertThat(state.isDone).isFalse()
    }

    @Test
    fun `photos next to a backup and in an archive come along`() = runTest(testDispatcher) {
        withData()
        viewModel.openFolder(picked)
        advanceUntilIdle()
        viewModel.restoreFromFolder(newer)
        advanceUntilIdle()
        assertThat(state.opened?.photosComeAlong).isTrue()
        viewModel.onReplaceAnswered(false)

        coEvery { restorer.open(any(), any()) } returns Result.success(opened.copy(isArchive = true))
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.opened?.photosComeAlong).isTrue()
    }

    @Test
    fun `something that is no backup is refused in plain words`() = runTest(testDispatcher) {
        coEvery { restorer.open(any(), any()) } returns failure(DomainError.NOT_A_BACKUP_FILE)
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_not_a_backup_file))
        assertThat(state.isDone).isFalse()
        assertThat(state.job).isNull()
    }

    @Test
    fun `a restore that fails says so, and can be tried again`() = runTest(testDispatcher) {
        coEvery { restorer.restore(any(), any(), any()) } returns Result.failure(IllegalStateException("secret detail"))
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.backup_file_read_failed))
        assertThat(state.isDone).isFalse()

        coEvery { restorer.restore(any(), any(), any()) } returns Result.success(0)
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.isDone).isTrue()
    }

    // With a password

    private fun locked(right: String = "right") {
        coEvery { restorer.open(any(), any()) } answers {
            when (secondArg<CharArray?>()?.let { String(it) }) {
                null -> failure(DomainError.PASSWORD_NEEDED)
                right -> Result.success(opened)
                else -> failure(DomainError.WRONG_PASSWORD)
            }
        }
    }

    @Test
    fun `a locked backup asks for its password until it is right, and then the password is wiped`() = runTest(testDispatcher) {
        locked()
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.question).isEqualTo(PasswordQuestion(canLockNew = true))
        assertThat(state.message).isNull()

        val wrong = "wrong".toCharArray()
        viewModel.onPassword(wrong, lockNew = false)
        // The dialog stays, so that what was typed stays
        assertThat(state.question).isEqualTo(PasswordQuestion(isChecking = true, canLockNew = true))
        advanceUntilIdle()
        assertThat(state.question).isEqualTo(PasswordQuestion(wasWrong = true, canLockNew = true))

        val right = "right".toCharArray()
        viewModel.onPassword(right, lockNew = false)
        assertThat(String(wrong)).isEqualTo("\u0000".repeat(5))
        advanceUntilIdle()
        assertThat(state.question).isNull()
        assertThat(state.isDone).isTrue()
        assertThat(String(right)).isEqualTo("\u0000".repeat(5))
        assertThat(lockControl.password).isNull()
    }

    @Test
    fun `the password can go on locking new backups on this phone, but only once the data is back`() = runTest(testDispatcher) {
        locked()
        coEvery { restorer.restore(any(), any(), any()) } answers {
            assertThat(lockControl.password).isNull()
            Result.success(0)
        }
        viewModel.restoreFile(file)
        advanceUntilIdle()
        viewModel.onPassword("right".toCharArray(), lockNew = true)
        advanceUntilIdle()
        assertThat(lockControl.password).isEqualTo("right")
        assertThat(state.isDone).isTrue()
    }

    @Test
    fun `where new backups are locked already there is nothing to offer`() = runTest(testDispatcher) {
        lockControl.turnOn("own".toCharArray())
        locked()
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.question).isEqualTo(PasswordQuestion(canLockNew = false))
    }

    @Test
    fun `whoever gives up at the password has changed nothing`() = runTest(testDispatcher) {
        locked()
        viewModel.restoreFile(file)
        advanceUntilIdle()
        viewModel.onPasswordDismissed()
        advanceUntilIdle()
        assertThat(state.question).isNull()
        coVerify(exactly = 0) { restorer.restore(any(), any(), any()) }
    }

    @Test
    fun `whoever gives up while the password is tried has changed nothing either`() = runTest(testDispatcher) {
        for (password in listOf("right", "wrong")) {
            locked()
            viewModel.restoreFile(file)
            advanceUntilIdle()
            val tried = CompletableDeferred<Unit>()
            coEvery { restorer.open(any(), any()) } coAnswers {
                tried.await()
                if (password == "right") Result.success(opened) else failure(DomainError.WRONG_PASSWORD)
            }
            viewModel.onPassword(password.toCharArray(), lockNew = true)
            advanceUntilIdle()
            viewModel.onPasswordDismissed()
            tried.complete(Unit)
            advanceUntilIdle()
            coVerify(exactly = 0) { restorer.restore(any(), any(), any()) }
            assertThat(state.message).isNull()
            assertThat(state.isDone).isFalse()
            assertThat(state.job).isNull()
        }
    }

    @Test
    fun `whoever wanted new backups locked hears when that did not work`() = runTest(testDispatcher) {
        locked()
        lockControl.problem = IllegalStateException("The Keystore does not answer")
        viewModel.restoreFile(file)
        advanceUntilIdle()
        viewModel.onPassword("right".toCharArray(), lockNew = true)
        advanceUntilIdle()
        assertThat(state.finished).isEqualTo(FinishedRestore(isFileWithoutPhotos = true, isNotLocked = true))
        assertThat(state.isDone).isFalse()
    }

    @Test
    fun `the password is kept until the question about the data is answered`() = runTest(testDispatcher) {
        withData()
        locked()
        viewModel.restoreFile(file)
        advanceUntilIdle()
        val password = "right".toCharArray()
        viewModel.onPassword(password, lockNew = false)
        advanceUntilIdle()
        assertThat(state.opened).isNotNull()
        assertThat(String(password)).isEqualTo("right")

        viewModel.onReplaceAnswered(true)
        advanceUntilIdle()
        coVerify(exactly = 1) { restorer.restore(any(), data, any()) }
        assertThat(String(password)).isEqualTo("\u0000".repeat(5))
    }

    private companion object {
        const val ALEX = "alex@example.com"
    }

    // Reminders

    /** The backup sets the reminders like this. */
    private fun brings(settings: ReminderSettings) = coEvery { restorer.restore(any(), any(), any()) } answers {
        reminders.settings.value = settings
        Result.success(0)
    }

    @Test
    fun `reminders that the backup has switched off are named, also on a new phone`() = runTest(testDispatcher) {
        reminders.settings.value = ReminderSettings(debts = false)
        brings(ReminderSettings(bills = false, debts = false, card = CardReminderPlan(kind = AlertKind.IN_APP), evening = true))
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.finished?.silencedReminders).containsExactly(R.string.reminders_bills, R.string.reminders_cards).inOrder()
        assertThat(state.isDone).isFalse()
    }

    @Test
    fun `reminders that stay on or come on need no word`() = runTest(testDispatcher) {
        reminders.settings.value = ReminderSettings(bills = false)
        brings(ReminderSettings(morningTime = 60, evening = true))
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.finished?.silencedReminders).isEmpty()
        assertThat(state.isDone).isTrue()
    }

    private fun openedWith(vararg cards: Wallet) = coEvery { restorer.open(any(), any()) } returns
        Result.success(BackupFiles.Opened(data.copy(wallets = data.wallets + cards), isArchive = false))

    private fun card(plan: CardReminderPlan?) = wallet.copy(id = "visa$plan", kind = WalletKind.CARD, cardReminders = plan?.toText())

    @Test
    fun `where data was replaced every other change is named as well`() = runTest(testDispatcher) {
        withData()
        reminders.settings.value = ReminderSettings(debts = false)
        brings(
            ReminderSettings(card = CardReminderPlan(kind = AlertKind.QUIET), daysBefore = 7, added = false, evening = true, morningTime = 60)
        )
        viewModel.restoreFile(file)
        advanceUntilIdle()
        viewModel.onReplaceAnswered(true)
        advanceUntilIdle()
        assertThat(state.finished?.silencedReminders).containsExactly(R.string.reminders_added)
        assertThat(state.finished?.changedReminders).containsExactly(
            R.string.reminders_debts, R.string.reminders_cards, R.string.reminders_before, R.string.reminders_time, R.string.reminders_evening
        ).inOrder()
    }

    @Test
    fun `the plan for all cards is not mentioned when each has its own`() = runTest(testDispatcher) {
        openedWith(card(CardReminderPlan()))
        brings(ReminderSettings(card = CardReminderPlan(isOn = false)))
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.finished?.silencedReminders).isEmpty()

        openedWith(card(CardReminderPlan()), card(null))
        reminders.settings.value = ReminderSettings()
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.finished?.silencedReminders).containsExactly(R.string.reminders_cards)
    }

    @Test
    fun `on a new phone that lets no notification through it says so before the app opens`() = runTest(testDispatcher) {
        isAllowed = false
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.finished?.areRemindersBlocked).isTrue()
        assertThat(state.isDone).isFalse()

        viewModel.onNotificationsAnswered()
        advanceUntilIdle()
        assertThat(state.finished?.wasRefused).isTrue()
        assertThat(alerts.wasAsked()).isTrue()
        // Back from the phone's settings
        isAllowed = true
        viewModel.checkPhone()
        assertThat(state.finished?.areRemindersBlocked).isFalse()
        assertThat(state.isDone).isFalse()
    }

    @Test
    fun `without a reminder nobody has to allow notifications, and one for a single card is enough`() = runTest(testDispatcher) {
        isAllowed = false
        val nothing = ReminderSettings(bills = false, debts = false, card = CardReminderPlan(isOn = false), added = false, lowBalance = false, runsShort = false)
        reminders.settings.value = nothing
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.finished?.areRemindersBlocked).isFalse()

        openedWith(card(CardReminderPlan()))
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.finished?.areRemindersBlocked).isTrue()
    }

    @Test
    fun `the question before a restore knows whether the backup sets the reminders`() = runTest(testDispatcher) {
        withData()
        for (settings in listOf(null, BackedUpReminders())) {
            coEvery { restorer.open(any(), any()) } returns Result.success(BackupFiles.Opened(data.copy(reminders = settings), isArchive = false))
            viewModel.restoreFile(file)
            advanceUntilIdle()
            assertThat(state.opened?.setsReminders).isEqualTo(settings != null)
            viewModel.onReplaceAnswered(false)
            advanceUntilIdle()
        }
    }

    // A lock that is missing

    @Test
    fun `on a new phone a backup without a lock is asked about when others there have one`() = runTest(testDispatcher) {
        coEvery { restorer.hasLockedNeighbors(any()) } returns true
        viewModel.openFolder(picked)
        advanceUntilIdle()
        viewModel.restoreFromFolder(newer)
        advanceUntilIdle()
        assertThat(state.opened?.isUnexpectedlyOpen).isTrue()
        assertThat(state.opened?.replacesData).isFalse()
        coVerify(exactly = 0) { restorer.restore(any(), any(), any()) }

        viewModel.onReplaceAnswered(true)
        advanceUntilIdle()
        coVerify(exactly = 1) { restorer.restore(any(), data, null) }
        // Still a new phone, which is asked about its backups
        assertThat(state.finished?.goOnIn).isEqualTo(BackupPlace.FOLDER)
    }

    @Test
    fun `where backups have a password, one without is asked about, and one with it is not`() = runTest(testDispatcher) {
        lockControl.turnOn("a password".toCharArray())
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.opened?.isUnexpectedlyOpen).isTrue()
        viewModel.onReplaceAnswered(false)
        advanceUntilIdle()
        coVerify(exactly = 0) { restorer.restore(any(), any(), any()) }

        coEvery { restorer.open(any(), any()) } returns Result.success(opened.copy(isLocked = true))
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.opened).isNull()
        coVerify(exactly = 1) { restorer.restore(any(), any(), any()) }
    }

    @Test
    fun `nobody who uses no password is asked about it`() = runTest(testDispatcher) {
        withData()
        viewModel.restoreFile(file)
        advanceUntilIdle()
        assertThat(state.opened?.isUnexpectedlyOpen).isFalse()
        assertThat(state.opened?.replacesData).isTrue()
    }
}
