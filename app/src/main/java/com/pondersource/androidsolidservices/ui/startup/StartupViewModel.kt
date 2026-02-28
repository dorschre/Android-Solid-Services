package com.pondersource.androidsolidservices.ui.startup

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf
import com.pondersource.androidsolidservices.base.BaseViewModel
import com.pondersource.androidsolidservices.workers.TokenRefreshScheduler
import com.pondersource.solidandroidapi.Authenticator
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class StartupViewModel @Inject constructor(
    val authenticator: Authenticator,
    private val application: Application,
) : BaseViewModel() {

    val overlayPermissionGranted = mutableStateOf(Settings.canDrawOverlays(application))

    fun checkOverlayPermission() {
        overlayPermissionGranted.value = Settings.canDrawOverlays(application)
    }

    fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${application.packageName}")
        ).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
        application.startActivity(intent)
    }

    fun isLoggedIn(): Boolean {
        val loggedIn = authenticator.isUserAuthorized()
        if (loggedIn) {
            TokenRefreshScheduler.schedule(application)
        }
        return loggedIn
    }
}