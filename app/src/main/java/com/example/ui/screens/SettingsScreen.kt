package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.BuildConfig
import com.example.data.cloud.GoogleSignInButton
import com.example.data.cloud.signOutGoogle
import com.example.data.local.IdeSettings
import com.example.security.EncryptedVault
import com.example.ui.components.NexaCard
import com.example.ui.components.NexaPrimaryButton
import com.example.ui.components.NexaSecondaryButton
import com.example.ui.components.NexaStatusPill
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldSuccess
import com.google.firebase.auth.FirebaseUser

@Composable
fun SettingsScreen(
    settings: IdeSettings,
    vault: EncryptedVault,
    currentUser: FirebaseUser?,
    onUpdateSettings: ((IdeSettings) -> IdeSettings) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var phpEndpoint by remember(settings.phpRemoteEndpoint) { mutableStateOf(settings.phpRemoteEndpoint) }
    var aiEndpoint by remember(settings.customAiEndpoint) { mutableStateOf(settings.customAiEndpoint) }
    var aiModel by remember(settings.customAiModel) { mutableStateOf(settings.customAiModel) }
    var cloudWorkerUrl by remember(settings.cloudBuildWorkerUrl) { mutableStateOf(settings.cloudBuildWorkerUrl) }

    var aiCustomKey by remember { mutableStateOf("") }
    var githubPat by remember { mutableStateOf("") }
    var phpRunnerToken by remember { mutableStateOf("") }
    var cloudBuildToken by remember { mutableStateOf("") }
    var vaultVersion by remember { mutableIntStateOf(0) }

    val configuredKeys = remember(vaultVersion) { vault.listConfiguredKeys() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Studio Settings & Vault", style = MaterialTheme.typography.headlineMedium)
        }

        // Theme & Editor Preferences
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("Appearance & Code Editor", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Obsidian Dark Theme", style = MaterialTheme.typography.bodyMedium)
                        Text("High-contrast obsidian palette (off = clean light studio)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.darkTheme,
                        onCheckedChange = { dark -> onUpdateSettings { it.copy(darkTheme = dark) } },
                        modifier = Modifier.testTag("settings_theme_toggle")
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Editor Font Size: ${settings.editorFontSize}sp", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onUpdateSettings { it.copy(editorFontSize = (it.editorFontSize - 1).coerceAtLeast(10)) } }) { Text("A-") }
                        TextButton(onClick = { onUpdateSettings { it.copy(editorFontSize = (it.editorFontSize + 1).coerceAtMost(24)) } }) { Text("A+") }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-Save Changes", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = settings.autoSave, onCheckedChange = { c -> onUpdateSettings { it.copy(autoSave = c) } })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-Refresh Live Preview", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = settings.autoRefreshPreview, onCheckedChange = { c -> onUpdateSettings { it.copy(autoRefreshPreview = c) } })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Show Hidden Files (.git, .env)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = settings.showHiddenFiles, onCheckedChange = { c -> onUpdateSettings { it.copy(showHiddenFiles = c) } })
                }
            }
        }

        // PHP 8.x Runtime Configuration
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("PHP 8.x Runtime Mode", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("HYBRID", "LOCAL_FIRST", "REMOTE_ONLY").forEach { mode ->
                        FilterChip(
                            selected = settings.phpMode == mode,
                            onClick = { onUpdateSettings { it.copy(phpMode = mode) } },
                            label = { Text(mode) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = phpEndpoint,
                    onValueChange = { phpEndpoint = it },
                    label = { Text("Isolated Remote PHP 8.x Runner URL (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                NexaSecondaryButton(
                    text = "Save PHP Endpoint",
                    icon = Icons.Default.Save,
                    onClick = {
                        onUpdateSettings { it.copy(phpRemoteEndpoint = phpEndpoint.trim()) }
                        onShowMessage("Saved PHP runtime configuration")
                    }
                )
            }
        }

        // AI Assistant & Cloud Build Endpoints
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("AI Engine & Build Worker", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("FIREBASE_GEMINI", "CUSTOM_OPENAI", "DISABLED").forEach { mode ->
                        FilterChip(
                            selected = settings.aiProviderMode == mode,
                            onClick = { onUpdateSettings { it.copy(aiProviderMode = mode) } },
                            label = { Text(mode) }
                        )
                    }
                }
                if (settings.aiProviderMode == "CUSTOM_OPENAI") {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = aiEndpoint, onValueChange = { aiEndpoint = it }, label = { Text("OpenAI-Compatible Endpoint") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = aiModel, onValueChange = { aiModel = it }, label = { Text("Model ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = cloudWorkerUrl,
                    onValueChange = { cloudWorkerUrl = it },
                    label = { Text("Module 23 Cloud Build Worker HTTPS URL (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                NexaSecondaryButton(
                    text = "Save Endpoints",
                    icon = Icons.Default.Save,
                    onClick = {
                        onUpdateSettings {
                            it.copy(
                                customAiEndpoint = aiEndpoint.trim(),
                                customAiModel = aiModel.trim(),
                                cloudBuildWorkerUrl = cloudWorkerUrl.trim()
                            )
                        }
                        onShowMessage("Saved AI & Cloud Build Worker endpoints")
                    }
                )
            }
        }

        // Android Keystore AES-256-GCM Encrypted Vault
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = EmeraldSuccess)
                    Text("Encrypted Keystore Vault (AES-256-GCM)", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Secrets are hardware-backed via AndroidKeyStore and never stored in plaintext.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))

                VaultSecretRow(
                    label = "Custom AI API Key",
                    isConfigured = configuredKeys.contains(EncryptedVault.KEY_AI_CUSTOM_API_KEY),
                    value = aiCustomKey,
                    onValueChange = { aiCustomKey = it },
                    onSave = {
                        vault.putSecret(EncryptedVault.KEY_AI_CUSTOM_API_KEY, aiCustomKey)
                        aiCustomKey = ""
                        vaultVersion++
                        onShowMessage("Updated Custom AI API Key in Vault")
                    },
                    onClear = {
                        vault.removeSecret(EncryptedVault.KEY_AI_CUSTOM_API_KEY)
                        vaultVersion++
                        onShowMessage("Cleared Custom AI API Key")
                    }
                )

                VaultSecretRow(
                    label = "GitHub Personal Access Token",
                    isConfigured = configuredKeys.contains(EncryptedVault.KEY_GITHUB_PAT),
                    value = githubPat,
                    onValueChange = { githubPat = it },
                    onSave = {
                        vault.putSecret(EncryptedVault.KEY_GITHUB_PAT, githubPat)
                        githubPat = ""
                        vaultVersion++
                        onShowMessage("Updated GitHub PAT in Vault")
                    },
                    onClear = {
                        vault.removeSecret(EncryptedVault.KEY_GITHUB_PAT)
                        vaultVersion++
                        onShowMessage("Cleared GitHub PAT")
                    }
                )

                VaultSecretRow(
                    label = "Remote PHP Runner Token",
                    isConfigured = configuredKeys.contains(EncryptedVault.KEY_PHP_RUNNER_TOKEN),
                    value = phpRunnerToken,
                    onValueChange = { phpRunnerToken = it },
                    onSave = {
                        vault.putSecret(EncryptedVault.KEY_PHP_RUNNER_TOKEN, phpRunnerToken)
                        phpRunnerToken = ""
                        vaultVersion++
                        onShowMessage("Updated PHP Runner Token in Vault")
                    },
                    onClear = {
                        vault.removeSecret(EncryptedVault.KEY_PHP_RUNNER_TOKEN)
                        vaultVersion++
                        onShowMessage("Cleared PHP Runner Token")
                    }
                )

                VaultSecretRow(
                    label = "Cloud Build Worker Token",
                    isConfigured = configuredKeys.contains(EncryptedVault.KEY_CLOUD_BUILD_TOKEN),
                    value = cloudBuildToken,
                    onValueChange = { cloudBuildToken = it },
                    onSave = {
                        vault.putSecret(EncryptedVault.KEY_CLOUD_BUILD_TOKEN, cloudBuildToken)
                        cloudBuildToken = ""
                        vaultVersion++
                        onShowMessage("Updated Cloud Build Token in Vault")
                    },
                    onClear = {
                        vault.removeSecret(EncryptedVault.KEY_CLOUD_BUILD_TOKEN)
                        vaultVersion++
                        onShowMessage("Cleared Cloud Build Token")
                    }
                )
            }
        }

        // Google Account & Firestore Cloud Sync
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("Cloud Sync Account (Firebase Auth)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                if (currentUser != null) {
                    Text(
                        "Signed in as ${currentUser.displayName ?: currentUser.email ?: currentUser.uid}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    NexaSecondaryButton(
                        text = "Sign Out",
                        icon = Icons.Default.Logout,
                        onClick = {
                            signOutGoogle(credentialManager, scope) {
                                onShowMessage("Signed out of Cloud Sync")
                            }
                        },
                        modifier = Modifier.testTag("settings_sign_out_button")
                    )
                } else {
                    Text(
                        "Local IDE works 100% offline. Sign in with Google to enable Firestore project & build metadata sync.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    GoogleSignInButton(
                        onAuthSuccess = { onShowMessage("Signed in to Nexa Cloud Sync") },
                        onAuthError = { msg -> onShowMessage(msg) }
                    )
                }
            }
        }

        // System Diagnostics
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("Device & Security Diagnostics", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodySmall)
                Text("ABIs: ${Build.SUPPORTED_ABIS.joinToString()}", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    NexaStatusPill(label = "Camera-Free Preview", color = EmeraldSuccess)
                    NexaStatusPill(label = "SAF Scoped Storage", color = CyanInfo)
                    NexaStatusPill(label = "App Check Active", color = EmeraldSuccess)
                }
            }
        }
    }
}

@Composable
private fun VaultSecretRow(
    label: String,
    isConfigured: Boolean,
    value: String,
    onValueChange: (String) -> Unit,
    onSave: () -> Unit,
    onClear: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            NexaStatusPill(
                label = if (isConfigured) "Configured" else "Not Set",
                color = if (isConfigured) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = { Text("Enter secret...") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            NexaPrimaryButton(text = "Save", onClick = onSave, enabled = value.isNotBlank())
            if (isConfigured) {
                TextButton(onClick = onClear) { Text("Clear") }
            }
        }
    }
}
