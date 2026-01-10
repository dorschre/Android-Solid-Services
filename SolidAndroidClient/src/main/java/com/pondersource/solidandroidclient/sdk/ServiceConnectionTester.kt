package com.pondersource.solidandroidclient.sdk

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

data class ConnectionTestResult(
    val serviceName: String,
    val canBind: Boolean,
    val isConnected: Boolean,
    val connectionState: Boolean,
    val error: String? = null,
    val details: Map<String, Any> = emptyMap()
)

data class ConnectionDiagnostics(
    val authenticatorService: ConnectionTestResult,
    val resourceService: ConnectionTestResult,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Utility class for client apps to test their service connections.
 * This helps debug connection issues in client applications.
 */
class ServiceConnectionTester(private val context: Context) {

    companion object {
        private const val TAG = "ServiceConnectionTester"
        private const val CONNECTION_TIMEOUT_MS = 5000L
    }

    /**
     * Test the authenticator service connection
     */
    fun testAuthenticatorConnection(): ConnectionTestResult {
        Log.d(TAG, "Testing authenticator service connection")
        return try {
            val signInClient = Solid.getSignInClient(context)
            
            // Check connection state
            val connectionState = runBlocking {
                withTimeoutOrNull(CONNECTION_TIMEOUT_MS) {
                    signInClient.authServiceConnectionState().first { it == true }
                } ?: signInClient.authServiceConnectionState().first()
            }
            
            // Try to get account (this will throw if not connected/authorized)
            val canGetAccount = try {
                val account = signInClient.getAccount()
                account != null
            } catch (e: Exception) {
                false
            }
            
            ConnectionTestResult(
                serviceName = "ASSAuthenticatorService",
                canBind = true, // If we got here, binding worked
                isConnected = connectionState,
                connectionState = connectionState,
                error = if (!connectionState) "Service not connected after timeout" else null,
                details = mapOf(
                    "canGetAccount" to canGetAccount,
                    "connectionTimeout" to CONNECTION_TIMEOUT_MS
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error testing authenticator connection", e)
            ConnectionTestResult(
                serviceName = "ASSAuthenticatorService",
                canBind = false,
                isConnected = false,
                connectionState = false,
                error = "Exception: ${e.message}",
                details = mapOf("exceptionType" to e.javaClass.simpleName)
            )
        }
    }

    /**
     * Test the resource service connection
     */
    fun testResourceConnection(): ConnectionTestResult {
        Log.d(TAG, "Testing resource service connection")
        return try {
            val resourceClient = Solid.getResourceClient(context)
            
            // Check connection state
            val connectionState = runBlocking {
                withTimeoutOrNull(CONNECTION_TIMEOUT_MS) {
                    resourceClient.resourceServiceConnectionState().first { it == true }
                } ?: resourceClient.resourceServiceConnectionState().first()
            }
            
            ConnectionTestResult(
                serviceName = "ASSResourceService",
                canBind = true, // If we got here, binding worked
                isConnected = connectionState,
                connectionState = connectionState,
                error = if (!connectionState) "Service not connected after timeout" else null,
                details = mapOf(
                    "connectionTimeout" to CONNECTION_TIMEOUT_MS
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error testing resource connection", e)
            ConnectionTestResult(
                serviceName = "ASSResourceService",
                canBind = false,
                isConnected = false,
                connectionState = false,
                error = "Exception: ${e.message}",
                details = mapOf("exceptionType" to e.javaClass.simpleName)
            )
        }
    }

    /**
     * Get comprehensive connection diagnostics
     */
    fun getConnectionDiagnostics(): ConnectionDiagnostics {
        Log.d(TAG, "Getting connection diagnostics")
        val authResult = testAuthenticatorConnection()
        val resourceResult = testResourceConnection()
        
        return ConnectionDiagnostics(
            authenticatorService = authResult,
            resourceService = resourceResult
        )
    }

    /**
     * Get a human-readable diagnostic report
     */
    fun getDiagnosticReport(): String {
        val diagnostics = getConnectionDiagnostics()
        return buildString {
            appendLine("=== Service Connection Diagnostics ===")
            appendLine("Timestamp: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(diagnostics.timestamp))}")
            appendLine()
            
            appendLine("Authenticator Service:")
            appendLine("  Service Name: ${diagnostics.authenticatorService.serviceName}")
            appendLine("  Can Bind: ${diagnostics.authenticatorService.canBind}")
            appendLine("  Is Connected: ${diagnostics.authenticatorService.isConnected}")
            appendLine("  Connection State: ${diagnostics.authenticatorService.connectionState}")
            diagnostics.authenticatorService.error?.let {
                appendLine("  Error: $it")
            }
            diagnostics.authenticatorService.details.forEach { (key, value) ->
                appendLine("  $key: $value")
            }
            appendLine()
            
            appendLine("Resource Service:")
            appendLine("  Service Name: ${diagnostics.resourceService.serviceName}")
            appendLine("  Can Bind: ${diagnostics.resourceService.canBind}")
            appendLine("  Is Connected: ${diagnostics.resourceService.isConnected}")
            appendLine("  Connection State: ${diagnostics.resourceService.connectionState}")
            diagnostics.resourceService.error?.let {
                appendLine("  Error: $it")
            }
            diagnostics.resourceService.details.forEach { (key, value) ->
                appendLine("  $key: $value")
            }
        }
    }
}


