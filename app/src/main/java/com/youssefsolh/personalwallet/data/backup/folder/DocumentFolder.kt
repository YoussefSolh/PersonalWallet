package com.youssefsolh.personalwallet.data.backup.folder

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.youssefsolh.personalwallet.data.photos.isStorageFull
import com.youssefsolh.personalwallet.data.util.readBeginning
import com.youssefsolh.personalwallet.data.util.readUpTo
import com.youssefsolh.personalwallet.data.util.requirePicked
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

/** A file or a folder in a [DocumentFolder]. [size] is null when the folder does not say. */
data class FolderEntry(val uri: Uri, val name: String, val size: Long?, val isFolder: Boolean)

/**
 * A folder that the user has chosen in the system's picker. Android itself answers for one on the phone or on a memory
 * card. For one in a cloud it is the app of that service, which can be slow, offline or uninstalled.
 *
 * [use] gives access to it. What goes wrong there becomes a [DomainException] that says what the user can do about it.
 */
class DocumentFolder(
    private val resolver: ContentResolver,
    val uri: Uri,
    private val patience: Patience = Patience()
) {
    private val rootId: String = DocumentsContract.getTreeDocumentId(uri)

    /** On the phone or on a memory card, not in a cloud: what is written is there right away. */
    val isOnDevice: Boolean get() = uri.authority == ANDROID_STORAGE

    /** On the phone itself, so it is gone with the phone. */
    val isOnThisPhone: Boolean
        get() = isOnDevice && PHONE_STORAGE.any { rootId.startsWith(it) } || uri.authority == ANDROID_DOWNLOADS

    /** The id of the storage, when the folder is not one in it but all of it: that of the phone, a memory card or a USB stick. */
    val volume: String? get() = rootId.takeIf { isOnDevice && it.endsWith(":") }?.removeSuffix(":")

    /** Whether the user still lets the app use it at any time. It ends when the user takes it back in Android's settings. */
    fun isAllowed(): Boolean =
        resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && it.isWritePermission }

    suspend fun <T> use(work: suspend Access.() -> T): T = try {
        patience.wait { moved -> Access(isWanted = { isActive }, moved).work() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw explained(e)
    }

    private suspend fun explained(e: Exception): DomainException {
        if (e is DomainException) return e
        val reason = when {
            e is SecurityException && !isAllowed() -> DomainError.FOLDER_NOT_ALLOWED
            e.isStorageFull() -> DomainError.FOLDER_FULL
            !isThere() -> DomainError.FOLDER_GONE
            e is UnsupportedOperationException || READ_ONLY in e.message.orEmpty() -> DomainError.FOLDER_NOT_USABLE
            else -> DomainError.FOLDER_NO_ANSWER
        }
        return DomainException(reason, "The folder failed", e)
    }

    private suspend fun isThere(): Boolean = try {
        patience.wait { moved -> Access(isWanted = { isActive }, moved).describe() != null }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /** The calls to the app that answers for the folder. Each may block, and fail in any way that app thinks of. */
    inner class Access internal constructor(private val isWanted: () -> Boolean, private val moved: () -> Unit) {

        /** The folder itself. Null when it is not there. */
        fun describe(): Description? =
            query(DocumentsContract.buildDocumentUriUsingTree(uri, rootId), Document.COLUMN_DISPLAY_NAME, Document.COLUMN_FLAGS) { cursor ->
                if (!cursor.moveToFirst()) null else Description(cursor.getString(0).orEmpty(), cursor.getInt(1) and Document.FLAG_DIR_SUPPORTS_CREATE != 0)
            }

        /** What the folder calls a file that was just created. */
        fun nameOf(file: Uri): String? =
            query(file, Document.COLUMN_DISPLAY_NAME) { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

        /** What is in the folder, or in the one in it that is called [inside]. */
        suspend fun entries(inside: FolderEntry? = null): List<FolderEntry> {
            val id = inside?.let { DocumentsContract.getDocumentId(it.uri) } ?: rootId
            while (true) {
                val entries = query(
                    DocumentsContract.buildChildDocumentsUriUsingTree(uri, id),
                    Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE, Document.COLUMN_MIME_TYPE
                ) { cursor ->
                    // Then what it knows may not be all there is. It says why in words of its own, for its own users
                    if (cursor.extras?.getString(DocumentsContract.EXTRA_ERROR) != null) throw IOException("The list is not complete")
                    // The app of a cloud service may answer with what it knows, and go on asking its server
                    if (cursor.extras?.getBoolean(DocumentsContract.EXTRA_LOADING) == true) null else cursor.toEntries()
                }
                if (entries != null) return entries.also { moved() }
                // Nothing has moved yet, so this does not go on for ever either
                delay(LOADING_PAUSE_MILLIS)
            }
        }

        private fun Cursor.toEntries(): List<FolderEntry> = buildList {
            while (moveToNext()) {
                add(
                    FolderEntry(
                        uri = DocumentsContract.buildDocumentUriUsingTree(uri, getString(0) ?: continue),
                        name = getString(1) ?: continue,
                        size = if (isNull(2)) null else getLong(2),
                        isFolder = getString(3) == Document.MIME_TYPE_DIR
                    )
                )
            }
        }

        fun create(name: String, type: String, inside: FolderEntry? = null): Uri {
            val parent = inside?.uri ?: DocumentsContract.buildDocumentUriUsingTree(uri, rootId)
            val file = DocumentsContract.createDocument(resolver, parent, type, name) ?: throw FileNotFoundException("Nothing was created")
            return file.requireInside().also { moved() }
        }

        /**
         * For an address that the app of the folder has answered with. It could be any, also that of a file of this app,
         * and what is written there must not end up anywhere but in the folder.
         */
        private fun Uri.requireInside(): Uri = apply {
            if (requirePicked().authority != this@DocumentFolder.uri.authority) throw IOException("This is not an address in the folder")
        }

        /** Into a file that was just created. */
        fun write(file: Uri, content: ByteArray) {
            val out = resolver.openOutputStream(file.requirePicked()) ?: throw FileNotFoundException("No output stream")
            out.use {
                for (start in content.indices step PIECE_BYTES) {
                    it.write(content, start, minOf(PIECE_BYTES, content.size - start))
                    moved()
                }
                it.flush()
                // Until then it may only be in the phone's memory, and be lost when a memory card is taken out. Apps of
                // cloud services often have no file behind it that could do this
                runCatching { (it as? FileOutputStream)?.fd?.sync() }
            }
            moved()
        }

        /** Fails with BACKUP_DIFFERS when reading the file does not give back exactly [content]. */
        fun compare(file: Uri, content: ByteArray) {
            if (!read(file, content.size).contentEquals(content)) {
                throw DomainException(DomainError.BACKUP_DIFFERS, "The file is not what was written")
            }
        }

        /** Null when there is more than [maxBytes]. */
        fun read(file: Uri, maxBytes: Int): ByteArray? {
            val stream = resolver.openInputStream(file.requirePicked()) ?: throw FileNotFoundException("No input stream")
            return stream.use { it.readUpTo(maxBytes, beforeEachPiece = moved) }?.toByteArray()
        }

        fun readBeginning(file: Uri, count: Int): ByteArray {
            val stream = resolver.openInputStream(file.requirePicked()) ?: throw FileNotFoundException("No input stream")
            return stream.use { it.readBeginning(count) }.also { moved() }
        }

        /** Null when the folder can't do that. */
        fun rename(file: Uri, name: String): Uri? = try {
            DocumentsContract.renameDocument(resolver, file, name)?.requireInside().also { moved() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

        /** One that is gone already is no failure. It is reported in many ways, so it is looked for. */
        fun delete(file: Uri) {
            try {
                DocumentsContract.deleteDocument(resolver, file)
            } catch (e: Exception) {
                if (runCatching { nameOf(file) }.getOrNull() != null) throw e
            }
            moved()
        }

        /**
         * For what is of no use any more. Whether that works is not important: the next run clears it away, too. When this
         * one has been given up it leaves that to the next, which may have put a good file in the same place by now.
         */
        fun tryToDelete(file: Uri) {
            if (isWanted()) runCatching { DocumentsContract.deleteDocument(resolver, file) }
        }

        private fun <T> query(address: Uri, vararg columns: String, read: (Cursor) -> T): T {
            // Since Android 8 folders are asked in this way. The older one is only translated into it
            val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                resolver.query(address, columns, null, null)
            } else {
                resolver.query(address, columns, null, null, null)
            }
            return (cursor ?: throw FileNotFoundException("No answer to a query")).use(read)
        }
    }

    /** [canAdd] is false for a folder that nothing can be saved in. */
    data class Description(val name: String, val canAdd: Boolean)

    companion object {
        /** Android's own provider for the phone's storage, memory cards and USB sticks. */
        const val ANDROID_STORAGE = "com.android.externalstorage.documents"
        private const val ANDROID_DOWNLOADS = "com.android.providers.downloads.documents"

        /** How the ids of folders on the phone itself begin there. Those on a card begin with its number. */
        private val PHONE_STORAGE = listOf("primary:", "home:")

        /** For a file whose name has to stay exactly as it is given. */
        const val UNKNOWN_TYPE = "application/octet-stream"

        private const val PIECE_BYTES = 64 * 1024
        private const val LOADING_PAUSE_MILLIS = 500L
        private const val READ_ONLY = "EROFS"
    }
}
