package com.pondersource.androidsolidservices.services

import com.pondersource.androidsolidservices.R
import android.app.AlertDialog
import android.content.Intent
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.pondersource.androidsolidservices.repository.AccessGrantRepository
import com.pondersource.solidandroidapi.Authenticator
import com.pondersource.solidandroidclient.IASSAuthenticatorService
import com.pondersource.solidandroidclient.IASSLoginCallback
import com.pondersource.solidandroidclient.IASSLogoutCallback
import com.pondersource.solidandroidclient.sdk.ExceptionsErrorCode.DRAW_OVERLAY_NOT_PERMITTED
import com.pondersource.solidandroidclient.sdk.ExceptionsErrorCode.SOLID_NOT_LOGGED_IN
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject


@AndroidEntryPoint
class ASSAuthenticatorService : LifecycleService(), SavedStateRegistryOwner {

    private val TAG = "ASSAuthenticatorService"
    private val registryController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry = registryController.savedStateRegistry

    @Inject
    lateinit var authenticator : Authenticator

    @Inject
    lateinit var accessGrantRepository: AccessGrantRepository

    lateinit var alertDialog: AlertDialog.Builder

    private var boundClientCount = 0
    private val boundClients = mutableSetOf<String>()
    private var isForeground = false
    private val handler = Handler(Looper.getMainLooper())
    private var stopSelfRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        android.util.Log.d(TAG, "ASSAuthenticatorService onCreate() - Service created")
        ServiceNotificationManager.createNotificationChannels(this)
        registryController.performAttach()
        registryController.performRestore(null)
        setTheme(androidx.appcompat.R.style.AlertDialog_AppCompat)

