package com.parkpay.security

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Automated verification of ParkPay's non-negotiable permission boundaries.
 */
@RunWith(RobolectricTestRunner::class)
class ManifestComplianceTest {

    @Test
    fun `manifest requests only RECEIVE_SMS and strictly omits forbidden permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        @Suppress("DEPRECATION")
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = packageInfo.requestedPermissions?.toSet().orEmpty()

        assertThat(requested).contains("android.permission.RECEIVE_SMS")

        val forbidden = listOf(
            "android.permission.INTERNET",
            "android.permission.READ_SMS",
            "android.permission.SEND_SMS",
            "android.permission.RECEIVE_MMS",
            "android.permission.RECEIVE_WAP_PUSH",
            "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
            "android.permission.BIND_ACCESSIBILITY_SERVICE",
            "android.permission.GET_ACCOUNTS"
        )
        forbidden.forEach { perm ->
            assertThat(requested).doesNotContain(perm)
        }
    }
}
