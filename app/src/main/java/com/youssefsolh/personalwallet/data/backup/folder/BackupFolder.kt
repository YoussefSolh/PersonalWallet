package com.youssefsolh.personalwallet.data.backup.folder

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.youssefsolh.personalwallet.data.backup.BackupRecords
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** The folder that backups go to. Its [name] is remembered, because a memory card that is out can't be asked for it. */
data class ChosenFolder(
    val uri: Uri,
    val name: String,
    /** It is lost together with the phone, unless another app copies it elsewhere. */
    val isOnThisPhone: Boolean
)

/** The folder the user has chosen for backups. Android keeps the permission for it, also when the phone is restarted. */
@Singleton
class BackupFolder(
    private val resolver: ContentResolver,
    private val settings: DataStore<Preferences>,
    private val records: BackupRecords,
    private val owner: DataOwner,
    private val patience: Patience
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        settings: DataStore<Preferences>,
        records: BackupRecords,
        owner: DataOwner
    ) : this(context.contentResolver, settings, records, owner, Patience())

    val chosen: Flow<ChosenFolder?> = settings.data.map(::read).distinctUntilChanged()

    private fun read(stored: Preferences): ChosenFolder? {
        val folder = open(Uri.parse(stored[ADDRESS] ?: return null))
        return ChosenFolder(folder.uri, stored[NAME].orEmpty(), folder.isOnThisPhone)
    }

    private fun open(uri: Uri) = DocumentFolder(resolver, uri, patience)

    /**
     * Takes the folder at [uri], which the user has just chosen, instead of the one before. Fails when the app can't
     * save anything there, and then the one before stays.
     */
    suspend fun choose(uri: Uri): ChosenFolder {
        val before = chosen.first()
        keepPermission(uri)
        val name = try {
            describe(uri)
        } catch (e: Exception) {
            if (uri != before?.uri) giveBackPermission(uri)
            throw e
        }
        settings.edit {
            it[ADDRESS] = uri.toString()
            it[NAME] = name
        }
        if (before != null && before.uri != uri) {
            giveBackPermission(before.uri)
            // The backups there stay as they are, but the app does not see them any more
            records.forget(FolderStorage.RECORD_ID)
        }
        return checkNotNull(chosen.first())
    }

    private suspend fun describe(uri: Uri): String {
        val description = open(uri).use { describe() } ?: throw DomainException(DomainError.FOLDER_GONE, "The folder is not there")
        if (!description.canAdd) throw DomainException(DomainError.FOLDER_NOT_USABLE, "Nothing can be saved in this folder")
        return description.name
    }

    /** No more backups there. Those that are there stay, and the app remembers when it made the newest. */
    suspend fun forget() {
        val before = chosen.first() ?: return
        settings.edit {
            it.remove(ADDRESS)
            it.remove(NAME)
        }
        giveBackPermission(before.uri)
    }

    /** Without this, the permission would end when the app is closed. */
    fun keepPermission(uri: Uri) = try {
        resolver.takePersistableUriPermission(uri, READ_AND_WRITE)
    } catch (e: SecurityException) {
        throw DomainException(DomainError.FOLDER_NOT_USABLE, "The folder can't be used for good", e)
    }

    fun giveBackPermission(uri: Uri) {
        // It may be gone already
        runCatching { resolver.releasePersistableUriPermission(uri, READ_AND_WRITE) }
    }

    /** The chosen folder as a place for backups. */
    suspend fun storage(): FolderStorage {
        val folder = open(chosen.first()?.uri ?: throw DomainException(DomainError.FOLDER_GONE, "No folder is chosen"))
        if (!folder.isAllowed()) throw DomainException(DomainError.FOLDER_NOT_ALLOWED, "The permission for the folder is gone")
        return FolderStorage(folder, owner.installationId())
    }

    /** Any folder the user has just chosen, to look for backups in it. */
    suspend fun storageOf(uri: Uri): FolderStorage = FolderStorage(open(uri), owner.installationId())

    /** What the folder at [uri] is called. */
    suspend fun nameOf(uri: Uri): String = open(uri).use { describe() }?.name.orEmpty()

    private companion object {
        val ADDRESS = stringPreferencesKey("backup_folder")
        val NAME = stringPreferencesKey("backup_folder_name")
        const val READ_AND_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
