package com.pondersource.solidandroidclient.sdk

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.os.IBinder
import android.util.Log
import com.pondersource.solidandroidclient.ANDROID_SOLID_SERVICES_AUTH_SERVICE
import com.pondersource.solidandroidclient.ANDROID_SOLID_SERVICES_PACKAGE_NAME
import com.pondersource.solidandroidclient.IASSAuthenticatorService
import com.pondersource.solidandroidclient.IASSLoginCallback
import com.pondersource.solidandroidclient.IASSLogoutCallback
import com.pondersource.solidandroidclient.sdk.SolidException.SolidAppNotFoundException
import com.pondersource.solidandroidclient.sdk.SolidException.SolidNotLoggedInException
import com.pondersource.solidandroidclient.sdk.SolidException.SolidServiceConnectionException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class SolidSignInClient {

    companion object {
        private const val TAG = "SolidSignInClient"
        @Volatile
        private lateinit var INSTANCE: SolidSignInClient

        /**
         *  get a single instance of the class
         *  @param context ApplicationContext
         *  @return SolidSignInClient object
         */
        fun getInstance(
            context: Context,
            applicationInfo: ApplicationInfo,
            hasInstalledAndroidSolidServices: () -> Boolean
        ): SolidSignInClient {
            return if (Companion::INSTANCE.isInitialized) {
                INSTANCE
            } else {
                INSTANCE = SolidSignInClient(context, applicationInfo, hasInstalledAndroidSolidServices)
                INSTANCE
            }
        }
    }

    private var applicationInfo: ApplicationInfo
    private var applicationName: String
    private val hasInstalledAndroidSolidServices: () -> Boolean
    private val connectionFlow: MutableStateFlow<Boolean> = MutableStateFlow(false)
    private var iASSAuthService: IASSAuthenticatorService? = null
    private lateinit var appContext: Context
    private lateinit var bindIntent: Intent
    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(className: ComponentName, service: IBinder) {
            Log.d(TAG, "Service connected: $className")
            iASSAuthService = IASSAuthenticatorService.Stub.asInterface(service)
            connectionFlow.value = true
            Log.d(TAG, "Connection flow set to true, service bound successfully")
        }

        override fun onServiceDisconnected(className: ComponentName) {
            Log.w(TAG, "Service disconnected: $className — will re-bind when service restarts")
            iASSAuthService = null
            connectionFlow.value = false
        }
    }

    private constructor(
        context: Context,
        applicationInfo: ApplicationInfo,
        hasInstalledAndroidSolidServices: () -> Boolean
    ) {
        this.appContext = context.applicationContext
        this.applicationInfo = applicationInfo
        this.applicationName = appContext.packageManager.getApplicationLabel(this.applicationInfo).toString()
        this.hasInstalledAndroidSolidServices = hasInstalledAndroidSolidServices
        this.bindIntent = Intent().apply {
            setClassName(
                ANDROID_SOLID_SERVICES_PACKAGE_NAME,
                ANDROID_SOLID_SERVICES_AUTH_SERVICE
            )
        }
        bind()
    }

    private fun bind() {
        val bound = appContext.bindService(bindIntent, serviceConnection, Context.BIND_AUTO_CREATE)
        Log.d(TAG, "bindService() result: $bound")
        if (!bound) {
            Log.e(TAG, "bindService() returned false — ASS authenticator service not found or not exported")
        }
    }

    fun authServiceConnectionState(): Flow<Boolean> {
        return connectionFlow
    }

    private fun hasConnectedToService() = iASSAuthService != null

    fun checkConnectionWithASS(onContinue: () -> Unit) {
        Log.d(TAG, "checkConnectionWithASS called")
        return if (hasInstalledAndroidSolidServices()) {
            Log.d(TAG, "Android Solid Services is installed")
            if (hasConnectedToService()) {
                Log.d(TAG, "Service is connected")
                val hasLoggedIn = iASSAuthService!!.hasLoggedIn()
                Log.d(TAG, "hasLoggedIn() = $hasLoggedIn")
                if(hasLoggedIn) {
                    Log.d(TAG, "User is logged in, continuing")
                    onContinue()
                } else {
                    Log.w(TAG, "User has not logged in to Android Solid Services")
                    throw SolidNotLoggedInException("Please login to your Solid account in Android Solid Services app.")
                }
            } else {
                Log.e(TAG, "Service is not connected")
                throw SolidServiceConnectionException("Problem occurred while connecting to ASS app.")
            }
        } else {
            Log.e(TAG, "Android Solid Services is not installed")
            throw SolidAppNotFoundException("Please install Android Solid Services app on your device.")
        }
    }


    @Throws(Exception::class)
    fun getAccount() : SolidSignInAccount?{
        Log.d(TAG, "getAccount() called for package: ${applicationInfo.packageName}")
        if (hasInstalledAndroidSolidServices()) {
            Log.d(TAG, "Android Solid Services is installed")
            if (hasConnectedToService()) {
                Log.d(TAG, "Service is connected")
                val hasLoggedIn = iASSAuthService!!.hasLoggedIn()
                Log.d(TAG, "hasLoggedIn() = $hasLoggedIn")
                if(hasLoggedIn) {
                    val isAppAuthorized = iASSAuthService!!.isAppAuthorized()
                    Log.d(TAG, "isAppAuthorized() = $isAppAuthorized for package: ${applicationInfo.packageName}")
                    return if(isAppAuthorized) {
                        Log.d(TAG, "App is authorized, returning SolidSignInAccount")
                        SolidSignInAccount(
                            applicationInfo.packageName
                        )
                    } else {
                        Log.w(TAG, "App is NOT authorized - returning null. Package: ${applicationInfo.packageName}")
                        null
                    }
                } else {
                    Log.w(TAG, "User has not logged in - throwing SolidNotLoggedInException")
                    throw SolidNotLoggedInException()
                }
            } else {
                Log.e(TAG, "Service is not connected - throwing SolidServiceConnectionException")
                throw SolidServiceConnectionException()
            }
        } else {
            Log.e(TAG, "Android Solid Services is not installed - throwing SolidAppNotFoundException")
            throw SolidAppNotFoundException()
        }
    }

    fun requestLogin(callBack: (Boolean?, SolidException?) -> Unit) {
        Log.d(TAG, "requestLogin() called for package: ${applicationInfo.packageName}")
        try {
            checkConnectionWithASS {
                Log.d(TAG, "Connection check passed, requesting login")
                iASSAuthService!!.requestLogin(object : IASSLoginCallback.Stub() {
                    override fun onResult(granted: Boolean) {
                        Log.d(TAG, "requestLogin onResult: granted = $granted")
                        callBack(granted, null)
                    }

                    override fun onError(errorCode: Int, errorMessage: String) {
                        Log.e(TAG, "requestLogin onError: errorCode = $errorCode, errorMessage = $errorMessage")
                        callBack(null, handleSolidException(errorCode, errorMessage))
                    }
                })
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception in requestLogin: ${e.message}", e)
            callBack(null, e as? SolidException ?: SolidException.SolidServiceConnectionException(e.message ?: "Unknown error"))
        }
    }

    fun disconnectFromSolid(callBack: (Boolean) -> Unit) {
        checkConnectionWithASS {
            iASSAuthService!!.disconnectFromSolid(object : IASSLogoutCallback.Stub() {
                override fun onResult(granted: Boolean) {
                    callBack(granted)
                }

                override fun onError(errorCode: kotlin.Int, errorMessage: kotlin.String?) {
                    //TODO("Not yet implemented")
                }
            })
        }
    }
}