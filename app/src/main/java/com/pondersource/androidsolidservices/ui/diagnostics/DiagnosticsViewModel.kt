package com.pondersource.androidsolidservices.ui.diagnostics

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.pondersource.androidsolidservices.base.BaseViewModel
import com.pondersource.androidsolidservices.diagnostics.ServiceDiagnostics
import com.pondersource.androidsolidservices.diagnostics.ServiceDiagnosticsResult
import com.pondersource.androidsolidservices.diagnostics.ServiceStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    private val serviceDiagnostics: ServiceDiagnostics
) : BaseViewModel() {

    val diagnostics = mutableStateOf<ServiceDiagnosticsResult?>(null)

    val isRefreshing = mutableStateOf(false)

    val testResult = mutableStateOf<String?>(null)

    init {
        refreshDiagnostics()
    }

    fun refreshDiagnostics() {
        viewModelScope.launch {
            isRefreshing.value = true
            try {
                diagnostics.value = serviceDiagnostics.getServiceDiagnostics()
            } catch (e: Exception) {
                testResult.value = "Error refreshing diagnostics: ${e.message}"
            } finally {
                isRefreshing.value = false
            }
        }
    }

    fun testAuthenticatorService() {
        viewModelScope.launch {
            testResult.value = "Testing Authenticator Service..."
            try {
                val status = serviceDiagnostics.checkAuthenticatorServiceStatus()
                testResult.value = buildString {
                    appendLine("Authenticator Service Test Results:")
                    appendLine("Service Name: ${status.serviceName}")
                    appendLine("Is Running: ${status.isRunning}")
                    appendLine("Can Bind: ${status.canBind}")
                    appendLine("User Logged In: ${status.isUserLoggedIn}")
                    appendLine("Bound Clients: ${status.boundClientCount}")
                    if (status.bindError != null) {
                        appendLine("Bind Error: ${status.bindError}")
                    }
                }
            } catch (e: Exception) {
                testResult.value = "Test failed: ${e.message}"
            }
        }
    }

    fun testResourceService() {
        viewModelScope.launch {
            testResult.value = "Testing Resource Service..."
            try {
                val status = serviceDiagnostics.checkResourceServiceStatus()
                testResult.value = buildString {
                    appendLine("Resource Service Test Results:")
                    appendLine("Service Name: ${status.serviceName}")
                    appendLine("Is Running: ${status.isRunning}")
                    appendLine("Can Bind: ${status.canBind}")
                    appendLine("User Logged In: ${status.isUserLoggedIn}")
                    appendLine("Bound Clients: ${status.boundClientCount}")
                    if (status.bindError != null) {
                        appendLine("Bind Error: ${status.bindError}")
                    }
                }
            } catch (e: Exception) {
                testResult.value = "Test failed: ${e.message}"
            }
        }
    }

    fun clearTestResult() {
        testResult.value = null
    }
}

