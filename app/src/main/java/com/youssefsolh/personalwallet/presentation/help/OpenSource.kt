package com.youssefsolh.personalwallet.presentation.help

import android.content.Context
import com.youssefsolh.personalwallet.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject

/**
 * The software of others in the release of the app, with its licences. The build makes this list
 * from the libraries themselves, see app/licenses.gradle.kts.
 */
@Serializable
data class OpenSource(
    val software: List<Software>,
    /** The licence of the app itself, by its place in [texts]. */
    private val appLicense: Int,
    /** Many licences differ only in a few of their paragraphs, so each paragraph is there once. */
    private val paragraphs: List<String>,
    /** Which paragraphs each text is made of, by their places in [paragraphs]. */
    private val texts: List<List<Int>>
) {
    /** One library, or something that is known to be inside of one. */
    @Serializable
    data class Software(
        val name: String,
        /** Null for what is inside of a library, because that does not say which version it is. */
        val version: String? = null,
        /** Where it comes from: its address in the library archives, or the name of the library it is in. */
        val source: String,
        val licenses: List<String>,
        val parts: List<Part>
    ) {
        /** Tells apart entries with the same name. */
        val id: String get() = "$source/$name"
    }

    /** A licence or a notice that has to be shown. */
    @Serializable
    data class Part(val title: String, val text: Int)

    fun textOf(part: Part): String = textAt(part.text)

    val textOfAppLicense: String get() = textAt(appLicense)

    private fun textAt(place: Int): String = texts[place].joinToString("\n\n") { paragraphs[it] }

    companion object {
        fun parse(json: String): OpenSource = Json.decodeFromString(serializer(), json)
    }
}

class OpenSourceReader @Inject constructor(@ApplicationContext private val context: Context) {
    suspend fun read(): OpenSource = withContext(Dispatchers.IO) {
        OpenSource.parse(context.resources.openRawResource(R.raw.open_source).bufferedReader().use { it.readText() })
    }
}
