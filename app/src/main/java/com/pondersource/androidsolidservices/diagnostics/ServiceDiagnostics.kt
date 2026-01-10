package com.pondersource.androidsolidservices.diagnostics

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import com.pondersource.androidsolidservices.services.ASSAuthenticatorService
import com.pondersource.androidsolidservices.services.ASSResourceService
import com.pondersource.solidandroidapi.Authenticator
import com.pondersource.solidandroidclient.ANDROID_SOLID_SERVICES_AUTH_SERVICE
import com.pondersource.solidandroidclient.ANDROID_SOLID_SERVICES_CRUD_SERVICE
import com.pondersource.solidandroidclient.ANDROID_SOLID_SERVICES_PACKAGE_NAME
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class ServiceStatus(
    val serviceName: String,
    val isRunning: Boolean,
    val boundClientCount: Int,
    val boundClients: Set<String>,
    val isUserLoggedIn: Boolean,
    val canBind: Boolean,
    val bindError: String? = null
)

data class ServiceDiagnosticsResult(
    val authenticatorService: ServiceStatus,
    val resourceService: ServiceStatus,
    val timestamp: Long = System.currentTimeMillis()
)

@Singleton
class ServiceDiagnostics @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authenticator: Authenticator
) {
    private val TAG = "ServiceDiagnostics"

    suspend fun getServiceDiagnostics(): ServiceDiagnosticsResult {
        val authStatus = checkAuthenticatorServiceStatus()
        val resourceStatus = checkResourceServiceStatus()
        
        return ServiceDiagnosticsResult(
            authenticatorService = authStatus,
            resourceService = resourceStatus
        )
    }

    suspend fun checkAuthenticatorServiceStatus(): ServiceStatus = withContext(Dispatchers.Main) {
        val serviceName = "ASSAuthenticatorService"
        val isUserLoggedIn = authenticator.isUserAuthorized()
        
        // Try to get service instance info
        var boundClientCount = 0
        var boundClients = emptySet<String>()
        var canBind = false
        var bindError: String? = null
        var connectionEstablished = false
        var bindResultValue = false
        
        try {
            // Check if service can be bound
            val intent = Intent().apply {
                setClassName(
                    ANDROID_SOLID_SERVICES_PACKAGE_NAME,
                    ANDROID_SOLID_SERVICES_AUTH_SERVICE
                )
            }
            
            // Try to start the service first
            try {
                context.startService(intent)
                Log.d(TAG, "Started authenticator service explicitly")
            } catch (e: Exception) {
                Log.w(TAG, "Could not start authenticator service: ${e.message}")
            }
            
            val connectionLatch = java.util.concurrent.CountDownLatch(1)
            val testConnection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    Log.d(TAG, "Authenticator service connection callback fired")
                    connectionEstablished = true
                    canBind = true
                    connectionLatch.countDown()
                }
                
                override fun onServiceDisconnected(name: ComponentName?) {
                    Log.d(TAG, "Authenticator service disconnected")
                    // Ignore
                }
            }
            
            Log.d(TAG, "Attempting to bind to authenticator service...")
            // bindService must be called on main thread
            bindResultValue = context.bindService(intent, testConnection, Context.BIND_AUTO_CREATE)
            Log.d(TAG, "bindService result: $bindResultValue")
            
            if (bindResultValue) {
                // Wait for connection callback - use delay to allow callback to execute
                // The callback runs on main thread, so we need to yield to let it execute
                var connected = false
                repeat(30) { // Check 30 times over 3 seconds (100ms intervals)
                    delay(100)
                    if (connectionEstablished) {
                        connected = true
                        return@repeat
                    }
                }
                Log.d(TAG, "Connection wait result: $connected, established: $connectionEstablished")
                canBind = connected && connectionEstablished
                
                if (!canBind) {
                    bindError = "Connection callback not received within timeout (bindResult=$bindResultValue)"
                }
                
                // Unbind after checking (must be on main thread)
                try {
                    context.unbindService(testConnection)
                    Log.d(TAG, "Successfully unbound from authenticator service")
                } catch (e: Exception) {
                    bindError = (bindError ?: "") + " | Failed to unbind: ${e.message}"
                    Log.e(TAG, "Failed to unbind test connection", e)
                }
            } else {
                bindError = "bindService() returned false - service may not be available or permission denied"
                Log.w(TAG, "bindService returned false for authenticator service")
            }
        } catch (e: Exception) {
            bindError = "Exception during bind test: ${e.message} (bindResult was: $bindResultValue)"
            Log.e(TAG, "Error checking authenticator service", e)
        }
        
        // Try to get actual service instance if available
        // Note: We can't directly access the service instance, so we'll use ActivityManager
        val isRunning = isServiceRunning(ANDROID_SOLID_SERVICES_AUTH_SERVICE)
        Log.d(TAG, "Authenticator service isRunning: $isRunning, canBind: $canBind")
        
        ServiceStatus(
            serviceName = serviceName,
            isRunning = isRunning,
            boundClientCount = boundClientCount,
            boundClients = boundClients,
            isUserLoggedIn = isUserLoggedIn,
            canBind = canBind,
            bindError = bindError
        )
    }

    suspend fun checkResourceServiceStatus(): ServiceStatus = withContext(Dispatchers.Main) {
        val serviceName = "ASSResourceService"
        val isUserLoggedIn = authenticator.isUserAuthorized()
        
        var canBind = false
        var bindError: String? = null
        var connectionEstablished = false
        var bindResultValue = false
        
        try {
            val intent = Intent().apply {
                setClassName(
                    ANDROID_SOLID_SERVICES_PACKAGE_NAME,
                    ANDROID_SOLID_SERVICES_CRUD_SERVICE
                )
            }
            
            // Try to start the service first
            try {
                context.startService(intent)
                Log.d(TAG, "Started resource service explicitly")
            } catch (e: Exception) {
                Log.w(TAG, "Could not start resource service: ${e.message}")
            }
            
            val connectionLatch = java.util.concurrent.CountDownLatch(1)
            val testConnection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    Log.d(TAG, "Resource service connection callback fired")
                    connectionEstablished = true
                    canBind = true
                    connectionLatch.countDown()
                }
                
                override fun onServiceDisconnected(name: ComponentName?) {
                    Log.d(TAG, "Resource service disconnected")
                    // Ignore
                }
            }
            
            Log.d(TAG, "Attempting to bind to resource service...")
            // bindService must be called on main thread
            bindResultValue = context.bindService(intent, testConnection, Context.BIND_AUTO_CREATE)
            Log.d(TAG, "bindService result: $bindResultValue")
            
            if (bindResultValue) {
                // Wait for connection callback - use delay to allow callback to execute
                // The callback runs on main thread, so we need to yield to let it execute
                var connected = false
                repeat(30) { // Check 30 times over 3 seconds (100ms intervals)
                    delay(100)
                    if (connectionEstablished) {
                        connected = true
                        return@repeat
                    }
                }
                Log.d(TAG, "Connection wait result: $connected, established: $connectionEstablished")
                canBind = connected && connectionEstablished
                
                if (!canBind) {
                    bindError = "Connection callback not received within timeout (bindResult=$bindResultValue)"
                }
                
                try {
                    context.unbindService(testConnection)
                    Log.d(TAG, "Successfully unbound from resource service")
                } catch (e: Exception) {
                    bindError = (bindError ?: "") + " | Failed to unbind: ${e.message}"
                    Log.e(TAG, "Failed to unbind test connection", e)
                }
            } else {
                bindError = "bindService() returned false - service may not be available or permission denied"
                Log.w(TAG, "bindService returned false for resource service")
            }
        } catch (e: Exception) {
            bindError = "Exception during bind test: ${e.message} (bindResult was: $bindResultValue)"
            Log.e(TAG, "Error checking resource service", e)
        }
        
        val isRunning = isServiceRunning(ANDROID_SOLID_SERVICES_CRUD_SERVICE)
        Log.d(TAG, "Resource service isRunning: $isRunning, canBind: $canBind")
        
        ServiceStatus(
            serviceName = serviceName,
            isRunning = isRunning,
            boundClientCount = 0, // Will be updated by service itself
            boundClients = emptySet(),
            isUserLoggedIn = isUserLoggedIn,
            canBind = canBind,
            bindError = bindError
        )
    }

    private fun isServiceRunning(serviceClassName: String): Boolean {
        return try {
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val runningServices = activityManager.getRunningServices(Integer.MAX_VALUE)
            runningServices.any { it.service.className == serviceClassName }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking if service is running", e)
            false
        }
    }

    fun getServiceInstanceInfo(): Map<String, Any> {
        // This would require accessing service instances directly
        // For now, return what we can determine
        return mapOf(
            "authenticatorService" to mapOf(
                "canCheck" to true,
                "note" to "Use getServiceDiagnostics() for detailed status"
            ),
            "resourceService" to mapOf(
                "canCheck" to true,
                "note" to "Use getServiceDiagnostics() for detailed status"
            )
        )
    }
}

