package com.pondersource.solidandroidapi

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.apicatalog.jsonld.http.media.MediaType as ApicatalogMediaType
import com.apicatalog.rdf.RdfDataset
import com.pondersource.shared.RdfMediaType
import com.pondersource.shared.util.RdfSerializer
import com.inrupt.client.Request
import com.inrupt.client.Response
import com.inrupt.client.openid.OpenIdConfig
import com.inrupt.client.openid.OpenIdException
import com.inrupt.client.openid.OpenIdSession
import com.inrupt.client.solid.SolidSyncClient
import com.pondersource.shared.HTTPAcceptType
import com.pondersource.shared.HTTPHeaderName
import com.pondersource.shared.RDFSource
import com.pondersource.shared.SolidNetworkResponse
import com.pondersource.shared.data.Profile
import com.pondersource.shared.data.UserInfo
import com.pondersource.shared.data.webid.WebId
import com.pondersource.shared.resource.Resource
import com.pondersource.shared.util.isSuccessful
import com.pondersource.shared.util.toPlainString
import com.pondersource.solidandroidapi.repository.UserRepository
import com.pondersource.solidandroidapi.repository.UserRepositoryImplementation
import net.openid.appauth.AppAuthConfiguration
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.AuthorizationServiceDiscovery
import net.openid.appauth.ClientSecretBasic
import net.openid.appauth.ClientSecretPost
import net.openid.appauth.EndSessionRequest
import net.openid.appauth.NoClientAuthentication
import net.openid.appauth.RegistrationRequest
import net.openid.appauth.ResponseTypeValues
import net.openid.appauth.TokenResponse
import net.openid.appauth.connectivity.ConnectionBuilder
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import net.openid.appauth.TokenRequest
import org.json.JSONObject
import org.jose4j.jwk.HttpsJwks
import org.jose4j.jwt.JwtClaims
import org.jose4j.jwt.NumericDate
import org.jose4j.jwt.consumer.InvalidJwtException
import org.jose4j.jwt.consumer.JwtConsumerBuilder
import org.jose4j.keys.resolvers.HttpsJwksVerificationKeyResolver
import java.io.InputStream
import java.net.URI
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * Authenticator is responsible to do the Authentication phase with the selected Identity Provider.
 */
class AuthenticatorImplementation : Authenticator {

    companion object {
        private const val TAG = "AuthenticatorImpl"
        private const val TOKEN_REFRESH_GRACE_MS = 300_000L
        private const val CONNECTION_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 10_000

        /**
         * A [ConnectionBuilder] that allows both HTTP and HTTPS connections.
         * AppAuth's [net.openid.appauth.connectivity.DefaultConnectionBuilder] hard-rejects
         * HTTP, which prevents connecting to local Solid servers (e.g. JSS) running without SSL.
         */
        private val HTTP_AND_HTTPS_CONNECTION_BUILDER = ConnectionBuilder { uri ->
            val url = URL(uri.toString())
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = CONNECTION_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.instanceFollowRedirects = false
            conn
        }

        @Volatile
        private lateinit var INSTANCE: Authenticator

        fun getInstance(
            context: Context,
        ): Authenticator {
            return if (Companion::INSTANCE.isInitialized) {
                INSTANCE
            } else {
                INSTANCE = AuthenticatorImplementation(context)
                INSTANCE
            }
        }
    }

    private val userRepository: UserRepository
    private val authService: AuthorizationService
    private var profile: Profile

    private constructor(
        context: Context,
    ) {
        this.userRepository = UserRepositoryImplementation.getInstance(context)
        val appAuthConfig = AppAuthConfiguration.Builder()
            .setConnectionBuilder(HTTP_AND_HTTPS_CONNECTION_BUILDER)
            .build()
        this.authService = AuthorizationService(context, appAuthConfig)
        this.profile = userRepository.readProfile()
    }

    private fun updateRegistrationResponse(
        regResponse: net.openid.appauth.RegistrationResponse?
    ) {
        profile.authState.update(regResponse)
        userRepository.writeProfile(profile)
    }

    private fun updateAuthorizationResponse(
        authResponse: AuthorizationResponse?,
        authException: AuthorizationException?
    ) {
        profile.authState.update(authResponse, authException)
        userRepository.writeProfile(profile)
    }

    private fun updateTokenResponse(
        tokenResponse: TokenResponse?,
        authException: AuthorizationException?
    ) {
        profile.authState.update(tokenResponse, authException)
        userRepository.writeProfile(profile)
    }

