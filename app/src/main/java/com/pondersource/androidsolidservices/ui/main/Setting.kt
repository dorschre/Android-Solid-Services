package com.pondersource.androidsolidservices.ui.main

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.pondersource.androidsolidservices.R
import com.pondersource.androidsolidservices.ui.navigation.Diagnostics
import com.pondersource.androidsolidservices.ui.navigation.Login
import com.pondersource.androidsolidservices.utils.BatteryOptimizationHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Setting(
    navController: NavController,
    viewModel : SettingViewModel
) {

    LaunchedEffect(viewModel.logoutResult.value) {
        if (viewModel.logoutResult.value == true) {
            navController.navigate(Login) {
                popUpTo(navController.graph.id) {
                    inclusive = true
                }
            }
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.setting),
                    )
                }
            )
        }
    ) { paddingValues ->
        Column (
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.CenterHorizontally,
        ){
            Button(
                onClick = {
                    viewModel.logout()
                }
            ) {
                Text(
                    text = stringResource(R.string.logout),
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Button(
                onClick = {
                    navController.navigate(Diagnostics)
                }
            ) {
                Text("Service Diagnostics")
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Battery Optimization Section
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && BatteryOptimizationHelper.isBatteryOptimizationAvailable()) {
                BatteryOptimizationCard(viewModel = viewModel)
            }
        }
    }
}

@Composable
fun BatteryOptimizationCard(viewModel: SettingViewModel) {
    val isIgnored = viewModel.isBatteryOptimizationIgnored.value
    
    LaunchedEffect(Unit) {
        viewModel.checkBatteryOptimizationStatus()
    }
    
    Card(
        modifier = Modifier.padding(horizontal = 16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.battery_optimization_title),
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium
            )
            
            Text(
                text = stringResource(R.string.battery_optimization_explanation),
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Start
            )
            
            when (isIgnored) {
                true -> {
                    Text(
                        text = stringResource(R.string.battery_optimization_status_ignored),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = androidx.compose.ui.graphics.Color(0xFF4CAF50) // Green
                    )
                }
                false -> {
                    Text(
                        text = stringResource(R.string.battery_optimization_status_optimized),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = androidx.compose.ui.graphics.Color(0xFFFF9800) // Orange
                    )
                    Button(
                        onClick = {
                            viewModel.requestBatteryOptimizationExemption()
                        }
                    ) {
                        Text(stringResource(R.string.battery_optimization_request))
                    }
                }
                null -> {
                    // Loading state
                    Text(
                        text = "Checking battery optimization status...",
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Button(
                onClick = {
                    viewModel.openBatteryOptimizationSettings()
                }
            ) {
                Text(stringResource(R.string.battery_optimization_open_settings))
            }
        }
    }
}