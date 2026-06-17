package com.pondersource.androidsolidservices.ui.main

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Application
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewModelScope
import com.pondersource.androidsolidservices.base.BaseViewModel
import com.pondersource.androidsolidservices.base.Constants
import com.pondersource.androidsolidservices.utils.BatteryOptimizationHelper
import com.pondersource.androidsolidservices.workers.TokenRefreshScheduler
import com.pondersource.solidandroidapi.Authenticator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named

@HiltViewModel
class SettingViewModel @Inject constructor(
    private val accountManager: AccountManager,
    private val authenticator: Authenticator,
    @Named(Constants.ASS_ACCOUNT_NAME) private val aSSAccountName: String,
    private val application: Application,
): BaseViewModel() {

    companion object {
        private const val AUTH_END_REDIRECT_URL = "com.pondersource.androidsolidservices:/oauth2logout"
    }

    private var account: Account? = null
    val logoutLoading = mutableStateOf(false)
    val logoutResult = mutableStateOf(false)
    val isBatteryOptimizationIgnored = mutableStateOf<Boolean?>(null)

    init {
        handleAccountManagement()
        checkBatteryOptimizationStatus()
    }
    
    fun checkBatteryOptimizationStatus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            isBatteryOptimizationIgnored.value = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(application)
        } else {
            isBatteryOptimizationIgnored.value = true // Not applicable for older versions
        }
    }
    
    fun requestBatteryOptimizationExemption() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            BatteryOptimizationHelper.requestBatteryOptimizationExemption(application)
        }
    }
    
    fun openBatteryOptimizationSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            BatteryOptimizationHelper.openBatteryOptimizationSettings(application)
        }
    }

    fun logout() {
        logoutLoading.value = true
        authenticator.resetProfile()
        TokenRefreshScheduler.cancel(application)
        account?.let {
            val deleteRes = accountManager.removeAccountExplicitly(it)
        }
        logoutLoading.value = false
        logoutResult.value = true
    }

    fun logoutWithBrowser() {
        viewModelScope.launch {
            authenticator.getTerminationSessionIntent(
                AUTH_END_REDIRECT_URL
            )
        }
    }

    private fun handleAccountManagement() {
        val profile = authenticator.getProfile()
        val userInfo = profile.userInfo
        
        if (userInfo == null) {
            return // User is not logged in yet
        }
        
        account = Account(
            userInfo.webId,
            aSSAccountName
        )

        val currentAccount = account ?: return
        var hasAddedBefore = false
        accountManager.accounts.forEach { acc ->
            if (acc.type == currentAccount.type && acc.name == currentAccount.name) {
                hasAddedBefore = true
            }
        }

        if (!hasAddedBefore) {
            accountManager.addAccountExplicitly(currentAccount, "password", null)
        }

    }
}