    private fun getUserInfoFromIdToken(): UserInfo? {
        if (!isUserAuthorized()) return null
        val idToken = profile.authState.idToken ?: return null
        val webId = getWebId(idToken)
        return UserInfo(webId)
    }

    private suspend fun getAuthorizationConf(
        oidcIssuer: String
    ): Pair<AuthorizationServiceConfiguration?, AuthorizationException?> {
        return suspendCoroutine { cont ->
            Thread {
                try {
                    val discoveryUri = Uri.parse(oidcIssuer).buildUpon()
                        .appendPath(".well-known")
                        .appendPath("openid-configuration")
                        .build()
                    val conn = HTTP_AND_HTTPS_CONNECTION_BUILDER.openConnection(discoveryUri)
                    conn.setRequestProperty("Accept", "application/json")
                    val responseCode = (conn as HttpURLConnection).responseCode
                    if (responseCode == HttpURLConnection.HTTP_OK) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        conn.disconnect()
                        val discovery = AuthorizationServiceDiscovery(JSONObject(body))
                        val config = AuthorizationServiceConfiguration(discovery)
                        cont.resume(Pair(config, null))
                    } else {
                        conn.disconnect()
                        cont.resume(Pair(null, AuthorizationException.fromTemplate(
                            AuthorizationException.GeneralErrors.NETWORK_ERROR,
                            Exception("HTTP $responseCode from OIDC discovery endpoint")
                        )))
                    }
                } catch (e: Exception) {
                    cont.resume(Pair(null, AuthorizationException.fromTemplate(
                        AuthorizationException.GeneralErrors.NETWORK_ERROR, e
                    )))
                }
            }.start()
        }
    }

    private suspend fun registerToOpenId(
        conf: AuthorizationServiceConfiguration,
        redirectUri: String,
    ) {
        val regReq = RegistrationRequest.Builder(
            conf,
            listOf(Uri.parse(redirectUri))
        ).setAdditionalParameters(mapOf(
            "client_name" to "Android Solid Services",
            "id_token_signed_response_alg" to conf.discoveryDoc!!.idTokenSigningAlgorithmValuesSupported[0],
        ))
            .setSubjectType("public")
            .setGrantTypeValues(listOf("authorization_code", "refresh_token"))
            .build()

        val res = suspendCoroutine { cont ->
            authService.performRegistrationRequest(regReq) { response, ex ->
                if (ex != null) {
                    Log.e(TAG, "registerToOpenId failed: ${ex.errorDescription}", ex)
                } else if (response != null) {
                    Log.d(TAG, "registerToOpenId success: clientId=${response.clientId}, " +
                        "authMethod=${response.tokenEndpointAuthMethod}, " +
                        "hasSecret=${response.clientSecret != null}")
                }
                cont.resume(response)
            }
        }
        updateRegistrationResponse(res)
    }

    /**
     * Returns the appropriate [net.openid.appauth.ClientAuthentication] based on the
     * `token_endpoint_auth_method` from the dynamic registration response.
     *
     * `oidc-provider` (used by JSS) generates a `client_secret` for ALL registered clients,
     * even when `token_endpoint_auth_method` is `"none"`. Checking only for the secret's
     * presence would incorrectly send `ClientSecretBasic`, causing `invalid_client` errors.
     */
    private fun getClientAuthentication(): net.openid.appauth.ClientAuthentication {
        val regResponse = profile.authState.lastRegistrationResponse
            ?: return NoClientAuthentication.INSTANCE
        val authMethod = regResponse.tokenEndpointAuthMethod
        val secret = regResponse.clientSecret
        Log.d(TAG, "getClientAuthentication: method=$authMethod, hasSecret=${secret != null}")
        return when (authMethod) {
            "none", null -> NoClientAuthentication.INSTANCE
            "client_secret_post" -> if (secret != null) ClientSecretPost(secret) else NoClientAuthentication.INSTANCE
            else -> if (secret != null) ClientSecretBasic(secret) else NoClientAuthentication.INSTANCE
        }
    }

    private suspend fun requestToken(): Pair<TokenResponse?, AuthorizationException?> {
        val authResponse = profile.authState.lastAuthorizationResponse
            ?: return Pair(null, profile.authState.authorizationException)
        return performManualTokenRequest(authResponse.createTokenExchangeRequest())
    }

    private suspend fun refreshToken(): Pair<TokenResponse?, AuthorizationException?> {
        val authResponse = profile.authState.lastAuthorizationResponse
            ?: return Pair(null, profile.authState.authorizationException)
        return performManualTokenRequest(profile.authState.createTokenRefreshRequest())
    }

    /**
     * Performs the token exchange manually instead of using [AuthorizationService.performTokenRequest],
     * because AppAuth v0.11.1 hardcodes an HTTPS-only check on the `iss` claim of the `id_token`
     * in [net.openid.appauth.IdToken.validate]. HTTP issuers (e.g. local JSS) fail with
     * "Issuer must be an https URL". By doing the HTTP POST ourselves, we skip that validation.
     */
    private suspend fun performManualTokenRequest(
        tokenRequest: TokenRequest
    ): Pair<TokenResponse?, AuthorizationException?> {
        return suspendCoroutine { cont ->
            Thread {
                try {
                    val tokenUri = Uri.parse(tokenRequest.configuration.tokenEndpoint.toString())
                    val conn = HTTP_AND_HTTPS_CONNECTION_BUILDER.openConnection(tokenUri) as HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")

                    val params = mutableMapOf<String, String>()
                    params["grant_type"] = tokenRequest.grantType
                    params["client_id"] = tokenRequest.clientId
                    tokenRequest.authorizationCode?.let { params["code"] = it }
                    tokenRequest.redirectUri?.let { params["redirect_uri"] = it.toString() }
                    tokenRequest.codeVerifier?.let { params["code_verifier"] = it }
                    tokenRequest.refreshToken?.let { params["refresh_token"] = it }
                    tokenRequest.scope?.let { params["scope"] = it }

                    val regResponse = profile.authState.lastRegistrationResponse
                    val authMethod = regResponse?.tokenEndpointAuthMethod
                    when (authMethod) {
                        "client_secret_post" ->
                            regResponse?.clientSecret?.let { params["client_secret"] = it }
                        "client_secret_basic" ->
                            regResponse?.clientSecret?.let { secret ->
                                val creds = "${tokenRequest.clientId}:$secret"
                                conn.setRequestProperty(
                                    "Authorization",
                                    "Basic " + android.util.Base64.encodeToString(
                                        creds.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP
                                    )
                                )
                            }
                        else -> { /* "none" or null: client_id in body is sufficient */ }
                    }

                    val body = params.entries.joinToString("&") {
                        "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
                    }
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

                    val responseCode = conn.responseCode
                    if (responseCode == HttpURLConnection.HTTP_OK) {
                        val responseBody = conn.inputStream.bufferedReader().use { it.readText() }
                        conn.disconnect()
                        val json = JSONObject(responseBody)
                        val tokenResponse = buildTokenResponse(tokenRequest, json)
                        updateTokenResponse(tokenResponse, null)
                        cont.resume(Pair(tokenResponse, null))
                    } else {
                        val errorBody = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                        conn.disconnect()
                        Log.e(TAG, "Token request HTTP $responseCode: $errorBody")
                        val ex = try {
                            val ej = JSONObject(errorBody)
                            AuthorizationException.fromOAuthTemplate(
                                AuthorizationException.TokenRequestErrors.byString(ej.optString("error")),
                                ej.optString("error_description"),
                                ej.optString("error_uri"),
                                null
                            )
                        } catch (_: Exception) {
                            AuthorizationException.fromTemplate(
                                AuthorizationException.GeneralErrors.NETWORK_ERROR,
                                Exception("HTTP $responseCode: $errorBody")
                            )
                        }
                        updateTokenResponse(null, ex)
                        cont.resume(Pair(null, ex))
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Token request exception", e)
                    val ex = AuthorizationException.fromTemplate(
                        AuthorizationException.GeneralErrors.NETWORK_ERROR, e
                    )
                    updateTokenResponse(null, ex)
                    cont.resume(Pair(null, ex))
                }
            }.start()
        }
    }

    private fun buildTokenResponse(request: TokenRequest, json: JSONObject): TokenResponse {
        val builder = TokenResponse.Builder(request)
            .setTokenType(json.optString("token_type", null))
            .setAccessToken(json.optString("access_token", null))
            .setIdToken(json.optString("id_token", null))
            .setRefreshToken(json.optString("refresh_token", null))
            .setScope(json.optString("scope", null))
        if (json.has("expires_in")) {
            val expiresInSecs = json.getLong("expires_in")
            builder.setAccessTokenExpirationTime(
                System.currentTimeMillis() + expiresInSecs * 1000L
            )
        }
        val additional = mutableMapOf<String, String>()
        val knownKeys = setOf("token_type", "access_token", "id_token", "refresh_token", "scope", "expires_in", "expires_at")
        for (key in json.keys()) {
            if (key !in knownKeys) {
                additional[key] = json.optString(key)
            }
        }
        if (additional.isNotEmpty()) {
            builder.setAdditionalParameters(additional)
        }
        return builder.build()
    }

    private suspend fun getWebIdProfile(webId: String): WebId {
        Log.d(TAG, "getWebIdProfile: fetching $webId")
        val webIdResponse = read(URI.create(webId), WebId::class.java)
        if (webIdResponse is SolidNetworkResponse.Success) {
            Log.d(TAG, "getWebIdProfile: success via Inrupt client")
            return webIdResponse.data
        }
        val inruptError = when (webIdResponse) {
            is SolidNetworkResponse.Error -> "HTTP ${webIdResponse.errorCode}: ${webIdResponse.errorMessage}"
            is SolidNetworkResponse.Exception -> webIdResponse.exception.message
            else -> "unknown"
        }
        Log.w(TAG, "getWebIdProfile: Inrupt client failed ($inruptError), trying manual fetch")
        return fetchWebIdManually(webId)
    }

    /**
     * Fetches the WebID profile document manually using [HTTP_AND_HTTPS_CONNECTION_BUILDER].
     * Fallback for when the Inrupt [SolidSyncClient] cannot handle the URL (e.g. HTTP).
     */
    private suspend fun fetchWebIdManually(webIdUrl: String): WebId {
        return suspendCoroutine { cont ->
            Thread {
                try {
                    val uri = URI.create(webIdUrl)
                    val fetchUrl = URI(uri.scheme, uri.authority, uri.path, uri.query, null).toString()
                    val conn = HTTP_AND_HTTPS_CONNECTION_BUILDER.openConnection(
                        Uri.parse(fetchUrl)
                    ) as HttpURLConnection
                    conn.requestMethod = "GET"
                    conn.setRequestProperty("Accept", "text/turtle, application/ld+json;q=0.9")
                    profile.authState.lastTokenResponse?.let { token ->
                        conn.setRequestProperty("Authorization", "${token.tokenType} ${token.accessToken}")
                    }

                    val responseCode = conn.responseCode
                    if (responseCode == HttpURLConnection.HTTP_OK) {
                        val contentType = conn.getHeaderField("Content-Type") ?: "text/turtle"
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        conn.disconnect()
                        Log.d(TAG, "fetchWebIdManually: HTTP 200, contentType=$contentType, bodyLen=${body.length}")
                        val dataset = RdfSerializer.deserialize(body.byteInputStream(), contentType)
                        val rdfMediaType = RdfMediaType.of(contentType)
                        cont.resume(WebId(URI.create(webIdUrl), rdfMediaType, dataset))
                    } else {
                        val errorBody = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                        conn.disconnect()
                        cont.resumeWithException(
                            Exception("HTTP $responseCode fetching WebID profile: $errorBody")
                        )
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "fetchWebIdManually failed", e)
                    cont.resumeWithException(e)
                }
            }.start()
        }
    }

    suspend fun <T: Resource> read(
        resource: URI,
        clazz: Class<T>,
    ): SolidNetworkResponse<T> {

        val client: SolidSyncClient = SolidSyncClient.getClient()
        try {
            val tokenResponse = if (needsTokenRefresh()) {
                val tokenResponse = getLastTokenResponse()
                client.session(OpenIdSession.ofIdToken(tokenResponse!!.idToken!!))
                tokenResponse
            } else {
                getLastTokenResponse()
            }

            val request = Request.newBuilder()
                .uri(resource)
                .header(HTTPHeaderName.ACCEPT, if (RDFSource::class.java.isAssignableFrom(clazz)) HTTPAcceptType.JSON_LD else HTTPAcceptType.OCTET_STREAM)
                .header(HTTPHeaderName.AUTHORIZATION, "${tokenResponse?.tokenType} ${tokenResponse?.accessToken}")
                .GET()
                .build()

            val response: Response<InputStream> = client.send(
                request,
                Response.BodyHandlers.ofInputStream()
            )

            return if (response.isSuccessful()) {
                SolidNetworkResponse.Success(constructObject(response, clazz))
            } else {
                SolidNetworkResponse.Error(response.statusCode(), response.body().toPlainString())
            }
        } catch (e: Exception) {
            return SolidNetworkResponse.Exception(e)
        }
    }

    private fun <T> constructObject(
        response: Response<InputStream>,
        clazz: Class<T>
    ): T {
        val type = response.headers().firstValue(HTTPHeaderName.CONTENT_TYPE)
            .orElse(HTTPAcceptType.OCTET_STREAM)
        val string = response.body().toPlainString()
        if (RDFSource::class.java.isAssignableFrom(clazz)) {
            // Deserialize using RdfSerializer
            val dataSet = RdfSerializer.deserialize(string.byteInputStream(), type)
            val rdfMediaType = RdfMediaType.of(type)
            // Try RdfMediaType constructor first, fallback to ApicatalogMediaType for compatibility
            return try {
                clazz.getConstructor(URI::class.java, RdfMediaType::class.java, RdfDataset::class.java)
                    .newInstance(response.uri(), rdfMediaType, dataSet)
            } catch (e: NoSuchMethodException) {
                // Fallback to old MediaType constructor for backward compatibility
                clazz.getConstructor(URI::class.java, ApicatalogMediaType::class.java, RdfDataset::class.java)
                    .newInstance(response.uri(), ApicatalogMediaType.of(type), dataSet)
            }
        } else {
            return clazz
                .getConstructor(URI::class.java, String::class.java, InputStream::class.java)
                .newInstance(response.uri(), type, string.byteInputStream())
        }
    }


    override suspend fun createAuthenticationIntentWithWebId(
        webId: String,
        redirectUri: String,
    ) : Pair<Intent?, String?> {
        val webIdDetails = getWebIdProfile(webId)

        return createAuthenticationIntentWithOidcIssuer(
            webIdDetails.getOidcIssuers()[0].toString(),
            redirectUri
        )
    }

    override suspend fun createAuthenticationIntentWithOidcIssuer(
        oidcIssuer: String,
        redirectUri: String,
    ) : Pair<Intent?, String?> {

        val conf = getAuthorizationConf(oidcIssuer)

        return if (conf.first != null) {

            registerToOpenId(conf.first!!, redirectUri)

            if (profile.authState.lastRegistrationResponse != null) {
                val builder = AuthorizationRequest.Builder(
                    conf.first!!,
                    profile.authState.lastRegistrationResponse!!.clientId,
                    ResponseTypeValues.CODE,
                    Uri.parse(redirectUri))

                val authRequest = builder
                    .setScopes( "webid", "openid", "offline_access",)
                    .setPrompt("consent")
                    .setResponseMode(AuthorizationRequest.ResponseMode.QUERY)
                    .build()

                val authIntent = authService.getAuthorizationRequestIntent(authRequest)
                Pair(authIntent, null)
            }
            else {
                Pair(null, "can not register to OpenId")
            }
        } else {
            Pair(null, "can not get access to web-id issuer configurations.")
        }
    }

    override suspend fun submitAuthorizationResponse(
        authResponse: AuthorizationResponse?,
        authException: AuthorizationException?
    ) {
        updateAuthorizationResponse(authResponse, authException)
        if (authException == null && authResponse != null) {
            Log.d(TAG, "submitAuthorizationResponse: starting token exchange")
            val (tokenResponse, tokenException) = requestToken()
            if (tokenException != null || tokenResponse == null) {
                val msg = "Token exchange failed: ${tokenException?.errorDescription ?: tokenException?.message ?: "no token received"}"
                Log.e(TAG, msg, tokenException)
                throw Exception(msg)
            }
            Log.d(TAG, "submitAuthorizationResponse: token exchange succeeded, isAuthorized=${profile.authState.isAuthorized}")
            val userInfo = getUserInfoFromIdToken()
            if (userInfo == null) {
                val msg = "Could not extract user info from ID token (isAuthorized=${profile.authState.isAuthorized}, hasIdToken=${profile.authState.idToken != null})"
                Log.e(TAG, msg)
                throw Exception(msg)
            }
            Log.d(TAG, "submitAuthorizationResponse: got userInfo, webId=${userInfo.webId}")
            profile.userInfo = userInfo
            userRepository.writeProfile(profile)

            try {
                profile.webId = getWebIdProfile(userInfo.webId)
                userRepository.writeProfile(profile)
                Log.d(TAG, "submitAuthorizationResponse: login complete with WebID profile")
            } catch (e: Exception) {
                Log.w(TAG, "submitAuthorizationResponse: login succeeded but WebID profile fetch failed: ${e.message}", e)
            }
        }
    }

    override suspend fun getLastTokenResponse(): TokenResponse? {
        checkTokenAndRefresh()
        return profile.authState.lastTokenResponse
    }

    private suspend fun checkTokenAndRefresh() {
        if (needsTokenRefresh()){
            refreshToken()
        } else {
            //Token is still valid
        }
    }

    override fun needsTokenRefresh(): Boolean {
        val lastTokenResponse = profile.authState.lastTokenResponse ?: return true
        val expirationTime = lastTokenResponse.accessTokenExpirationTime ?: return true
        val nowWithGraceMs = System.currentTimeMillis() + TOKEN_REFRESH_GRACE_MS
        return nowWithGraceMs > expirationTime
    }

    override suspend fun performTokenRefresh(): TokenResponse? {
        val (tokenResponse, _) = refreshToken()
        return tokenResponse
    }

    override fun isUserAuthorized(): Boolean {
        return profile.authState.isAuthorized
    }

    override fun isUserFullyAuthorized(): Boolean {
        return profile.authState.isAuthorized
            && !profile.userInfo?.webId.isNullOrBlank()
            && profile.webId != null
    }

    override suspend fun recoverWebIdProfile(): Boolean {
        if (profile.webId != null) {
            return true
        }
        if (!profile.authState.isAuthorized) {
            Log.w(TAG, "recoverWebIdProfile: not authorized, cannot recover")
            return false
        }
        val userWebId = profile.userInfo?.webId
        if (userWebId.isNullOrBlank()) {
            Log.w(TAG, "recoverWebIdProfile: userInfo.webId is missing, cannot recover")
            return false
        }
        return try {
            profile.webId = getWebIdProfile(userWebId)
            userRepository.writeProfile(profile)
            Log.d(TAG, "recoverWebIdProfile: recovered WebID profile for $userWebId")
            true
        } catch (e: Exception) {
            Log.e(TAG, "recoverWebIdProfile: failed to fetch WebID profile for $userWebId: ${e.message}", e)
            false
        }
    }

    override fun getProfile() = profile

    override fun resetProfile() {
        profile = Profile()
        userRepository.writeProfile(profile)
    }

    override suspend fun getTerminationSessionIntent(
        logoutRedirectUrl: String,
    ) : Pair<Intent?, String?>{

        return if (profile.authState.lastAuthorizationResponse != null &&
            profile.authState.authorizationServiceConfiguration != null) {

            val token =  getLastTokenResponse()
            val endSessionReq = EndSessionRequest.Builder(profile.authState.authorizationServiceConfiguration!!)
                .setIdTokenHint(token!!.idToken)
                .setPostLogoutRedirectUri(Uri.parse(logoutRedirectUrl))
                .build()
            Pair(authService.getEndSessionRequestIntent(endSessionReq), null)
        } else {
            Pair(null, "There is no configuration")
        }
    }

    private fun parseIdToken(idToken: String, config: OpenIdConfig): JwtClaims {
        return try {
            val builder = JwtConsumerBuilder()

            // Required by OpenID Connect
            builder.setRequireExpirationTime()
            builder.setExpectedIssuers(true, *arrayOfNulls<String>(0))
            builder.setRequireSubject()
            builder.setRequireIssuedAt()

            // If a grace period is set, allow for some clock skew
            if (config.expGracePeriodSecs > 0) {
                builder.setAllowedClockSkewInSeconds(config.expGracePeriodSecs)
            } else {
                builder.setEvaluationTime(NumericDate.fromSeconds(Instant.now().epochSecond))
            }

            // If an expected audience is set, verify that we have the correct value
            if (config.expectedAudience != null) {
                builder.setExpectedAudience(true, config.expectedAudience)
            } else {
                builder.setSkipDefaultAudienceValidation()
            }

            // If a JWKS location is set, perform signature validation
            if (config.publicKeyLocation != null) {
                val jwks = HttpsJwks(config.publicKeyLocation.toString())
                val resolver = HttpsJwksVerificationKeyResolver(jwks)
                builder.setVerificationKeyResolver(resolver)
            } else {
                builder.setSkipSignatureVerification()
            }

            val consumer = builder.build()
            consumer.processToClaims(idToken)
        } catch (ex: InvalidJwtException) {
            throw OpenIdException("Unable to parse ID token", ex)
        }
    }

    private fun getWebId(idToken: String): String {
        val claims = parseIdToken(idToken, OpenIdConfig())
        val webId = claims.getClaimValueAsString("webid")
        return webId ?: claims.getClaimValueAsString("sub")
    }
}
