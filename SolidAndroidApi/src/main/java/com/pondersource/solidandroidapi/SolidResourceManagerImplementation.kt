package com.pondersource.solidandroidapi

import android.content.Context
import android.util.Log
import com.apicatalog.jsonld.http.media.MediaType as ApicatalogMediaType
import com.apicatalog.rdf.RdfDataset
import com.pondersource.shared.RdfMediaType
import com.pondersource.shared.util.RdfSerializer
import com.inrupt.client.Request
import com.inrupt.client.Response
import com.inrupt.client.openid.OpenIdSession
import com.inrupt.client.solid.SolidSyncClient
import com.pondersource.shared.HTTPAcceptType
import com.pondersource.shared.HTTPHeaderName
import com.pondersource.shared.RDFSource
import com.pondersource.shared.SolidNetworkResponse
import com.pondersource.shared.resource.Resource
import com.pondersource.shared.resource.SolidContainer
import com.pondersource.shared.util.isSuccessful
import com.pondersource.shared.util.toPlainString
import com.pondersource.shared.vocab.LDP
import net.openid.appauth.TokenResponse
import okhttp3.Headers
import java.io.InputStream
import java.net.URI

class SolidResourceManagerImplementation: SolidResourceManager {

    companion object {
        private const val TAG = "SolidResourceManager"
        private const val HTTP_STATUS_UNAUTHORIZED = 401

        @Volatile
        private lateinit var INSTANCE: SolidResourceManager

        fun getInstance(
            context: Context,
        ): SolidResourceManager {
            return if (Companion::INSTANCE.isInitialized) {
                INSTANCE
            } else {
                INSTANCE = SolidResourceManagerImplementation(context)
                INSTANCE
            }
        }
    }

    private val auth: Authenticator
    private val client: SolidSyncClient = SolidSyncClient.getClient()

    private constructor(context: Context) {
        this.auth = AuthenticatorImplementation.getInstance(context)
    }

    private fun updateClientWithNewToken(newTokenId: String) {
        client.session(OpenIdSession.ofIdToken(newTokenId))
    }

    private suspend fun handleTokenRefreshAndReturn(): TokenResponse? {

        if (auth.getProfile().userInfo == null) {
            throw IllegalArgumentException("Auth object should be authenticated before interacting with resources.")
        }

        return if (auth.needsTokenRefresh()) {
            val tokenResponse = auth.getLastTokenResponse()
            updateClientWithNewToken(tokenResponse!!.idToken!!)
            tokenResponse
        } else {
            auth.getLastTokenResponse()
        }
    }

    /**
     * On 401, force refresh and update client session so the next request uses a fresh token.
     * @return New TokenResponse if refresh succeeded, null otherwise (caller should not retry)
     */
    private suspend fun refreshTokenAndUpdateClientOnUnauthorized(): TokenResponse? {
        val tokenResponse = auth.performTokenRefresh() ?: return null
        updateClientWithNewToken(tokenResponse.idToken!!)
        return tokenResponse
    }

