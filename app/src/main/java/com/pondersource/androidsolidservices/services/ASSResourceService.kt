package com.pondersource.androidsolidservices.services

import android.content.Intent
import android.os.Binder
import android.os.IBinder
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.pondersource.androidsolidservices.model.PermissionType
import com.pondersource.androidsolidservices.repository.ResourcePermissionRepository
import com.pondersource.shared.NonRDFSource
import com.pondersource.shared.RDFSource
import com.pondersource.solidandroidapi.Authenticator
import com.pondersource.solidandroidclient.IASSNonRdfResourceCallback
import com.pondersource.solidandroidclient.IASSRdfResourceCallback
import com.pondersource.solidandroidclient.IASSResourceService
import com.pondersource.shared.SolidNetworkResponse
import com.pondersource.solidandroidapi.SolidResourceManager
import com.pondersource.solidandroidclient.sdk.ExceptionsErrorCode.NOT_PERMISSION
import com.pondersource.solidandroidclient.sdk.ExceptionsErrorCode.NULL_WEBID
import com.pondersource.solidandroidclient.sdk.ExceptionsErrorCode.SOLID_NOT_LOGGED_IN
import com.pondersource.solidandroidclient.sdk.ExceptionsErrorCode.UNKNOWN
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.net.URI
import javax.inject.Inject

@AndroidEntryPoint
class ASSResourceService: LifecycleService() {

    private val TAG = "ASSResourceService"
    @Inject
    lateinit var authenticator : Authenticator
    @Inject
    lateinit var solidResourceManager : SolidResourceManager

    @Inject
    lateinit var resourcePermissionRepository: ResourcePermissionRepository

    private var boundClientCount = 0
    private val boundClients = mutableSetOf<String>()

