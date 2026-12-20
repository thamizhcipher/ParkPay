package com.parkpay.sms

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

enum class SmsPermissionState {
    GRANTED,
    CAN_REQUEST,
    DENIED_OR_RESTRICTED
}

object SmsPermissionMonitor {

    fun hasReceiveSmsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECEIVE_SMS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun resolveSmsPermissionState(
        activity: Activity?,
        hasAskedBefore: Boolean
    ): SmsPermissionState {
        if (activity == null) return SmsPermissionState.CAN_REQUEST
        if (hasReceiveSmsPermission(activity)) return SmsPermissionState.GRANTED
        val shouldShowRationale = ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.RECEIVE_SMS
        )
        return when {
            !hasAskedBefore || shouldShowRationale -> SmsPermissionState.CAN_REQUEST
            else -> SmsPermissionState.DENIED_OR_RESTRICTED
        }
    }

    fun createAppDetailsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
