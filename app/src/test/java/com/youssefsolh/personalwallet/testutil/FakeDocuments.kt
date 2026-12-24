package com.youssefsolh.personalwallet.testutil

import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.FileNotFoundException
import java.io.OutputStream

/**
 * A folder outside the app, answered for by another app as on a phone: through Android's own classes, and with a
 * chance to fail at every single call.
 */
class FakeDocuments : DocumentsProvider() {

    enum class Step { DESCRIBE, LIST, CREATE, OPEN_TO_WRITE, OPEN_TO_READ, RENAME, DELETE }

    class Entry(val id: String, val parent: String?, var name: String, val type: String, val content: File?) {
        val isFolder get() = type == Document.MIME_TYPE_DIR
        val text get() = content!!.readText()
    }

    private val entries = linkedMapOf<String, Entry>()
    private var lastId = 0
    private lateinit var space: File
    lateinit var authority: String
        private set
    private lateinit var root: String

    /** Called before each step. Whatever it throws reaches the app in the way it does on a phone. */
    var before: (Step) -> Unit = {}
    var canCreate = true
    var canRename = true

    /** As in the phone's own storage: a new file in the place of one that was deleted has the same address. */
    var hasPathsAsIds = false

    /** What a new file is really called. */
    var nameFor: (String) -> String = { it }

    /** What the folder says about the length of a file. Null when it does not say. */
    var lengthOf: (Entry) -> Long? = { it.content?.length() }

    /** Set for a cloud that is still loading: how many more times it answers with what it knows so far. */
    var loadingAnswers = 0

    /** Set for a cloud that can't reach its server: what it tells its user next to what it remembers. */
    var trouble: String? = null

    /** Set for an app that answers with this address instead of that of the file it has made or renamed. */
    var leadsTo: Uri? = null

    /** Takes the place of the way into a new file, for one that breaks on the way. */
    var outputFor: ((Entry) -> OutputStream)? = null

    override fun onCreate() = true

    fun childrenOf(parent: String = root): List<Entry> = entries.values.filter { it.parent == parent }
    val names: List<String> get() = childrenOf().map { it.name }
    fun find(name: String): Entry? = entries.values.find { it.name == name }

    fun add(name: String, content: String, parent: String = root): Entry = add(name, content.toByteArray(), parent)

    fun add(name: String, content: ByteArray, parent: String = root): Entry =
        newEntry(parent, name, "application/octet-stream").also { it.content!!.writeBytes(content) }

    fun remove(name: String) {
        find(name)?.let { entry -> removeWithContent(entry.id) }
    }

    /** The whole folder is gone, or the memory card is out. */
    var isGone = false

    private fun removeWithContent(id: String) {
        childrenOf(id).forEach { removeWithContent(it.id) }
        entries.remove(id)?.content?.delete()
    }

    private fun newEntry(parent: String?, name: String, type: String): Entry {
        lastId++
        val id = when {
            parent == null -> root
            hasPathsAsIds -> "$parent/$name"
            else -> "$root/$lastId"
        }
        val content = if (type == Document.MIME_TYPE_DIR) null else File(space, "$lastId").apply { createNewFile() }
        return Entry(id, parent, name, type, content).also { entries[id] = it }
    }

    private fun get(id: String): Entry =
        entries[id]?.takeIf { !isGone } ?: throw FileNotFoundException("Missing file for $id")

    override fun queryRoots(projection: Array<out String>?): Cursor = throw UnsupportedOperationException()