    override fun onCreate() {
        super.onCreate()
        android.util.Log.d(TAG, "ASSResourceService onCreate() - Service created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        android.util.Log.d(TAG, "ASSResourceService onStartCommand() - Service started, startId=$startId")
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        try {
            val callingUid = Binder.getCallingUid()
            val callerPackage = packageManager.getNameForUid(callingUid)
            boundClientCount++
            boundClients.add(callerPackage ?: "unknown")
            android.util.Log.d(TAG, "ASSResourceService onBind() - Client bound. Caller: $callerPackage, Total bound clients: $boundClientCount")
        } catch (e: Exception) {
            // onBind might not have a calling UID, just track count
            boundClientCount++
            android.util.Log.d(TAG, "ASSResourceService onBind() - Client bound (UID unknown), Total bound clients: $boundClientCount")
        }
        return binder
    }

    override fun onUnbind(intent: Intent?): Boolean {
        try {
            val callingUid = Binder.getCallingUid()
            val callerPackage = packageManager.getNameForUid(callingUid)
            boundClientCount = maxOf(0, boundClientCount - 1)
            boundClients.remove(callerPackage ?: "unknown")
            android.util.Log.d(TAG, "ASSResourceService onUnbind() - Client unbound. Caller: $callerPackage, Remaining bound clients: $boundClientCount")
        } catch (e: Exception) {
            // onUnbind might not have a calling UID, just track count
            boundClientCount = maxOf(0, boundClientCount - 1)
            android.util.Log.d(TAG, "ASSResourceService onUnbind() - Client unbound (UID unknown), Remaining bound clients: $boundClientCount")
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        android.util.Log.d(TAG, "ASSResourceService onDestroy() - Service destroyed. Final bound client count: $boundClientCount")
        boundClientCount = 0
        boundClients.clear()
    }

    fun getBoundClientCount(): Int = boundClientCount
    fun getBoundClients(): Set<String> = boundClients.toSet()

    private val binder = object : IASSResourceService.Stub() {

        private fun handleBasicExceptions(
            resourceUrl: String,
            callerPackage: String,
            permissionType: PermissionType,
            errorCallback: (Int, String) -> Unit,
            enterFunction: () -> Unit,
        ) {
            android.util.Log.d(TAG, "handleBasicExceptions: resourceUrl=$resourceUrl, callerPackage=$callerPackage, permissionType=$permissionType")
            val isUserAuthorized = authenticator.isUserAuthorized()
            android.util.Log.d(TAG, "User authorized: $isUserAuthorized")
            if (isUserAuthorized) {
                val hasAccess = resourcePermissionRepository.hasAccess(callerPackage, resourceUrl, permissionType)
                android.util.Log.d(TAG, "App has access: $hasAccess for package=$callerPackage, resource=$resourceUrl, permission=$permissionType")
                if (hasAccess) {
                    android.util.Log.d(TAG, "All checks passed, executing function")
                    enterFunction()
                } else {
                    android.util.Log.w(TAG, "App does not have permission to access the resource")
                    errorCallback(NOT_PERMISSION, "App does not have permission to access the resource.")
                }
            } else {
                android.util.Log.w(TAG, "Solid app has not logged in")
                errorCallback(SOLID_NOT_LOGGED_IN, "Solid app has not logged in.")
            }
        }

        override fun getWebId(callback: IASSRdfResourceCallback) {
            val callerPackage = packageManager.getNameForUid(getCallingUid())
            val timestamp = System.currentTimeMillis()
            android.util.Log.d(TAG, "getWebId() called by package: $callerPackage at $timestamp")
            
            try {
                handleBasicExceptions(
                    "",
                    callerPackage!!,
                    PermissionType.READ,
                    { code, message ->
                        android.util.Log.e(TAG, "getWebId() failed: code=$code, message=$message, caller=$callerPackage, timestamp=$timestamp")
                        callback.onError(code, message)
                    }
                ) {
                    val webId = authenticator.getProfile().webId
                    if (webId != null) {
                        android.util.Log.d(TAG, "getWebId() succeeded for caller: $callerPackage")
                        callback.onResult(webId)
                    } else {
                        android.util.Log.e(TAG, "getWebId() failed: WebID is null, caller=$callerPackage, timestamp=$timestamp")
                        callback.onError(NULL_WEBID, "WebID is null.")
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e(TAG, "getWebId() exception: ${e.message}, caller=$callerPackage, timestamp=$timestamp", e)
                callback.onError(UNKNOWN, "Exception in getWebId: ${e.message}")
            }
        }

        override fun create(resource: NonRDFSource, callback: IASSNonRdfResourceCallback) {
            val callerPackage = packageManager.getNameForUid(getCallingUid())
            val resourceUrl = resource.getIdentifier().toString()
            val timestamp = System.currentTimeMillis()
            android.util.Log.d(TAG, "create() called: resourceUrl=$resourceUrl, caller=$callerPackage, timestamp=$timestamp")
            
            try {
                handleBasicExceptions(
                    resourceUrl,
                    callerPackage!!,
                    PermissionType.CREATE,
                    { code, message ->
                        android.util.Log.e(TAG, "create() failed: code=$code, message=$message, resourceUrl=$resourceUrl, caller=$callerPackage, timestamp=$timestamp")
                        callback.onError(code, message)
                    }
                ) {
                    lifecycleScope.launch(Dispatchers.IO) {
                        try {
                            val result = solidResourceManager.create(resource)
                            when(result) {
                                is SolidNetworkResponse.Success -> {
                                    android.util.Log.d(TAG, "create() succeeded: resourceUrl=$resourceUrl, caller=$callerPackage")
                                    callback.onResult(resource)
                                }
                                is  SolidNetworkResponse.Error-> {
                                    android.util.Log.e(TAG, "create() network error: ${result.errorMessage}, resourceUrl=$resourceUrl, caller=$callerPackage, timestamp=$timestamp")
                                    callback.onError(UNKNOWN, result.errorMessage)
                                }
                                is  SolidNetworkResponse.Exception-> {
                                    android.util.Log.e(TAG, "create() exception: ${result.exception.message}, resourceUrl=$resourceUrl, caller=$callerPackage, timestamp=$timestamp", result.exception)
                                    callback.onError(UNKNOWN, result.exception.message ?: "Unknown exception")
                                }
                            }
                        } catch (e: Exception) {
                            android.util.Log.e(TAG, "create() coroutine exception: ${e.message}, resourceUrl=$resourceUrl, caller=$callerPackage, timestamp=$timestamp", e)
                            callback.onError(UNKNOWN, "Exception in create: ${e.message}")
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e(TAG, "create() exception: ${e.message}, resourceUrl=$resourceUrl, caller=$callerPackage, timestamp=$timestamp", e)
                callback.onError(UNKNOWN, "Exception in create: ${e.message}")
            }
        }

        override fun createRdf(resource: RDFSource, callback: IASSRdfResourceCallback) {
            val callerPackage = packageManager.getNameForUid(getCallingUid())
            val resourceUrl = resource.getIdentifier().toString()
            val timestamp = System.currentTimeMillis()
            android.util.Log.d(TAG, "createRdf() called: resourceUrl=$resourceUrl, caller=$callerPackage, timestamp=$timestamp")
            
            try {
                handleBasicExceptions(
                    resourceUrl,
                    callerPackage!!,
                    PermissionType.CREATE,
                    { code, message ->
                        android.util.Log.e(TAG, "createRdf() failed: code=$code, message=$message, resourceUrl=$resourceUrl, caller=$callerPackage, timestamp=$timestamp")
                        callback.onError(code, message)
                    }
                ) {
                    lifecycleScope.launch(Dispatchers.IO) {
                        try {
                            val result = solidResourceManager.create(resource)
                            when(result) {
                                is SolidNetworkResponse.Success -> {
                                    android.util.Log.d(TAG, "createRdf() succeeded: resourceUrl=$resourceUrl, caller=$callerPackage")
                                    callback.onResult(resource)
                                }
                                is  SolidNetworkResponse.Error-> {
                                    android.util.Log.e(TAG, "createRdf() network error: ${result.errorMessage}, resourceUrl=$resourceUrl, caller=$callerPackage, timestamp=$timestamp")
                                    callback.onError(UNKNOWN, result.errorMessage)
                                }
                                is  SolidNetworkResponse.Exception-> {
                                    android.util.Log.e(TAG, "createRdf() exception: ${result.exception.message}, resourceUrl=$resourceUrl, caller=$callerPackage, timestamp=$timestamp", result.exception)
                                    callback.onError(UNKNOWN, result.exception.message ?: "Unknown exception")
                                }
                            }
                        } catch (e: Exception) {
                            android.util.Log.e(TAG, "createRdf() coroutine exception: ${e.message}, resourceUrl=$resourceUrl, caller=$callerPackage, timestamp=$timestamp", e)
                            callback.onError(UNKNOWN, "Exception in createRdf: ${e.message}")
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e(TAG, "createRdf() exception: ${e.message}, resourceUrl=$resourceUrl, caller=$callerPackage, timestamp=$timestamp", e)
                callback.onError(UNKNOWN, "Exception in createRdf: ${e.message}")
            }
        }

        override fun read(
            resourceUrl: String,
            callback: IASSNonRdfResourceCallback
        ) {
            handleBasicExceptions(
                resourceUrl,
                packageManager.getNameForUid(getCallingUid())!!,
                PermissionType.READ,
                { code, message ->
                    callback.onError(code, message)
                }
            ) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val result = solidResourceManager.read(
                        URI.create(resourceUrl), NonRDFSource::class.java
                    )
                    when(result) {
                        is SolidNetworkResponse.Success -> {
                            callback.onResult(result.data)
                        }
                        is  SolidNetworkResponse.Error-> {
                            callback.onError(UNKNOWN, result.errorMessage)
                        }
                        is  SolidNetworkResponse.Exception-> {
                            callback.onError(UNKNOWN, result.exception.message)
                        }
                    }
                }
            }
        }

        override fun readRdf(
            resourceUrl: String,
            callback: IASSRdfResourceCallback
        ) {
            handleBasicExceptions(
                resourceUrl,
                packageManager.getNameForUid(getCallingUid())!!,
                PermissionType.READ,
                { code, message ->
                    callback.onError(code, message)
                }
            ) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val result = solidResourceManager.read(
                        URI.create(resourceUrl), RDFSource::class.java
                    )
                    when(result) {
                        is SolidNetworkResponse.Success -> {
                            callback.onResult(result.data)
                        }
                        is  SolidNetworkResponse.Error-> {
                            callback.onError(UNKNOWN, result.errorMessage)
                        }
                        is  SolidNetworkResponse.Exception-> {
                            callback.onError(UNKNOWN, result.exception.message)
                        }
                    }
                }
            }
        }

        override fun update(resource: NonRDFSource, callback: IASSNonRdfResourceCallback) {
            handleBasicExceptions(
                resource.getIdentifier().toString(),
                packageManager.getNameForUid(getCallingUid())!!,
                PermissionType.UPDATE,
                { code, message ->
                    callback.onError(code, message)
                }
            ) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val result =
                        solidResourceManager.update(resource)
                    when(result) {
                        is SolidNetworkResponse.Success -> {
                            callback.onResult(resource)
                        }
                        is  SolidNetworkResponse.Error-> {
                            callback.onError(UNKNOWN, result.errorMessage)
                        }
                        is  SolidNetworkResponse.Exception-> {
                            callback.onError(UNKNOWN, result.exception.message)
                        }
                    }
                }
            }
        }

        override fun updateRdf(resource: RDFSource, callback: IASSRdfResourceCallback) {
            handleBasicExceptions(
                resource.getIdentifier().toString(),
                packageManager.getNameForUid(getCallingUid())!!,
                PermissionType.UPDATE,
                { code, message ->
                    callback.onError(code, message)
                }
            ) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val result =
                        solidResourceManager.update(resource)
                    when(result) {
                        is SolidNetworkResponse.Success -> {
                            callback.onResult(resource)
                        }
                        is  SolidNetworkResponse.Error-> {
                            callback.onError(UNKNOWN, result.errorMessage)
                        }
                        is  SolidNetworkResponse.Exception-> {
                            callback.onError(UNKNOWN, result.exception.message)
                        }
                    }
                }
            }
        }

        override fun delete(resource: NonRDFSource, callback: IASSNonRdfResourceCallback) {
            handleBasicExceptions(
                resource.getIdentifier().toString(),
                packageManager.getNameForUid(getCallingUid())!!,
                PermissionType.DELETE,
                { code, message ->
                    callback.onError(code, message)
                }
            ) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val result =
                        solidResourceManager.delete(resource)
                    when(result) {
                        is SolidNetworkResponse.Success -> {
                            callback.onResult(resource)
                        }
                        is  SolidNetworkResponse.Error-> {
                            callback.onError(UNKNOWN, result.errorMessage)
                        }
                        is  SolidNetworkResponse.Exception-> {
                            callback.onError(UNKNOWN, result.exception.message)
                        }
                    }
                }
            }
        }

        override fun deleteRdf(resource: RDFSource, callback: IASSRdfResourceCallback) {
            handleBasicExceptions(
                resource.getIdentifier().toString(),
                packageManager.getNameForUid(getCallingUid())!!,
                PermissionType.DELETE,
                { code, message ->
                    callback.onError(code, message)
                }
            ) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val result =
                        solidResourceManager.delete(resource)
                    when(result) {
                        is SolidNetworkResponse.Success -> {
                            callback.onResult(resource)
                        }
                        is  SolidNetworkResponse.Error-> {
                            callback.onError(UNKNOWN, result.errorMessage)
                        }
                        is  SolidNetworkResponse.Exception-> {
                            callback.onError(UNKNOWN, result.exception.message)
                        }
                    }
                }
            }
        }
    }
}