        alertDialog = AlertDialog
            .Builder(this, R.style.Theme_AndroidSolidServices)
            .setCancelable(false)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        android.util.Log.d(TAG, "ASSAuthenticatorService onStartCommand() - Service started, startId=$startId")
        // Start as foreground if we have bound clients but aren't foreground yet
        if (boundClientCount > 0 && !isForeground) {
            startForegroundService()
        }
        // Return START_STICKY to allow Android to restart the service if killed
        return START_STICKY
    }

    override fun onBind(intent: Intent): IBinder {
        super.onBind(intent)
        try {
            val callingUid = Binder.getCallingUid()
            val callerPackage = packageManager.getNameForUid(callingUid)
            boundClientCount++
            boundClients.add(callerPackage ?: "unknown")
            android.util.Log.d(TAG, "ASSAuthenticatorService onBind() - Client bound. Caller: $callerPackage, Total bound clients: $boundClientCount")
            
            // Start foreground service when first client binds
            if (boundClientCount == 1 && !isForeground) {
                startForegroundService()
            }
        } catch (e: Exception) {
            // onBind might not have a calling UID, just track count
            boundClientCount++
            android.util.Log.d(TAG, "ASSAuthenticatorService onBind() - Client bound (UID unknown), Total bound clients: $boundClientCount")
            
            // Start foreground service when first client binds
            if (boundClientCount == 1 && !isForeground) {
                startForegroundService()
            }
        }
        return binder
    }

    override fun onUnbind(intent: Intent?): Boolean {
        try {
            val callingUid = Binder.getCallingUid()
            val callerPackage = packageManager.getNameForUid(callingUid)
            boundClientCount = maxOf(0, boundClientCount - 1)
            boundClients.remove(callerPackage ?: "unknown")
            android.util.Log.d(TAG, "ASSAuthenticatorService onUnbind() - Client unbound. Caller: $callerPackage, Remaining bound clients: $boundClientCount")
        } catch (e: Exception) {
            // onUnbind might not have a calling UID, just track count
            boundClientCount = maxOf(0, boundClientCount - 1)
            android.util.Log.d(TAG, "ASSAuthenticatorService onUnbind() - Client unbound (UID unknown), Remaining bound clients: $boundClientCount")
        }
        
        // Stop foreground service when last client unbinds (with a grace period for rapid re-binds)
        if (boundClientCount == 0 && isForeground) {
            stopForegroundServiceWithDelay()
        }
        
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        android.util.Log.d(TAG, "ASSAuthenticatorService onDestroy() - Service destroyed. Final bound client count: $boundClientCount")
        // Cancel any pending stop self runnable
        stopSelfRunnable?.let { handler.removeCallbacks(it) }
        boundClientCount = 0
        boundClients.clear()
        isForeground = false
    }
    
    /**
     * Starts the service in the foreground with a notification.
     */
    private fun startForegroundService() {
        if (isForeground) {
            android.util.Log.d(TAG, "Service already in foreground, skipping startForeground")
            return
        }
        
        val notification = ServiceNotificationManager.buildAuthenticatorServiceNotification(this)
        ServiceCompat.startForeground(
            this,
            ServiceNotificationManager.NOTIFICATION_ID_AUTHENTICATOR_SERVICE,
            notification,
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        isForeground = true
        android.util.Log.d(TAG, "ASSAuthenticatorService started in foreground")
    }
    
    /**
     * Stops the foreground service with a delay to handle rapid re-binds.
     * Uses a 5-second grace period before actually stopping.
     */
    private fun stopForegroundServiceWithDelay() {
        // Cancel any existing stop runnable
        stopSelfRunnable?.let { handler.removeCallbacks(it) }
        
        // Schedule stop after grace period
        stopSelfRunnable = Runnable {
            if (boundClientCount == 0 && isForeground) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                isForeground = false
                android.util.Log.d(TAG, "ASSAuthenticatorService stopped from foreground")
                // Optionally stop the service completely after a longer delay
                // handler.postDelayed({ stopSelf() }, 10000) // Stop completely after 10 seconds
            }
        }
        handler.postDelayed(stopSelfRunnable!!, 5000) // 5 second grace period
    }

    fun getBoundClientCount(): Int = boundClientCount
    fun getBoundClients(): Set<String> = boundClients.toSet()

    private val binder = object : IASSAuthenticatorService.Stub() {
        override fun hasLoggedIn(): Boolean {
            val isAuthorized = authenticator.isUserAuthorized()
            android.util.Log.d(TAG, "hasLoggedIn() called, returning: $isAuthorized")
            return isAuthorized
        }

        override fun isAppAuthorized(): Boolean {
            val callerUid = getCallingUid()
            val packageName = packageManager.getNameForUid(callerUid)
            android.util.Log.d(TAG, "isAppAuthorized() called for UID: $callerUid, package: $packageName")
            val hasAccess = accessGrantRepository.hasAccessGrant(packageName!!)
            android.util.Log.d(TAG, "isAppAuthorized() returning: $hasAccess for package: $packageName")
            return hasAccess
        }

        override fun requestLogin(callback: IASSLoginCallback) {
            val packageName = packageManager.getNameForUid(getCallingUid())!!
            android.util.Log.d(TAG, "requestLogin() called for package: $packageName")
            if (Settings.canDrawOverlays(this@ASSAuthenticatorService)) {
                android.util.Log.d(TAG, "Overlay permission granted")
                val name = packageManager.getApplicationLabel(
                    packageManager.getApplicationInfo(
                        packageName,
                        0
                    )
                ).toString()
                android.util.Log.d(TAG, "App name: $name")
                val loggedIn = hasLoggedIn()
                android.util.Log.d(TAG, "User logged in status: $loggedIn")
                if (loggedIn) {
                    val appAuthorized = isAppAuthorized()
                    android.util.Log.d(TAG, "App authorized status: $appAuthorized")
                    if (appAuthorized) {
                        android.util.Log.d(TAG, "App already authorized, returning success")
                        callback.onResult(true)
                    } else {
                        android.util.Log.d(TAG, "App not authorized, showing login dialog")
                        showLoginDialog(
                            packageName,
                            name,
                            callback
                        )
                    }
                } else {
                    android.util.Log.w(TAG, "User has not logged in to Android Solid Services")
                    callback.onError(SOLID_NOT_LOGGED_IN, "User has not logged in.")
                }
            } else {
                android.util.Log.e(TAG, "Overlay permission not granted")
                callback.onError(DRAW_OVERLAY_NOT_PERMITTED, "Android Solid Services doesn't have permission to draw overlay. Please ask user to enable overlay drawing for Android Solid Services in app settings.")
            }
        }

        override fun disconnectFromSolid(callback: IASSLogoutCallback) {
            val packageName = packageManager.getNameForUid(getCallingUid())!!
            android.util.Log.d(TAG, "disconnectFromSolid() called for package: $packageName")
            lifecycleScope.launch {
                accessGrantRepository.revokeAccessGrant(packageName)
                android.util.Log.d(TAG, "Access grant revoked for package: $packageName")
                callback.onResult(true)
            }
        }
    }

    private fun showLoginDialog(
        appPackageName: String,
        appName: String,
        callback: IASSLoginCallback
    ) {

        ContextCompat.getMainExecutor(this).execute( {
            alertDialog
                .setTitle("Permission Request")
                .setMessage("$appName wants to access your Solid pod. Do you allow?")
                .setNegativeButton("Reject") { dialog, _ ->
                    android.util.Log.d(TAG, "User rejected access for app: $appName ($appPackageName)")
                    accessGrantRepository.revokeAccessGrant(appPackageName)
                    dialog.dismiss()
                    callback.onResult(false)
                }
                .setPositiveButton("Allow") { dialog, _ ->
                    android.util.Log.d(TAG, "User granted access to app: $appName ($appPackageName)")
                    accessGrantRepository.addAccessGrant(appPackageName, appName)
                    dialog.dismiss()
                    callback.onResult(true)
                }
                .create().apply {
                    window!!.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                    window!!.setLayout(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
                    window!!.setFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND, WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                }.show()
        })
    }
}