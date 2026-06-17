package com.pondersource.androidsolidservices.ui.login

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewModelScope
import com.pondersource.androidsolidservices.base.BaseViewModel
import com.pondersource.androidsolidservices.workers.TokenRefreshScheduler
import com.pondersource.solidandroidapi.Authenticator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationResponse
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(
    val authenticator: Authenticator,
    private val application: Application,
): BaseViewModel() {

    companion object {
        private const val AUTH_APP_REDIRECT_URL = "com.pondersource.androidsolidservices:/oauth2redirect"
        private const val OIDC_ISSUER_INRUPT_COM = "https://login.inrupt.com"
        private const val OIDC_ISSUER_SOLIDCOMMIUNITY = "https://solidcommunity.net"
    }

    val loginBrowserIntent = mutableStateOf<Intent?>(null)
    val loginBrowserIntentErrorMessage = mutableStateOf<String?>(null)
    val loginLoading = mutableStateOf(false)
    val loginResult = mutableStateOf(false)

    fun loginWithWebId(
        webId: String,
    ) {
        viewModelScope.launch {
            loginLoading.value = true
            val intentRes =
                authenticator.createAuthenticationIntentWithWebId(
                    webId,
                    AUTH_APP_REDIRECT_URL
                )
            loginBrowserIntentErrorMessage.value = intentRes.second
            loginBrowserIntent.value = intentRes.first
        }
    }

    fun loginWithInruptCom() {
        viewModelScope.launch {
            loginLoading.value = true
            val intentRes =
                authenticator.createAuthenticationIntentWithOidcIssuer(
                    OIDC_ISSUER_INRUPT_COM,
                    AUTH_APP_REDIRECT_URL,
                )
            loginBrowserIntentErrorMessage.value = intentRes.second
            loginBrowserIntent.value = intentRes.first
        }
    }

    fun loginWithSolidcommunity() {
        viewModelScope.launch {
            loginLoading.value = true
            val intentRes =
                authenticator.createAuthenticationIntentWithOidcIssuer(
                    OIDC_ISSUER_SOLIDCOMMIUNITY,
                    AUTH_APP_REDIRECT_URL,
                )
            loginBrowserIntentErrorMessage.value = intentRes.second
            loginBrowserIntent.value = intentRes.first
        }
    }

    fun loginWithCustomOidcIssuer(oidcIssuerUrl: String) {
        viewModelScope.launch {
            loginLoading.value = true
            val intentRes =
                authenticator.createAuthenticationIntentWithOidcIssuer(
                    oidcIssuerUrl.trimEnd('/'),
                    AUTH_APP_REDIRECT_URL,
                )
            loginBrowserIntentErrorMessage.value = intentRes.second
            loginBrowserIntent.value = intentRes.first
        }
    }

    fun submitAuthorizationResponse(
        authorizationResponse: AuthorizationResponse?,
        authorizationException: AuthorizationException?
    ) {
        viewModelScope.launch {
            try {
                authenticator.submitAuthorizationResponse(
                    authorizationResponse,
                    authorizationException
                )
            } catch (e: Exception) {
                loginBrowserIntentErrorMessage.value =
                    e.message ?: "Authentication failed"
            }
            loginLoading.value = false
            loginBrowserIntent.value = null
            if (isLoggedIn()) {
                loginBrowserIntentErrorMessage.value = null
                loginResult.value = true
                TokenRefreshScheduler.schedule(application)
            } else {
                loginResult.value = false
                if (loginBrowserIntentErrorMessage.value == null) {
                    loginBrowserIntentErrorMessage.value =
                        authorizationException?.errorDescription
                            ?: "A problem during login occurred!"
                }
            }
        }
    }

    fun isLoggedIn(): Boolean {
        return authenticator.isUserAuthorized()
    }
}