package com.youssefsolh.personalwallet.data.local

import android.content.Context
import com.youssefsolh.personalwallet.domain.repository.DeletionNote
import com.youssefsolh.personalwallet.domain.repository.UnfinishedDeletion
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** A small file that is there for as long as the deletion takes. */
@Singleton
class DeletionNoteFile @Inject constructor(@ApplicationContext context: Context) : DeletionNote {

    private val file = File(context.noBackupFilesDir, "deletion")

    /** The file alone says that a deletion has begun, whatever is in it. */
    override suspend fun read(): UnfinishedDeletion? = withContext(Dispatchers.IO) {
        if (file.exists()) UnfinishedDeletion(runCatching { file.readText() }.getOrNull() == WITH_PERMISSION) else null
    }

    override suspend fun write(deletion: UnfinishedDeletion) = withContext(Dispatchers.IO) {
        file.replaceSafely((if (deletion.givesBackPermission) WITH_PERMISSION else "").toByteArray())
    }

    override suspend fun remove() = withContext(Dispatchers.IO) {
        if (!file.delete() && file.exists()) throw IOException("${file.name} could not be deleted")
        // If it came back after the phone has lost power, it would take what was entered since
        file.parentFile?.syncNames()
        Unit
    }

    private companion object {
        const val WITH_PERMISSION = "permission"
    }
}
