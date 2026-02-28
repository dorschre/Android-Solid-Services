package com.pondersource.androidsolidservices.ui.startup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import com.pondersource.androidsolidservices.R
import com.pondersource.androidsolidservices.ui.navigation.Login
import com.pondersource.androidsolidservices.ui.navigation.MainPage

@Composable
fun Startup(
    navController: NavHostController,
    viewModel: StartupViewModel
) {
    val overlayGranted = viewModel.overlayPermissionGranted.value
    var overlayResolved by rememberSaveable { mutableStateOf(false) }

    // Re-check overlay permission whenever the app is resumed (e.g. after returning from system settings)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.checkOverlayPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Navigate once the overlay is either granted or explicitly skipped by the user
    LaunchedEffect(overlayGranted, overlayResolved) {
        if (overlayGranted || overlayResolved) {
            if (viewModel.isLoggedIn()) {
                navController.navigate(MainPage) {
                    popUpTo(navController.graph.id) { inclusive = true }
                }
            } else {
                navController.navigate(Login) {
                    popUpTo(navController.graph.id) { inclusive = true }
                }
            }
        }
    }

    if (!overlayGranted && !overlayResolved) {
        OverlayPermissionPrompt(
            onGrant = { viewModel.openOverlaySettings() },
            onSkip = { overlayResolved = true }
        )
    } else {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(text = stringResource(R.string.splash_loading))
            CircularProgressIndicator(
                modifier = Modifier
                    .padding(24.dp)
                    .size(32.dp)
            )
        }
    }
}

@Composable
private fun OverlayPermissionPrompt(
    onGrant: () -> Unit,
    onSkip: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Card(
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.overlay_permission_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.overlay_permission_explanation),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Start,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(onClick = onGrant) {
                    Text(text = stringResource(R.string.overlay_permission_grant))
                }
                OutlinedButton(onClick = onSkip) {
                    Text(text = stringResource(R.string.overlay_permission_skip))
                }
            }
        }
    }
}
