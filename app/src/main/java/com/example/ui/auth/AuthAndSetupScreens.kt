package com.example.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Login
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.AuthManager
import com.example.model.AppLanguage
import com.example.ui.components.KhataCard
import com.example.ui.components.KhataErrorBanner
import com.example.ui.components.khataTextFieldColors

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Silent auto sign-in check on startup
    LaunchedEffect(Unit) {
        AuthManager.attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = { /* stay on AuthScreen with visible button */ },
            scope = scope
        )
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_mungfali_khata_icon_1796145684708),
                contentDescription = "Mungfali Khata logo",
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(22.dp))
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = "Mungfali Khata",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "मूंगफली खरीद, पैकिंग, बिक्री व सीज़न रिपोर्ट",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(32.dp))

            Button(
                onClick = {
                    errorMessage = null
                    isLoading = true
                    AuthManager.onGoogleSignInClicked(
                        context = context,
                        credentialManager = credentialManager,
                        onAuthSuccess = {
                            isLoading = false
                            onAuthSuccess()
                        },
                        onAuthError = { msg ->
                            isLoading = false
                            errorMessage = msg
                        },
                        scope = scope,
                        onAuthCancelled = {
                            isLoading = false
                        }
                    )
                },
                enabled = !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .height(56.dp)
                    .testTag("google_sign_in_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Default.Login, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text("Sign in with Google", style = MaterialTheme.typography.titleMedium)
                }
            }

            if (errorMessage != null) {
                Spacer(Modifier.height(16.dp))
                KhataErrorBanner(
                    title = "Sign-In Failed",
                    messages = listOf(errorMessage!!),
                    modifier = Modifier.widthIn(max = 420.dp)
                )
            }
        }
    }
}

@Composable
fun BusinessOnboardingScreen(
    isBusy: Boolean,
    statusMessage: String?,
    onCreateBusiness: (
        businessName: String,
        ownerName: String,
        phone: String,
        address: String,
        language: AppLanguage,
        ownerPin: String
    ) -> Unit,
    onJoinWithPairingCode: (String) -> Unit,
    onSignOutClick: () -> Unit
) {
    var mode by remember { mutableStateOf(0) } // 0 = Create Business, 1 = Join Device
    var businessName by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var ownerPin by remember { mutableStateOf("") }
    var language by remember { mutableStateOf(AppLanguage.EN) }
    var pairingCode by remember { mutableStateOf("") }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(modifier = Modifier.widthIn(max = 520.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Setup Your Khata",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    TextButton(onClick = onSignOutClick) { Text("Sign Out") }
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilterChip(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        leadingIcon = { Icon(Icons.Default.Business, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        label = { Text("New Business") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        leadingIcon = { Icon(Icons.Default.Devices, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        label = { Text("Join Phone") },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(16.dp))

                if (statusMessage != null) {
                    KhataCard(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        borderColor = MaterialTheme.colorScheme.primary
                    ) {
                        Text(statusMessage, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.height(14.dp))
                }

                if (mode == 0) {
                    KhataCard {
                        OutlinedTextField(
                            value = businessName,
                            onValueChange = { businessName = it },
                            label = { Text("Business Name *") },
                            placeholder = { Text("e.g. Sharma Mungfali Bhandar") },
                            singleLine = true,
                            colors = khataTextFieldColors(),
                            modifier = Modifier.fillMaxWidth().testTag("setup_business_name")
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = ownerName,
                            onValueChange = { ownerName = it },
                            label = { Text("Owner Name *") },
                            placeholder = { Text("e.g. Ramesh Ji") },
                            singleLine = true,
                            colors = khataTextFieldColors(),
                            modifier = Modifier.fillMaxWidth().testTag("setup_owner_name")
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = { Text("Phone Number (optional)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            colors = khataTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            label = { Text("Address / Mandi (optional)") },
                            singleLine = true,
                            colors = khataTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = ownerPin,
                            onValueChange = { ownerPin = it.filter { c -> c.isDigit() }.take(4) },
                            label = { Text("4-Digit Owner PIN (optional)") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            colors = khataTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(14.dp))
                        Text("Language / भाषा", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilterChip(
                                selected = language == AppLanguage.EN,
                                onClick = { language = AppLanguage.EN },
                                label = { Text("English") }
                            )
                            FilterChip(
                                selected = language == AppLanguage.HI,
                                onClick = { language = AppLanguage.HI },
                                label = { Text("हिन्दी (Hindi)") }
                            )
                        }
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = {
                                onCreateBusiness(businessName, ownerName, phone, address, language, ownerPin)
                            },
                            enabled = !isBusy && businessName.isNotBlank() && ownerName.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("create_business_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isBusy) CircularProgressIndicator(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary)
                            else Text("Start Business Khata", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                } else {
                    KhataCard {
                        Text("Pair with Existing Business", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Ask the business owner to open Settings → Devices and generate a pairing code.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        OutlinedTextField(
                            value = pairingCode,
                            onValueChange = { pairingCode = it.uppercase().take(12) },
                            label = { Text("One-Time Pairing Code") },
                            placeholder = { Text("e.g. MK7A92BC") },
                            singleLine = true,
                            colors = khataTextFieldColors(),
                            modifier = Modifier.fillMaxWidth().testTag("pairing_code_input")
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { onJoinWithPairingCode(pairingCode) },
                            enabled = !isBusy && pairingCode.trim().length >= 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("join_business_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isBusy) CircularProgressIndicator(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary)
                            else Text("Request Access", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }
}
