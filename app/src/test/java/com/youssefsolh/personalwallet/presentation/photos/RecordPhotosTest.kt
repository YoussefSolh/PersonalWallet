package com.youssefsolh.personalwallet.presentation.photos

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.data.repository.AttachmentRepositoryImpl
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.receipt.PictureContents
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import com.youssefsolh.personalwallet.testutil.TestPictures
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Adding a photo, looking at it, sharing and deleting it as the user does it, down to the encrypted
 * file and the database. Only the other apps are played: the camera, the photo picker and the share sheet.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RecordPhotosTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val database = Room.inMemoryDatabaseBuilder(context, WalletDatabase::class.java).allowMainThreadQueries().build()
    private val owner: DataOwner = mockk { coEvery { id() } returns "alex" }
    private val inbox = PictureInbox(context)
    private val attachments = AttachmentRepositoryImpl(
        context, database.attachmentDao(), PhotoStore(context), inbox, owner, RoomTransactionRunner(database, owner)
    )
    private val cameraFolder = File(context.cacheDir, "camera")
    private val photoFolder = File(context.noBackupFilesDir, "photos")
    private val picture by lazy { TestPictures.jpeg(TestPictures.corners(300, 200)) }

    @Before
    fun setUp() {
        // It remembers the app's folders, and they are others in every test
        val info = ProviderInfo().apply { authority = "${context.packageName}.fileprovider"; grantUriPermissions = true }
        Robolectric.buildContentProvider(FileProvider::class.java).create(info)
        AppLock.markUnlocked()
    }

    @After
    fun tearDown() {
        database.close()
        leaveAndComeBack()
        leaveAndComeBack()
    }

    /** As in MainActivity: while the app is locked, nothing of it is on the screen. */
    private var isLocked by mutableStateOf(false)

    /** What the form was told last. */
    private var hasPhotos: Boolean? = null

    private fun show(hasCamera: Boolean) {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, hasCamera)
        val afterClosing = AfterClosing(CoroutineScope(Dispatchers.Main.immediate)) {}
        val viewModel = RecordPhotosViewModel("t", attachments, inbox, afterClosing, { PictureContents() }, SavedStateHandle())
        rule.setContent {
            val app = rememberSaveableStateHolder()
            if (!isLocked) app.SaveableStateProvider("app") { RecordPhotos(viewModel, Modifier, onHasPhotosChanged = { hasPhotos = it }) }
        }
        waitFor(button(R.string.photos_add))
    }

    private fun button(@StringRes name: Int): SemanticsMatcher =
        (hasText(context.getString(name)) or hasContentDescription(context.getString(name))) and hasClickAction()

    private fun waitFor(what: SemanticsMatcher) =
        rule.waitUntil(WAIT_MILLIS) { rule.onAllNodes(what).fetchSemanticsNodes().size == 1 }

    private fun tap(what: SemanticsMatcher) {
        waitFor(what)
        rule.onNode(what).performClick()
        rule.waitForIdle()
    }

    private fun photo(number: Int, count: Int) = hasContentDescription(context.getString(R.string.photos_position, number, count))

    private fun stored(): List<Attachment> = runBlocking { attachments.observePhotos("t").first() }

    /**
     * The screen shows a deletion before it is written, so it says nothing about the database. The main thread works only
     * while the test waits for the screen, and what it still has to do would otherwise never be done.
     */
    private fun waitForStored(count: Int) = rule.waitUntil(WAIT_MILLIS) {
        rule.waitForIdle()
        stored().size == count
    }

    /** What the app asked another app for. */
    private fun request(): Intent = shadowOf(rule.activity).nextStartedActivityForResult.intent

    private fun Intent.answer(result: Int, data: Intent? = null) {
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(this, result, data) }
        rule.waitForIdle()
    }

    private fun Intent.addressForPhoto(): Uri = IntentCompat.getParcelableExtra(this, MediaStore.EXTRA_OUTPUT, Uri::class.java)!!

    /** What a camera app does with such a request. */
    private fun Intent.photograph() {
        context.contentResolver.openOutputStream(addressForPhoto(), "w")!!.use { it.write(picture) }
        answer(Activity.RESULT_OK)
    }

    private fun leaveAndComeBack() {
        AppLock.onAppHidden()
        AppLock.onAppShown()
    }

    @Test
    fun `a photo is taken, seen large, shared, deleted and brought back`() {
        show(hasCamera = true)

        // Changing one's mind in the camera leaves nothing
        tap(button(R.string.photos_add))
        tap(button(R.string.photos_take))
        request().answer(Activity.RESULT_CANCELED)
        assertThat(cameraFolder.list()).isEmpty()
        assertThat(hasPhotos).isFalse()

        tap(button(R.string.photos_add))
        tap(button(R.string.photos_take))
        val request = request()
        assertThat(request.action).isEqualTo(MediaStore.ACTION_IMAGE_CAPTURE)
        assertThat(request.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION).isNotEqualTo(0)
        assertThat(request.addressForPhoto().scheme).isEqualTo("content")
        // The app opened the camera itself, so coming back does not ask to unlock it
        leaveAndComeBack()
        assertThat(AppLock.unlocked.value).isTrue()
        request.photograph()

        waitFor(photo(1, 1))
        assertThat(hasPhotos).isTrue()
        assertThat(cameraFolder.list()).isEmpty()
        val file = File(photoFolder, stored().single().fileName)
        assertThat(photoFolder.listFiles()).asList().containsExactly(file)
        assertThat(file.readBytes().copyOf(2)).isNotEqualTo(picture.copyOf(2))

        tap(photo(1, 1))
        val share = button(R.string.photos_share)
        waitFor(share)
        rule.onNode(photo(1, 1) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        tap(share)
        val sheet = shadowOf(context).nextStartedActivity
        assertThat(sheet.action).isEqualTo(Intent.ACTION_CHOOSER)
        val send = IntentCompat.getParcelableExtra(sheet, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertThat(send.type).isEqualTo("image/jpeg")
        assertThat(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!.lastPathSegment).isEqualTo(stored().single().id)

        // With the last photo the viewer closes, and the way back is next to where the photo was
        tap(button(R.string.photos_delete))
        waitFor(hasText(context.getString(R.string.photos_deleted)))
        assertThat(rule.onAllNodes(isDialog()).fetchSemanticsNodes()).isEmpty()
        waitForStored(count = 0)
        assertThat(hasPhotos).isFalse()
        assertThat(file.exists()).isTrue()
        tap(button(R.string.action_undo))
        waitFor(photo(1, 1))
        waitForStored(count = 1)
    }

    /** Whoever takes longer in the camera has to unlock the app first. */
    @Test
    fun `a photo that arrives while the app is locked is there once it is unlocked`() {
        show(hasCamera = true)
        tap(button(R.string.photos_add))
        tap(button(R.string.photos_take))
        val request = request()
        isLocked = true
        rule.waitForIdle()
        rule.onNode(button(R.string.photos_add)).assertDoesNotExist()

        request.photograph()
        assertThat(stored()).isEmpty()
        isLocked = false
        waitFor(photo(1, 1))
        assertThat(stored()).hasSize(1)
        assertThat(cameraFolder.list()).isEmpty()
    }

    @Test
    fun `without a camera the photo picker opens at once`() {
        show(hasCamera = false)
        tap(button(R.string.photos_add))
        val request = request()
        assertThat(request.action).isEqualTo(MediaStore.ACTION_PICK_IMAGES)
        assertThat(request.type).isEqualTo("image/*")

        val chosen = Uri.parse("content://media/picker/7")
        shadowOf(context.contentResolver).registerInputStreamSupplier(chosen) { ByteArrayInputStream(picture) }
        request.answer(Activity.RESULT_OK, Intent().setData(chosen))
        waitFor(photo(1, 1))

        // One that is no picture is refused with a reason, and the first one stays
        tap(button(R.string.photos_add))
        shadowOf(context.contentResolver).registerInputStreamSupplier(chosen) { ByteArrayInputStream("no picture".toByteArray()) }
        request().answer(Activity.RESULT_OK, Intent().setData(chosen))
        waitFor(hasText(context.getString(R.string.error_photo_unreadable)))
        rule.onNode(photo(1, 1)).assertIsDisplayed()
        assertThat(stored()).hasSize(1)
    }

    private companion object {
        const val WAIT_MILLIS = 20_000L
    }
}
