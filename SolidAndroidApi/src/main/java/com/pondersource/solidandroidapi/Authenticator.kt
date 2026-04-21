package com.pondersource.solidandroidapi

import android.content.Intent
import com.pondersource.shared.data.Profile

interface Authenticator {

    /**
     * @param webId user's webId
     * @param redirectUri your application's redirect URL which you declared in your app.
     * This parameter should be set correctly to be able to return to your application after doing the authentication phase in a browser on the phone.
     * @return A pair of intent and an error message. The intent should be used to start the authentication in a browser.
     * In case it is null then the error message will contain the reason. in which can be showed to user.
     */
    suspend fun createAuthenticationIntentWithWebId(
        webId: String,
        redirectUri: String,
    ) : Pair<Intent?, String?>

    /**
     * @param oidcIssuer Identity Issuer url
     * @param redirectUri your application's redirect URL which you declared in your app.
     * This parameter should be set correctly to be able to return to your application after doing the authentication phase in a browser on the phone.
     * @return A pair of intent and an error message. The intent should be used to start the authentication in a browser.
     * In case it is null then the error message will contain the reason. in which can be showed to user.
     */
    suspend fun createAuthenticationIntentWithOidcIssuer(
        oidcIssuer: String,
        redirectUri: String,
    ) : Pair<Intent?, String?>

    /**
     * After using the intent (createAuthenticationIntentWithOidcIssuer, createAuthenticationIntentWithWebId) in the browser and completing the authentication, you need to call this method with the returned data from browser.
     * @param authResponse can be created from returned intent
     * @param authException can be created from returned intent
     */
    suspend fun submitAuthorizationResponse(
        authResponse: net.openid.appauth.AuthorizationResponse?,
        authException: net.openid.appauth.AuthorizationException?
    )

    /**
     * @return TokenResponse of the user which can be used to make authenticated requests
     */
    suspend fun getLastTokenResponse(): net.openid.appauth.TokenResponse?

    /**
     * Checks if the user token needs to be refreshed (e.g. expired or within grace period).
     * @return true if token should be refreshed before use
     */
    fun needsTokenRefresh(): Boolean

    /**
     * Forces a token refresh (e.g. after a 401 from the server). Use when the server rejects
     * the token even though [needsTokenRefresh] was false (e.g. clock skew or server-side expiry).
     * @return New [net.openid.appauth.TokenResponse] if refresh succeeded, null otherwise
     */
    suspend fun performTokenRefresh(): net.openid.appauth.TokenResponse?

    /**
     * Checks if the user is authorized
     * @return bool
     */
    fun isUserAuthorized(): Boolean

    /**
     * Checks if the user is fully authorized with a complete profile.
     * Unlike [isUserAuthorized], this also requires the WebID profile document to have been
     * fetched successfully. Callers that depend on [getProfile].webId (e.g. resource uploads)
     * should gate on this instead of [isUserAuthorized].
     */
    fun isUserFullyAuthorized(): Boolean

    /**
     * Attempts to recover a missing WebID profile document when the auth state is authorized
     * but [getProfile].webId is null (e.g. because the initial fetch during login failed).
     * If [getProfile].userInfo.webId is available, re-fetches the WebID profile document and
     * persists it.
     * @return true if the WebID profile is now populated, false otherwise.
     */
    suspend fun recoverWebIdProfile(): Boolean

    /**
     * @return The user's profile such as AuthState, WebId and WebIdDetails
     */
    fun getProfile(): Profile

    /**
     * clears saved user's data. Can be used after logout in your application
     */
    fun resetProfile()

    suspend fun getTerminationSessionIntent(
        logoutRedirectUrl: String,
    ) : Pair<Intent?, String?>
}