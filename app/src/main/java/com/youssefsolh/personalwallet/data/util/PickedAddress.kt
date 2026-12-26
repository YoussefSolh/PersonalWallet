package com.youssefsolh.personalwallet.data.util

import android.content.ContentResolver
import android.net.Uri
import com.youssefsolh.personalwallet.BuildConfig
import java.io.IOException

/**
 * For the address of a file or a picture that the user has chosen on a screen of another app. Such a
 * screen hands over the address of a content provider. A path is refused, because it could be the one
 * of a file of this app, and nothing but the app itself may read those or write to them. For the same
 * reason the providers of this app are refused. Theirs are for handing files to other apps.
 */
fun Uri.requirePicked(): Uri = apply {
    // Android allows the number of a user in front of the provider, as in "0@org.example.files"
    val provider = authority.orEmpty().substringAfterLast('@')
    val isOwn = provider == BuildConfig.APPLICATION_ID || provider.startsWith("${BuildConfig.APPLICATION_ID}.")
    if (scheme != ContentResolver.SCHEME_CONTENT || isOwn) throw IOException("This is not the address of a picked file")
}