    override suspend fun <T: Resource> read(
        resource: URI,
        clazz: Class<T>,
    ): SolidNetworkResponse<T> {

        try {
            val tokenResponse = handleTokenRefreshAndReturn()

            val request = Request.newBuilder()
                .uri(resource)
                .header(HTTPHeaderName.ACCEPT, if (RDFSource::class.java.isAssignableFrom(clazz)) HTTPAcceptType.JSON_LD else HTTPAcceptType.ANY)
                .header(HTTPHeaderName.AUTHORIZATION, "${tokenResponse?.tokenType} ${tokenResponse?.accessToken}")
                .GET()
                .build()

            // Log request details
            Log.d(TAG, "=== HTTP GET Request ===")
            Log.d(TAG, "URI: ${request.uri()}")
            Log.d(TAG, "Method: GET")
            Log.d(TAG, "Headers:")
            val acceptHeader = if (RDFSource::class.java.isAssignableFrom(clazz)) HTTPAcceptType.JSON_LD else HTTPAcceptType.ANY
            Log.d(TAG, "  Accept: $acceptHeader")
            try {
                val authHeader = request.headers().firstValue(HTTPHeaderName.AUTHORIZATION).orElse("")
                Log.d(TAG, "  Authorization: ${authHeader.take(50)}...")
            } catch (e: Exception) {
                Log.d(TAG, "  Authorization: ${tokenResponse?.tokenType} ${tokenResponse?.idToken?.take(20)}...")
            }

            var response: Response<InputStream> = client.send(
                request,
                Response.BodyHandlers.ofInputStream()
            )

            // Retry once with refreshed token on 401 (e.g. server-side expiry or clock skew)
            if (response.statusCode() == HTTP_STATUS_UNAUTHORIZED) {
                val newToken = refreshTokenAndUpdateClientOnUnauthorized()
                if (newToken != null) {
                    Log.d(TAG, "Retrying GET after token refresh (previous 401)")
                    val retryRequest = Request.newBuilder()
                        .uri(resource)
                        .header(HTTPHeaderName.ACCEPT, if (RDFSource::class.java.isAssignableFrom(clazz)) HTTPAcceptType.JSON_LD else HTTPAcceptType.ANY)
                        .header(HTTPHeaderName.AUTHORIZATION, "${newToken.tokenType} ${newToken.accessToken}")
                        .GET()
                        .build()
                    response = client.send(retryRequest, Response.BodyHandlers.ofInputStream())
                }
            }

            // Log response details
            Log.d(TAG, "=== HTTP GET Response ===")
            Log.d(TAG, "Status Code: ${response.statusCode()}")
            Log.d(TAG, "Response Headers:")
            try {
                response.headers().firstValue(HTTPHeaderName.CONTENT_TYPE).ifPresent { 
                    Log.d(TAG, "  Content-Type: $it")
                }
                response.headers().firstValue("WWW-Authenticate").ifPresent { 
                    Log.d(TAG, "  WWW-Authenticate: $it")
                }
                response.headers().firstValue("Location").ifPresent { 
                    Log.d(TAG, "  Location: $it")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not log all response headers: ${e.message}")
            }
            val responseBody = response.body().toPlainString()
            if (!response.isSuccessful()) {
                Log.e(TAG, "Response Body (error): $responseBody")
            }

            return if (response.isSuccessful()) {
                SolidNetworkResponse.Success(constructObject(response, clazz))
            } else {
                SolidNetworkResponse.Error(response.statusCode(), responseBody)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception in read()", e)
            return SolidNetworkResponse.Exception(e)
        }
    }

    override suspend fun <T: Resource> create(
        resource: T
    ): SolidNetworkResponse<T> {

        val existingResource = read(resource.getIdentifier(), resource.javaClass)

        if(existingResource is SolidNetworkResponse.Success) {
            return SolidNetworkResponse.Error(409, "Resource already exists")
        } else if (existingResource is SolidNetworkResponse.Error) {
            return rawCreate(resource)
        } else {
            return SolidNetworkResponse.Error(500, "Unknown error")
        }
    }

    override suspend fun <T: Resource> update(
        newResource: T
    ): SolidNetworkResponse<T> {

        val existingResourceResponse = read(newResource.getIdentifier(), newResource.javaClass)

        when(existingResourceResponse) {
            is SolidNetworkResponse.Success -> {
                val deleteResponse = delete(existingResourceResponse.data)
                when(deleteResponse) {
                    is SolidNetworkResponse.Success -> {
                        return rawCreate(newResource)
                    }
                    is SolidNetworkResponse.Error -> {
                        return SolidNetworkResponse.Error(
                            deleteResponse.errorCode,
                            deleteResponse.errorMessage
                        )
                    }
                    is SolidNetworkResponse.Exception -> {
                        return SolidNetworkResponse.Exception(deleteResponse.exception)
                    }
                }
            }
            is SolidNetworkResponse.Error -> {
                return SolidNetworkResponse.Error(
                    existingResourceResponse.errorCode,
                    existingResourceResponse.errorMessage
                )
            }
            is SolidNetworkResponse.Exception -> {
                return SolidNetworkResponse.Exception(existingResourceResponse.exception)
            }
        }
    }

    override suspend fun <T: Resource> delete(
        resource: T,
    ): SolidNetworkResponse<T> {

        val existingResourceResponse = read(resource.getIdentifier(), resource.javaClass)

        when (existingResourceResponse) {
            is SolidNetworkResponse.Success -> {
                return rawDelete(resource)
            }
            else -> {
                return existingResourceResponse
            }
        }
    }

    override suspend fun deleteContainer(containerUri: URI): SolidNetworkResponse<Boolean> {
        if(containerUri.toString().endsWith("/")) {
            val containerRdf = read(containerUri, SolidContainer::class.java).handleResponse()
            containerRdf.getContained().forEach {
                if(it.types.contains(LDP.BasicContainer.toString())) {
                    deleteContainer(URI.create(it.identifier)).handleResponse()
                } else {
                    rawDelete(URI.create(it.identifier)).handleResponse()
                }
            }
            rawDelete(containerUri).handleResponse()
            return SolidNetworkResponse.Success(true)
        } else {
            return SolidNetworkResponse.Error(400, "Container URL must end with /")
        }
    }

    private suspend fun <T: Resource> rawCreate(
        resource: T
    ): SolidNetworkResponse<T> {
        try {
            val tokenResponse = handleTokenRefreshAndReturn()

            val type = if (SolidContainer::class.java.isAssignableFrom(resource.javaClass)) {
                "<${LDP.BasicContainer}>; rel=\"type\""
            } else if (RDFSource::class.java.isAssignableFrom(resource.javaClass)) {
                "<${LDP.RDFSource}>; rel=\"type\""
            } else {
                "<${LDP.NonRDFSource}>; rel=\"type\""
            }

            val request: Request = Request.newBuilder()
                .uri(resource.getIdentifier())
                .type(resource.getContentType())
                .header(HTTPHeaderName.LINK, type)
                .header(HTTPHeaderName.ACCEPT, resource.getContentType())
                .header(
                    HTTPHeaderName.AUTHORIZATION,
                    "${tokenResponse?.tokenType} ${tokenResponse?.accessToken}"
                )
                .PUT(Request.BodyPublishers.ofInputStream(resource.getEntity()))
                .build()

            // Log request details
            Log.d(TAG, "=== HTTP PUT Request (rawCreate) ===")
            Log.d(TAG, "URI: ${request.uri()}")
            Log.d(TAG, "Method: PUT")
            Log.d(TAG, "Resource Type: ${resource.javaClass.simpleName}")
            Log.d(TAG, "Is Container: ${SolidContainer::class.java.isAssignableFrom(resource.javaClass)}")
            Log.d(TAG, "Content-Type: ${resource.getContentType()}")
            Log.d(TAG, "Headers:")
            Log.d(TAG, "  Link: $type")
            Log.d(TAG, "  Accept: ${resource.getContentType()}")
            try {
                val authHeader = request.headers().firstValue(HTTPHeaderName.AUTHORIZATION).orElse("")
                Log.d(TAG, "  Authorization: ${authHeader.take(50)}...")
            } catch (e: Exception) {
                Log.d(TAG, "  Authorization: ${tokenResponse?.tokenType} ${tokenResponse?.idToken?.take(20)}...")
            }
            // Log body size if available
            try {
                val entityStream = resource.getEntity()
                val availableBytes = entityStream.available()
                Log.d(TAG, "Request Body Size: $availableBytes bytes")
            } catch (e: Exception) {
                Log.d(TAG, "Could not determine request body size: ${e.message}")
            }

            var response: Response<InputStream> = client.send(
                request,
                Response.BodyHandlers.ofInputStream()
            )

            // Retry once with refreshed token on 401
            if (response.statusCode() == HTTP_STATUS_UNAUTHORIZED) {
                val newToken = refreshTokenAndUpdateClientOnUnauthorized()
                if (newToken != null) {
                    Log.d(TAG, "Retrying PUT (rawCreate) after token refresh (previous 401)")
                    val retryRequest = Request.newBuilder()
                        .uri(resource.getIdentifier())
                        .type(resource.getContentType())
                        .header(HTTPHeaderName.LINK, type)
                        .header(HTTPHeaderName.ACCEPT, resource.getContentType())
                        .header(HTTPHeaderName.AUTHORIZATION, "${newToken.tokenType} ${newToken.accessToken}")
                        .PUT(Request.BodyPublishers.ofInputStream(resource.getEntity()))
                        .build()
                    response = client.send(retryRequest, Response.BodyHandlers.ofInputStream())
                }
            }

            // Log response details
            Log.d(TAG, "=== HTTP PUT Response (rawCreate) ===")
            Log.d(TAG, "Status Code: ${response.statusCode()}")
            Log.d(TAG, "Is Successful: ${response.isSuccessful()}")
            Log.d(TAG, "Response Headers:")
            try {
                response.headers().firstValue(HTTPHeaderName.CONTENT_TYPE).ifPresent { 
                    Log.d(TAG, "  Content-Type: $it")
                }
                response.headers().firstValue("WWW-Authenticate").ifPresent { 
                    Log.d(TAG, "  WWW-Authenticate: $it")
                }
                response.headers().firstValue("Location").ifPresent { 
                    Log.d(TAG, "  Location: $it")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not log all response headers: ${e.message}")
            }
            val responseBody = response.body().toPlainString()
            if (!response.isSuccessful()) {
                Log.e(TAG, "Response Body (error): $responseBody")
            } else {
                Log.d(TAG, "Response Body (success): ${responseBody.take(200)}...")
            }

            if (response.isSuccessful()) {
                return SolidNetworkResponse.Success(resource)
            }
            return SolidNetworkResponse.Error(
                response.statusCode(),
                responseBody
            )
        } catch (e: Exception) {
            Log.e(TAG, "Exception in rawCreate()", e)
            return SolidNetworkResponse.Exception(e)
        }
    }

    private suspend fun <T: Resource> rawDelete(
        resource: T
    ): SolidNetworkResponse<T> {
        try {
            var tokenResponse = handleTokenRefreshAndReturn()

            var request = Request.newBuilder()
                .uri(resource.getIdentifier())
                .header(
                    HTTPHeaderName.AUTHORIZATION,
                    "${tokenResponse?.tokenType} ${tokenResponse?.accessToken}"
                )
                .DELETE()
                .build()

            var response: Response<InputStream> = client.send(
                request,
                Response.BodyHandlers.ofInputStream()
            )

            if (response.statusCode() == HTTP_STATUS_UNAUTHORIZED) {
                val newToken = refreshTokenAndUpdateClientOnUnauthorized()
                if (newToken != null) {
                    Log.d(TAG, "Retrying DELETE (resource) after token refresh (previous 401)")
                    request = Request.newBuilder()
                        .uri(resource.getIdentifier())
                        .header(HTTPHeaderName.AUTHORIZATION, "${newToken.tokenType} ${newToken.accessToken}")
                        .DELETE()
                        .build()
                    response = client.send(request, Response.BodyHandlers.ofInputStream())
                }
            }

            if (response.isSuccessful()) {
                return SolidNetworkResponse.Success(resource)
            } else {
                return SolidNetworkResponse.Error(
                    response.statusCode(),
                    response.body().toPlainString()
                )
            }
        } catch (e: Exception) {
            return SolidNetworkResponse.Exception(e)
        }
    }

    private suspend fun rawDelete(
        uri: URI
    ): SolidNetworkResponse<Boolean> {
        try {
            var tokenResponse = handleTokenRefreshAndReturn()

            var request = Request.newBuilder()
                .uri(uri)
                .header(
                    HTTPHeaderName.AUTHORIZATION,
                    "${tokenResponse?.tokenType} ${tokenResponse?.accessToken}"
                )
                .DELETE()
                .build()

            var response: Response<InputStream> = client.send(
                request,
                Response.BodyHandlers.ofInputStream()
            )

            if (response.statusCode() == HTTP_STATUS_UNAUTHORIZED) {
                val newToken = refreshTokenAndUpdateClientOnUnauthorized()
                if (newToken != null) {
                    Log.d(TAG, "Retrying DELETE (uri) after token refresh (previous 401)")
                    request = Request.newBuilder()
                        .uri(uri)
                        .header(HTTPHeaderName.AUTHORIZATION, "${newToken.tokenType} ${newToken.accessToken}")
                        .DELETE()
                        .build()
                    response = client.send(request, Response.BodyHandlers.ofInputStream())
                }
            }

            if (response.isSuccessful()) {
                return SolidNetworkResponse.Success(true)
            } else {
                return SolidNetworkResponse.Error(
                    response.statusCode(),
                    response.body().toPlainString()
                )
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
        if (SolidContainer::class.java.isAssignableFrom(clazz)) {
            // Deserialize using RdfSerializer
            val dataSet = RdfSerializer.deserialize(string.byteInputStream(), type)
            // Try RdfMediaType constructor first, fallback to ApicatalogMediaType for compatibility
            val rdfMediaType = RdfMediaType.of(type)
            return try {
                clazz.getConstructor(URI::class.java, RdfMediaType::class.java, RdfDataset::class.java,
                    Headers::class.java)
                    .newInstance(response.uri(), rdfMediaType, dataSet, null)
            } catch (e: NoSuchMethodException) {
                // Fallback to old MediaType constructor for backward compatibility
                clazz.getConstructor(URI::class.java, ApicatalogMediaType::class.java, RdfDataset::class.java,
                    Headers::class.java)
                    .newInstance(response.uri(), ApicatalogMediaType.of(type), dataSet, null)
            }
        }
        else if (RDFSource::class.java.isAssignableFrom(clazz)) {
            // Deserialize using RdfSerializer
            val dataSet = RdfSerializer.deserialize(string.byteInputStream(), type)
            val rdfMediaType = RdfMediaType.of(type)
            // Try RdfMediaType constructor first, fallback to ApicatalogMediaType for compatibility
            return try {
                clazz.getConstructor(
                    URI::class.java,
                    RdfMediaType::class.java,
                    RdfDataset::class.java,
                    Headers::class.java
                ).newInstance(
                    response.uri(),
                    rdfMediaType,
                    dataSet,
                    null
                )
            } catch (e: NoSuchMethodException) {
                // Fallback to old MediaType constructor for backward compatibility
                clazz.getConstructor(
                    URI::class.java,
                    ApicatalogMediaType::class.java,
                    RdfDataset::class.java,
                    Headers::class.java
                ).newInstance(
                    response.uri(),
                    ApicatalogMediaType.of(type),
                    dataSet,
                    null
                )
            }
        } else {
            return clazz
                .getConstructor(URI::class.java, String::class.java, InputStream::class.java)
                .newInstance(response.uri(), type, string.byteInputStream())
        }
    }

    // Removed provideNormalizedDoc() - no longer needed as we use Jena for all format handling
}


