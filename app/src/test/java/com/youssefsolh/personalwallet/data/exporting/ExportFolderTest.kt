package com.youssefsolh.personalwallet.data.exporting

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class ExportFolderTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val exports = File(context.cacheDir, "exports")
    private val folder = ExportFolder(context)

    @After
    fun tearDown() {
        exports.deleteRecursively()
    }

    private fun names() = exports.walk().filter { it.isFile }.map { it.name }.toList()

    private suspend fun create(name: String = "tables.zip", content: String = "content") = folder.create(name) { it.write(content.toByteArray()) }

    @Test
    fun `a file has its name and what was written into it`() = runBlocking<Unit> {
        val file = create()
        assertThat(file.name).isEqualTo("tables.zip")
        assertThat(file.readText()).isEqualTo("content")
        // A second one of the same name is another file: an app may still be reading the first
        val second = create(content = "other")
        assertThat(file.readText()).isEqualTo("content")
        assertThat(second.readText()).isEqualTo("other")
    }

    @Test
    fun `a file that could not be written is not there`() = runBlocking<Unit> {
        val failure = runCatching {
            folder.create("tables.zip") {
                it.write(ByteArray(100_000))
                throw IOException("write failed: ENOSPC (No space left on device)")
            }
        }.exceptionOrNull()
        assertThat((failure as DomainException).error).isEqualTo(DomainError.STORAGE_FULL)
        assertThat(exports.list().orEmpty()).isEmpty()

        assertThat(runCatching { folder.create("tables.zip") { error("Something else") } }.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        assertThat(exports.list().orEmpty()).isEmpty()
    }

    @Test
    fun `cancelled half way through, nothing of it is left`() = runBlocking<Unit> {
        val isUnderway = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.Default) {
            folder.create("tables.zip") {
                it.write(ByteArray(100_000))
                isUnderway.complete(Unit)
                awaitCancellation()
            }
        }
        isUnderway.await()
        assertThat(names()).containsExactly("tables.zip")
        job.cancel(CancellationException("Enough"))
        job.join()
        assertThat(exports.list().orEmpty()).isEmpty()
    }

    @Test
    fun `clearing away keeps what is being written and what is new`() = runBlocking<Unit> {
        val old = create("old.zip")
        val new = create("new.zip")
        checkNotNull(old.parentFile).setLastModified(System.currentTimeMillis() - 25 * 3_600_000L)
        val isUnderway = CompletableDeferred<Unit>()
        val mayGoOn = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.Default) {
            folder.create("slow.zip") {
                isUnderway.complete(Unit)
                mayGoOn.await()
                it.write(1)
            }
        }
        isUnderway.await()
        folder.deleteOld()
        assertThat(names()).containsExactly("new.zip", "slow.zip")
        mayGoOn.complete(Unit)
        job.join()
        assertThat(names()).containsExactly("new.zip", "slow.zip")
        assertThat(new.exists()).isTrue()
    }

    @Test
    fun `what an app that crashed did not finish goes at the next start, however new it is`() = runBlocking<Unit> {
        File(exports, "unfinished-1").mkdirs()
        File(exports, "unfinished-1/tables.zip").writeText("half")
        // From a version that put all files side by side
        File(exports, "transactions_Cash_20250101_100000.csv").apply { writeText("old") }.setLastModified(1_000L)
        val fresh = File(exports, "transactions_Cash_20260101_100000.csv").apply { writeText("new") }

        ExportFolder(context).deleteOld()
        assertThat(exports.list().orEmpty().toList()).containsExactly(fresh.name)
    }

    @Test
    fun `a file is found again by its path, but nothing outside`() = runBlocking<Unit> {
        val file = create()
        assertThat(folder.find(folder.pathOf(file))).isEqualTo(file)
        File(context.cacheDir, "secret.txt").writeText("x")
        assertThat(folder.find("../secret.txt")).isNull()
        folder.delete(file)
        assertThat(folder.find(folder.pathOf(file))).isNull()
        assertThat(exports.list().orEmpty()).isEmpty()
        folder.deleteAll()
        assertThat(exports.exists()).isFalse()
    }

    @Test
    fun `a copy goes to the place the user has chosen`() = runBlocking<Unit> {
        val place = SavingPlace.prepare(context)
        val file = create(content = "x".repeat(200_000))
        assertThat(folder.copyTo(place, file).isSuccess).isTrue()
        assertThat(SavingPlace.content).isEqualTo("x".repeat(200_000))
        assertThat(SavingPlace.isDeleted).isFalse()
        assertThat(file.exists()).isTrue()
    }

    @Test
    fun `when saving fails, no empty file is left at that place`() = runBlocking<Unit> {
        val place = SavingPlace.prepare(context, isBroken = true)
        assertThat(folder.copyTo(place, create()).isFailure).isTrue()
        assertThat(SavingPlace.isDeleted).isTrue()
    }
}
