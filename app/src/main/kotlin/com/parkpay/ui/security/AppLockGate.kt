package com.parkpay.ui.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.parkpay.ui.components.IconBadge
import com.parkpay.ui.components.PlatinumPrimaryButton
import com.parkpay.ui.theme.ObsidianColors

object BiometricSupport {
    private const val ALLOWED_AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun canAuthenticate(activity: FragmentActivity): Boolean {
        val manager = BiometricManager.from(activity)
        return manager.canAuthenticate(ALLOWED_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun showPrompt(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock ParkPay")
            .setSubtitle("Verify to view your card cycles and set-aside balances")
            .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
            .build()
        prompt.authenticate(info)
    }
}

@Composable
fun AppLockOverlay(
    onUnlockSuccess: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity

    LaunchedEffect(activity) {
        if (activity != null && BiometricSupport.canAuthenticate(activity)) {
            BiometricSupport.showPrompt(
                activity = activity,
                onSuccess = onUnlockSuccess,
                onError = {}
            )
        } else {
            onUnlockSuccess()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = ObsidianColors.Background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconBadge(
                icon = Icons.Rounded.Lock,
                tint = ObsidianColors.Platinum,
                backgroundColor = ObsidianColors.SurfaceHigh,
                size = 56.dp,
                iconSize = 28.dp,
                borderColor = ObsidianColors.OutlineVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "ParkPay is locked",
                style = MaterialTheme.typography.headlineMedium,
                color = ObsidianColors.Platinum
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Unlock with biometrics or your device PIN to continue.",
                style = MaterialTheme.typography.bodyMedium,
                color = ObsidianColors.Muted
            )
            Spacer(modifier = Modifier.height(24.dp))
            PlatinumPrimaryButton(
                text = "Unlock",
                onClick = {
                    if (activity != null && BiometricSupport.canAuthenticate(activity)) {
                        BiometricSupport.showPrompt(activity, onUnlockSuccess, {})
                    } else {
                        onUnlockSuccess()
                    }
                }
            )
        }
    }
}