    override fun queryDocument(documentId: String, projection: Array<out String>): Cursor {
        before(Step.DESCRIBE)
        val entry = get(documentId)
        return MatrixCursor(projection).apply { addRow(projection.map { entry.column(it) }) }
    }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>, sortOrder: String?): Cursor {
        before(Step.LIST)
        val folder = get(parentDocumentId)
        val isLoading = loadingAnswers > 0
        if (isLoading) loadingAnswers--
        return MatrixCursor(projection).apply {
            if (isLoading) {
                extras = Bundle().apply { putBoolean(DocumentsContract.EXTRA_LOADING, true) }
            } else {
                childrenOf(folder.id).forEach { entry -> addRow(projection.map { entry.column(it) }) }
            }
            trouble?.let { extras = Bundle().apply { putString(DocumentsContract.EXTRA_ERROR, it) } }
        }
    }

    private fun Entry.column(name: String): Any? = when (name) {
        Document.COLUMN_DOCUMENT_ID -> id
        Document.COLUMN_DISPLAY_NAME -> this.name
        Document.COLUMN_MIME_TYPE -> type
        Document.COLUMN_SIZE -> lengthOf(this)
        Document.COLUMN_FLAGS -> when {
            isFolder -> if (canCreate) Document.FLAG_DIR_SUPPORTS_CREATE else 0
            canRename -> Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
            else -> Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE
        }
        else -> null
    }

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        before(Step.CREATE)
        if (!canCreate) throw UnsupportedOperationException("Create not supported")
        val wanted = nameFor(displayName)
        // As Android does when there is one already
        val name = if (childrenOf(parentDocumentId).none { it.name == wanted }) wanted else wanted.replaceFirst(".", " (1).")
        val entry = newEntry(get(parentDocumentId).id, name, mimeType)
        outputFor?.let { output ->
            val address = DocumentsContract.buildDocumentUriUsingTree(tree, entry.id)
            shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>().contentResolver)
                .registerOutputStreamSupplier(address) {
                    before(Step.OPEN_TO_WRITE)
                    output(entry)
                }
        }
        return entry.id
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = super.call(method, arg, extras).also { answer ->
        // The names of the calls for creating and renaming, which Android does not publish
        if (leadsTo != null && method in listOf("android:createDocument", "android:renameDocument")) {
            answer?.putParcelable("uri", leadsTo)
        }
    }

    override fun renameDocument(documentId: String, displayName: String): String? {
        before(Step.RENAME)
        if (!canRename) throw UnsupportedOperationException("Rename not supported")
        // Its id stays, which is one of the two things a provider may do
        get(documentId).name = displayName
        return null
    }

    override fun deleteDocument(documentId: String) {
        before(Step.DELETE)
        removeWithContent(get(documentId).id)
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        before(if (mode == "r") Step.OPEN_TO_READ else Step.OPEN_TO_WRITE)
        return ParcelFileDescriptor.open(get(documentId).content, ParcelFileDescriptor.parseMode(mode))
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean =
        generateSequence(entries[documentId]) { entry -> entry.parent?.let(entries::get) }.any { it.id == parentDocumentId }

    /** The address that the picker gives for the folder. */
    val tree: Uri get() = DocumentsContract.buildTreeDocumentUri(authority, root)

    companion object {
        /** Android's own provider for the phone's storage and for memory cards. */
        const val STORAGE = "com.android.externalstorage.documents"

        /** The app of some cloud service. */
        const val CLOUD = "org.example.cloud.documents"

        /** A folder on a memory card. */
        private const val ON_CARD = "1234-5678:Backups"

        /** A provider for a folder called [name], whose id there is [root]. Its files lie in [space], a folder that is empty. */
        fun install(space: File, authority: String = STORAGE, name: String = "Backups", root: String = ON_CARD): FakeDocuments {
            val info = ProviderInfo().apply {
                this.authority = authority
                exported = true
                grantUriPermissions = true
                readPermission = "android.permission.MANAGE_DOCUMENTS"
                writePermission = "android.permission.MANAGE_DOCUMENTS"
            }
            val provider = Robolectric.buildContentProvider(FakeDocuments::class.java).create(info).get()
            provider.space = space.apply { mkdirs() }
            provider.authority = authority
            provider.root = root
            provider.newEntry(parent = null, name = name, type = Document.MIME_TYPE_DIR)
            return provider
        }
    }
}
