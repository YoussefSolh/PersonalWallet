package com.youssefsolh.personalwallet.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.BackupPlace
import com.youssefsolh.personalwallet.domain.util.LeftPhotos
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the app remembers about its backups in each place, so that it can speak of them without asking the place. A
 * place is named by the id that its settings have, too; files that the user saves by hand are [FILE].
 */
@Singleton
class BackupRecords @Inject constructor(private val settings: DataStore<Preferences>) {

    /** The newest backup of this phone in a place. [content] tells what is in it from any other content. */
    data class Newest(val name: String, val content: String)

    data class Times(
        /** When the newest good backup was made. */
        val madeAt: Long? = null,
        /** When the app last found that there was nothing to add to it. */
        val checkedAt: Long? = null,
        /** How many of its photos have not arrived yet. */
        val photosToCome: Int = 0
    )

    fun times(id: String): Flow<Times> = settings.data.map { read(it, id) }.distinctUntilChanged()

    private fun read(stored: Preferences, id: String) =
        Times(stored[UserPreferences.lastBackupTimeKey(id)], stored[checkedKey(id)], stored[photosKey(id)] ?: 0)

    /** When the place last had everything. Null when it never did, or when its backups are gone. */
    suspend fun lastTime(id: String): Long? = times(id).first().let { listOfNotNull(it.madeAt, it.checkedAt).maxOrNull() }

    suspend fun newest(id: String): Newest? {
        val stored = settings.data.first()
        return Newest(stored[nameKey(id)] ?: return null, stored[contentKey(id)].orEmpty())
    }

    /** With [isProven] false the place has to show first that it keeps what it is given, so the time is not noted yet. */
    suspend fun noteMade(id: String, newest: Newest, time: Long, isProven: Boolean = true) {
        settings.edit {
            it[nameKey(id)] = newest.name
            it[contentKey(id)] = newest.content
            if (isProven) it.setTime(id, time)
        }
    }

    /** For a file that the user has just saved. If a later time is known, it is from a wrong clock. */
    suspend fun noteTime(id: String, time: Long) {
        settings.edit { it.setTime(id, time) }
    }

    /** What is really there counts: [time] is that of the newest good backup, or null when there is none. */
    suspend fun correctTime(id: String, time: Long?) {
        settings.edit { if (it[UserPreferences.lastBackupTimeKey(id)] != time) it.setTime(id, time) }
    }

    private fun MutablePreferences.setTime(id: String, time: Long?) {
        val key = UserPreferences.lastBackupTimeKey(id)
        if (time == null) remove(key) else this[key] = time
        remove(checkedKey(id))
    }

    /** The names of the backups that were made while the data file was known to be damaged, see KeptBackups. */
    suspend fun doubtful(id: String): Set<String> = settings.data.first()[doubtfulKey(id)].orEmpty()

    suspend fun setDoubtful(id: String, names: Set<String>) {
        val key = doubtfulKey(id)
        settings.edit { if (names.isEmpty()) it.remove(key) else it[key] = names }
    }

    suspend fun noteNothingToAdd(id: String, now: Long) {
        settings.edit { it[checkedKey(id)] = now }
    }

    suspend fun notePhotosToCome(id: String, count: Int) {
        settings.edit { if (count == 0) it.remove(photosKey(id)) else it[photosKey(id)] = count }
    }

    /** The next backup is made everywhere, also when no data has changed: from now on it is locked in another way. */
    suspend fun forgetContents() {
        settings.edit { stored ->
            stored.asMap().keys.filter { it.name.startsWith(CONTENT) }.forEach { stored.remove(it) }
        }
    }

    /** For a place that the user has changed for another. */
    suspend fun forget(id: String) {
        settings.edit { stored ->
            stored.setTime(id, null)
            listOf(nameKey(id), contentKey(id), photosKey(id), leftPhotosKey(id), doubtfulKey(id)).forEach { stored.remove(it) }
        }
    }

    /** The backup that the data on this phone was restored from. */
    data class Restored(val place: BackupPlace, val madeAt: Long)

    /**
     * When all data was replaced, by a restore or by undoing one, and the backup it came from, if it did. What this
     * phone had saved before holds other data.
     */
    data class Replacement(val at: Long, val from: Restored?)

    val replacement: Flow<Replacement?> = settings.data.map { stored ->
        val at = stored[REPLACED_AT] ?: return@map null
        val place = BackupPlace.entries.firstOrNull { it.name == stored[RESTORED_FROM] }
        val madeAt = stored[RESTORED_TIME]
        Replacement(at, if (place != null && madeAt != null) Restored(place, madeAt) else null)
    }.distinctUntilChanged()

    suspend fun noteReplacement(at: Long, from: Restored?) {
        settings.edit {
            it[REPLACED_AT] = at
            if (from == null) {
                it.remove(RESTORED_FROM)
                it.remove(RESTORED_TIME)
            } else {
                it[RESTORED_FROM] = from.place.name
                it[RESTORED_TIME] = from.madeAt
            }
        }
    }

    suspend fun leftPhotos(id: String): List<LeftPhotos> {
        val text = settings.data.first()[leftPhotosKey(id)] ?: return emptyList()
        return try {
            json.decodeFromString<List<LeftPhotos>>(text)
        } catch (e: SerializationException) {
            // They are found out again, and stay a little longer
            emptyList()
        }
    }

    suspend fun setLeftPhotos(id: String, left: List<LeftPhotos>) {
        val key = leftPhotosKey(id)
        settings.edit { if (left.isEmpty()) it.remove(key) else it[key] = json.encodeToString(left) }
    }

    companion object {
        /** For the files that the user saves by hand. */
        const val FILE = "file"

        private val REPLACED_AT = longPreferencesKey("backup_data_replaced_at")
        private val RESTORED_FROM = stringPreferencesKey("backup_restored_from")
        private val RESTORED_TIME = longPreferencesKey("backup_restored_time")

        private const val CONTENT = "backup_content_"
        private val json = Json { ignoreUnknownKeys = true }

        private fun nameKey(id: String) = stringPreferencesKey("backup_name_$id")
        private fun contentKey(id: String) = stringPreferencesKey(CONTENT + id)
        private fun doubtfulKey(id: String) = stringSetPreferencesKey("backup_doubtful_$id")
        private fun checkedKey(id: String) = longPreferencesKey("backup_checked_$id")
        private fun photosKey(id: String) = intPreferencesKey("backup_photos_to_come_$id")
        private fun leftPhotosKey(id: String) = stringPreferencesKey("backup_photos_left_$id")
    }
}
