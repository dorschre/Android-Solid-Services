package com.pondersource.androidsolidservices.ui.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.pondersource.androidsolidservices.ui.navigation.MainPage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    navController: NavController,
    viewModel: DiagnosticsViewModel = hiltViewModel()
) {
    val diagnostics = viewModel.diagnostics.value
    val isRefreshing = viewModel.isRefreshing.value
    val testResult = viewModel.testResult.value

    LaunchedEffect(Unit) {
        // Auto-refresh every 2 seconds
        while (true) {
            delay(2000)
            viewModel.refreshDiagnostics()
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text("Service Diagnostics")
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { viewModel.refreshDiagnostics() },
                    modifier = Modifier.weight(1f),
                    enabled = !viewModel.isRefreshing.value
                ) {
                    if (viewModel.isRefreshing.value) {
                        CircularProgressIndicator(
                            modifier = Modifier.height(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("Refresh")
                    }
                }
                Button(
                    onClick = { navController.navigateUp() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Back")
                }
            }

            diagnostics?.let { diag ->
                ServiceStatusCard(
                    title = "Authenticator Service",
                    status = diag.authenticatorService,
                    onTest = { viewModel.testAuthenticatorService() }
                )

                ServiceStatusCard(
                    title = "Resource Service",
                    status = diag.resourceService,
                    onTest = { viewModel.testResourceService() }
                )
            } ?: run {
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Loading diagnostics...",
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            if (testResult != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "Test Result",
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Text(text = testResult ?: "")
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { viewModel.clearTestResult() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }

            val lastUpdatedText = diagnostics?.let {
                val formatter = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                "Last updated: ${formatter.format(java.util.Date(it.timestamp))}"
            } ?: "Last updated: Never"
            Text(
                text = lastUpdatedText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ServiceStatusCard(
    title: String,
    status: com.pondersource.androidsolidservices.diagnostics.ServiceStatus,
    onTest: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            StatusRow("Service Name", status.serviceName)
            StatusRow("Is Running", status.isRunning.toString())
            StatusRow("Can Bind", status.canBind.toString())
            StatusRow("User Logged In", status.isUserLoggedIn.toString())
            StatusRow("Bound Clients", status.boundClientCount.toString())
            
            if (status.boundClients.isNotEmpty()) {
                Text(
                    text = "Bound Client Packages:",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold
                )
                status.boundClients.forEach { client ->
                    Text(
                        text = "  • $client",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (status.bindError != null) {
                Text(
                    text = "Error: ${status.bindError}",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onTest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Test Service")
            }
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

