package com.youssefsolh.personalwallet.data.photos

import android.app.Application
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The app says that it takes photos without a permission, and opens the camera app only as long as
 * that is true: with the permission in the manifest, Android would want it granted first. A library
 * can bring one along unnoticed.
 */
@RunWith(RobolectricTestRunner::class)
class PhotoPermissionsTest {

    @Test
    fun `no permission for the camera or for pictures and files`() {
        val context: Application = ApplicationProvider.getApplicationContext()
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val asked = info.requestedPermissions.orEmpty().toList()

        assertThat(asked).contains("android.permission.INTERNET")
        assertThat(asked.filter { name -> listOf("CAMERA", "STORAGE", "MEDIA").any { it in name } }).isEmpty()
    }
}
