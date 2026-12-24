package com.youssefsolh.personalwallet.data.repository

import android.content.Context
import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.data.photos.PhotoCipher
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.data.photos.PictureReducer
import com.youssefsolh.personalwallet.data.photos.orStorageFull
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.PictureSource
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AttachmentRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: AttachmentDao,
    private val store: PhotoStore,
    private val inbox: PictureInbox,
    private val currentUserProvider: CurrentUserProvider,
    private val transactionRunner: TransactionRunner
) : AttachmentRepository {

    override fun observePhotos(recordId: String): Flow<List<Attachment>> = flow {
        // Only a backup made by somebody else can bring more than that
        val rows = dao.getForRecord(currentUserProvider.getCurrentUserId(), recordId, limit = AttachmentRepository.MAX_PER_RECORD)
        emitAll(rows.map { photos -> photos.map { it.toDomain() } })
    }

    override fun observeRecordsWithPhotos(): Flow<Set<String>> = flow {
        emitAll(dao.getRecordIds(currentUserProvider.getCurrentUserId()).map { it.toSet() })
    }

    /** One picture after the other: each takes a lot of memory while it is made smaller. */
    private val reducing = Mutex()

    override suspend fun add(recordId: String, picture: PictureSource): Result<Attachment> = withContext(Dispatchers.IO) {
        resultOf {
            val small = picture.use { reducing.withLock { PictureReducer.reduce(it) } }
            // Stopped half way, the file would be there without its key or the other way round
            withContext(NonCancellable) { store(recordId, small) }
        }
    }

    private suspend fun store(recordId: String, picture: ByteArray): Attachment {
        val photo = Attachment(
            id = UUID.randomUUID().toString(),
            recordId = recordId,
            fileName = store.newName(),
            fileKey = PhotoCipher.newKey(),
            checksum = PhotoStore.checksum(picture),
            size = picture.size.toLong()
        )
        store.hold(photo.fileName)
        try {
            store.write(photo.fileName, PhotoCipher.encrypt(picture, photo.fileKey))
            insert(photo)
            return photo
        } catch (e: Exception) {
            store.delete(photo.fileName)
            throw e.orStorageFull()
        } finally {
            store.release(photo.fileName)
        }
    }

    private suspend fun insert(photo: Attachment) = transactionRunner.runInTransaction {
        val userId = currentUserProvider.getCurrentUserId()
        if (dao.countForRecord(userId, photo.recordId) >= AttachmentRepository.MAX_PER_RECORD) {
            throw DomainException(DomainError.TOO_MANY_PHOTOS, "There is no room for another photo")
        }
        dao.insert(photo.toEntity(userId))
    }

    override suspend fun read(photo: Attachment): Result<ByteArray> = withContext(Dispatchers.IO) {
        resultOf { store.readPicture(photo) ?: throw DomainException(DomainError.PHOTO_DAMAGED, "The file is missing or damaged") }
    }

    override suspend fun delete(photo: Attachment): Result<Unit> = resultOf {
        store.hold(photo.fileName)
        try {
            dao.delete(photo.id, currentUserProvider.getCurrentUserId())
        } catch (e: Exception) {
            store.release(photo.fileName)
            throw e
        }
    }

    override suspend fun undoDelete(photo: Attachment): Result<Unit> = resultOf {
        insert(photo)
        store.release(photo.fileName)
    }

    override suspend fun finishDeleting(photos: List<Attachment>) {
        if (photos.isEmpty()) return
        photos.forEach { store.release(it.fileName) }
        deleteUnneededFiles()
    }

    override suspend fun discardUnsaved(recordId: String) {
        dao.deleteUnsaved(recordId)
        deleteUnneededFiles()
    }

    override suspend fun countMissing(): Int = withContext(Dispatchers.IO) {
        dao.getAll(currentUserProvider.getCurrentUserId()).first().count { !store.has(it.toDomain()) }
    }

    override suspend fun clearAway(now: Long) {
        dao.deleteWithoutRecord(addedBefore = now - AttachmentRepository.KEEP_UNSAVED_DAYS * DAY_MILLIS)
        deleteUnneededFiles()
        withContext(Dispatchers.IO) { inbox.clear(writtenBefore = now - DAY_MILLIS) }
    }

    private suspend fun deleteUnneededFiles() = withContext(Dispatchers.IO) {
        if (!mayDatabaseComeBack()) store.deleteUnneeded { dao.getAllFileNames() }
    }

    /**
     * A database that could not be opened is set aside, and brought back when it can be, see
     * DatabaseRecovery. The photos in it are needed then, and only it knows which those are.
     */
    private fun mayDatabaseComeBack(): Boolean =
        context.getDatabasePath(WalletDatabase.DATABASE_NAME).parentFile?.list().orEmpty()
            .any { it.startsWith("${WalletDatabase.DATABASE_NAME}.unreadable-") }

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}
