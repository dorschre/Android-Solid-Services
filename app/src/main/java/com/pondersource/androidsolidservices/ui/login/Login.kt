package com.pondersource.androidsolidservices.ui.login

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Arrangement
import com.pondersource.androidsolidservices.R
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.pondersource.androidsolidservices.ui.navigation.MainPage
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationResponse

@Composable
fun Login(
    navController: NavHostController,
    viewModel: LoginViewModel,
) {

    val doAuthenticationInBrowser = rememberLauncherForActivityResult(object : ActivityResultContract<Intent, Intent?>() {
        override fun createIntent(context: Context, input: Intent): Intent {
            return input
        }

        override fun parseResult(resultCode: Int, intent: Intent?): Intent? {
            return intent
        }

    }) { intent: Intent? ->
        if (intent != null) {
            val resp: AuthorizationResponse? = AuthorizationResponse.fromIntent(intent)
            val ex: AuthorizationException? = AuthorizationException.fromIntent(intent)
            viewModel.submitAuthorizationResponse(resp, ex)
        }
    }

    LaunchedEffect(viewModel.loginBrowserIntent.value) {
        if (viewModel.loginBrowserIntent.value != null) {
            doAuthenticationInBrowser.launch(viewModel.loginBrowserIntent.value!!)
        }
    }

    LaunchedEffect(viewModel.loginResult.value) {
        if(viewModel.loginResult.value == true) {
            navController.navigate(MainPage) {
                popUpTo(navController.graph.id) {
                    inclusive = true
                }
            }
        }
    }

    var webIdInput by remember { mutableStateOf("") }
    var oidcIssuerInput by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (viewModel.loginLoading.value == false) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (viewModel.loginBrowserIntentErrorMessage.value != null) {
                    Text(
                        text = viewModel.loginBrowserIntentErrorMessage.value!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                    )
                }

                Button(
                    onClick = {
                        viewModel.loginWithInruptCom()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = stringResource(R.string.login_with_inrupt))
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Button(
                    onClick = {
                        viewModel.loginWithSolidcommunity()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = stringResource(R.string.login_with_solidcommunity))
                }
                
                Spacer(modifier = Modifier.height(32.dp))
                
                OutlinedTextField(
                    value = webIdInput,
                    onValueChange = { webIdInput = it },
                    label = { Text(stringResource(R.string.webid_input_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Button(
                    onClick = {
                        if (webIdInput.isNotBlank()) {
                            viewModel.loginWithWebId(webIdInput.trim())
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = webIdInput.isNotBlank()
                ) {
                    Text(text = stringResource(R.string.login))
                }

                Spacer(modifier = Modifier.height(24.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "or",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = oidcIssuerInput,
                    onValueChange = { oidcIssuerInput = it },
                    label = { Text(stringResource(R.string.oidc_issuer_input_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = {
                        if (oidcIssuerInput.isNotBlank()) {
                            viewModel.loginWithCustomOidcIssuer(oidcIssuerInput.trim())
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = oidcIssuerInput.isNotBlank()
                ) {
                    Text(text = stringResource(R.string.login_with_custom_idp))
                }
            }
        } else if (viewModel.loginLoading.value == true) {
            CircularProgressIndicator()
        }
    }
}