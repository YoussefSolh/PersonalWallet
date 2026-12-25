package com.youssefsolh.personalwallet.testutil

import android.content.Context
import android.content.pm.ProviderInfo
import androidx.core.content.FileProvider
import org.robolectric.Robolectric

/** For a test that hands files to other apps. The FileProvider remembers the app's folders, and they are others in every test. */
fun startFileProvider(context: Context) {
    val info = ProviderInfo().apply { authority = "${context.packageName}.fileprovider"; grantUriPermissions = true }
    Robolectric.buildContentProvider(FileProvider::class.java).create(info)
}
