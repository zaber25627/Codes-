package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.IdeSettings
import com.example.data.local.ProjectEntity
import com.example.ui.components.NexaCard
import com.example.ui.components.NexaEmptyState
import com.example.ui.components.NexaPrimaryButton
import com.example.ui.components.NexaSecondaryButton
import com.example.ui.components.NexaStatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldSuccess
import com.example.viewmodel.ToolsAndBuilderViewModel

@Composable
fun AppBuilderScreen(
    activeProject: ProjectEntity?,
    settings: IdeSettings,
    toolsViewModel: ToolsAndBuilderViewModel,
    modifier: Modifier = Modifier
) {
    val compatReport by toolsViewModel.compatibilityReport.collectAsStateWithLifecycle()
    val aiCompatReport by toolsViewModel.aiCompatibilityReport.collectAsStateWithLifecycle()
    val buildConfig by toolsViewModel.buildConfig.collectAsStateWithLifecycle()
    val qaReport by toolsViewModel.qaReport.collectAsStateWithLifecycle()
    val signingKeys by toolsViewModel.signingKeys.collectAsStateWithLifecycle()
    val buildRecords by toolsViewModel.buildRecords.collectAsStateWithLifecycle()
    val cloudBuildStatus by toolsViewModel.cloudBuildStatus.collectAsStateWithLifecycle()
    val builderMsg by toolsViewModel.builderMessage.collectAsStateWithLifecycle()

    var showGenerateKeyDialog by remember { mutableStateOf(false) }
    var pendingImportKeyUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val exportGradleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null && activeProject != null) {
            toolsViewModel.generateGradleSourceBundle(activeProject, uri)
        }
    }

    val importKeystoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        pendingImportKeyUri = uri
    }

    LaunchedEffect(activeProject?.id) {
        if (activeProject != null && compatReport == null) {
            toolsViewModel.analyzeProjectForAndroid(activeProject)
        }
    }

    if (activeProject == null) {
        NexaEmptyState(
            icon = Icons.Default.Android,
            title = "No Project Selected",
            subtitle = "Open or create a web project to package it for Android.",
            modifier = modifier
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        builderMsg?.let { msg ->
            item {
                NexaCard(modifier = Modifier.fillMaxWidth(), highlighted = true) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { toolsViewModel.clearBuilderMessage() }) { Text("Dismiss") }
                    }
                }
            }
        }

        // Step 1: Project Compatibility Analyzer
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("1. Compatibility Analyzer", style = MaterialTheme.typography.titleMedium)
                    NexaSecondaryButton(
                        text = "Analyze",
                        icon = Icons.Default.Analytics,
                        onClick = { toolsViewModel.analyzeProjectForAndroid(activeProject) },
                        modifier = Modifier.testTag("builder_analyze_button")
                    )
                }
                compatReport?.let { rep ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Files: ${rep.totalFiles} (HTML ${rep.htmlCount}, CSS ${rep.cssCount}, JS ${rep.jsCount}, PHP ${rep.phpCount})",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        NexaStatusPill(label = "Mode: ${rep.recommendedMode}", color = CyanInfo)
                        if (rep.requiresPhpBackend) NexaStatusPill(label = "PHP Backend Needed", color = AmberWarning)
                        if (rep.requiresDatabase) NexaStatusPill(label = "Database Detected", color = EmeraldSuccess)
                    }
                    if (rep.warnings.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        rep.warnings.forEach { w ->
                            Text("• $w", style = MaterialTheme.typography.bodySmall, color = AmberWarning)
                        }
                    }
                }
                aiCompatReport?.let { aiRep ->
                    Spacer(Modifier.height(8.dp))
                    NexaStatusPill(label = "Gemini AI Insight: ${aiRep.detectedStack}", color = EmeraldSuccess)
                    Spacer(Modifier.height(4.dp))
                    Text(aiRep.readinessSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Step 2: Build Mode & App Identity
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("2. Build Mode & Packaging Config", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("Packaging Mode", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("WEBVIEW", "HYBRID", "NATIVE_COMPOSE", "CUSTOM").forEach { mode ->
                        FilterChip(
                            selected = buildConfig.buildMode == mode,
                            onClick = { toolsViewModel.updateBuildConfig { it.copy(buildMode = mode) } },
                            label = { Text(mode) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Target Artifact", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("RELEASE_APK", "DEBUG_APK", "AAB", "GRADLE_SOURCE").forEach { target ->
                        FilterChip(
                            selected = buildConfig.artifactType == target,
                            onClick = { toolsViewModel.updateBuildConfig { it.copy(artifactType = target) } },
                            label = { Text(target) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = buildConfig.appName,
                    onValueChange = { v -> toolsViewModel.updateBuildConfig { it.copy(appName = v.take(30)) } },
                    label = { Text("App Name (${buildConfig.appName.length}/30)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("builder_app_name")
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = buildConfig.packageId,
                    onValueChange = { v -> toolsViewModel.updateBuildConfig { it.copy(packageId = v.lowercase().trim()) } },
                    label = { Text("Application ID (e.g. com.studio.myapp)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("builder_package_id")
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = buildConfig.versionCode.toString(),
                        onValueChange = { v -> toolsViewModel.updateBuildConfig { it.copy(versionCode = v.toIntOrNull() ?: 1) } },
                        label = { Text("Version Code") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = buildConfig.versionName,
                        onValueChange = { v -> toolsViewModel.updateBuildConfig { it.copy(versionName = v) } },
                        label = { Text("Version Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (compatReport?.requiresPhpBackend == true || buildConfig.buildMode == "HYBRID") {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = buildConfig.phpRemoteBackendUrl,
                        onValueChange = { v -> toolsViewModel.updateBuildConfig { it.copy(phpRemoteBackendUrl = v.trim()) } },
                        label = { Text("Production Remote PHP Backend HTTPS URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Fullscreen Immersive Mode", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = buildConfig.fullscreen, onCheckedChange = { c -> toolsViewModel.updateBuildConfig { it.copy(fullscreen = c) } })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Offline Asset Cache", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = buildConfig.offlineCache, onCheckedChange = { c -> toolsViewModel.updateBuildConfig { it.copy(offlineCache = c) } })
                }
            }
        }

        // Step 3: Signing Key Manager
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("3. Release Keystore & Signing", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (buildConfig.signingKeyAlias.isNotBlank()) "Selected Alias: ${buildConfig.signingKeyAlias} (${buildConfig.keystoreFileName})"
                    else "No release signing key selected yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (buildConfig.signingKeyAlias.isNotBlank()) EmeraldSuccess else AmberWarning
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NexaPrimaryButton(
                        text = "Create Keystore",
                        icon = Icons.Default.Key,
                        onClick = { showGenerateKeyDialog = true },
                        modifier = Modifier.weight(1f).testTag("builder_create_keystore")
                    )
                    NexaSecondaryButton(
                        text = "Import .p12/.jks",
                        icon = Icons.Default.UploadFile,
                        onClick = { importKeystoreLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (signingKeys.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    signingKeys.forEach { ks ->
                        FilterChip(
                            selected = buildConfig.signingKeyAlias == ks.alias,
                            onClick = {
                                toolsViewModel.updateBuildConfig {
                                    it.copy(signingKeyAlias = ks.alias, keystoreFileName = ks.keystorePath.substringAfterLast('/'))
                                }
                            },
                            label = { Text("${ks.alias} (${ks.storeType}) · ${ks.sha256Fingerprint.take(14)}...") }
                        )
                    }
                }
            }
        }

        // Step 4: QA & Policy Readiness Checklist
        qaReport?.let { qa ->
            item {
                NexaCard(modifier = Modifier.fillMaxWidth(), highlighted = qa.overallReady) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("4. Pre-Build QA & Play Compliance", style = MaterialTheme.typography.titleMedium)
                        NexaStatusPill(
                            label = if (qa.overallReady) "Ready" else "Action Needed",
                            color = if (qa.overallReady) EmeraldSuccess else AmberWarning
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    qa.checks.forEach { chk ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                            Icon(
                                if (chk.passed) Icons.Default.CheckCircle else Icons.Default.Warning,
                                contentDescription = null,
                                tint = if (chk.passed) EmeraldSuccess else AmberWarning,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(chk.title, style = MaterialTheme.typography.labelLarge)
                                Text(chk.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // Step 5: Export Gradle Workspace / Dispatch Cloud Build
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("5. Generate Android Project or Dispatch Build", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Exports a real Kotlin/Gradle Android Studio workspace. Configure an HTTPS Cloud Build Worker in Settings to compile signed APKs/AABs remotely.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                NexaPrimaryButton(
                    text = "Export Gradle Project (.zip)",
                    icon = Icons.Default.FolderZip,
                    onClick = { exportGradleLauncher.launch("${buildConfig.packageId}_android.zip") },
                    modifier = Modifier.fillMaxWidth().testTag("builder_export_gradle")
                )
                Spacer(Modifier.height(8.dp))
                NexaSecondaryButton(
                    text = if (settings.cloudBuildWorkerUrl.isBlank()) "Cloud Build Worker (Configure URL in Settings)" else "Trigger Cloud APK/AAB Build",
                    icon = Icons.Default.CloudUpload,
                    onClick = { toolsViewModel.triggerCloudBuildWorker(activeProject) },
                    modifier = Modifier.fillMaxWidth().testTag("builder_cloud_build")
                )
                cloudBuildStatus?.let { st ->
                    Spacer(Modifier.height(8.dp))
                    Text("Job ${st.jobId}: ${st.status}", style = MaterialTheme.typography.labelMedium, color = CyanInfo)
                    if (st.logs.isNotBlank()) {
                        Text(st.logs.take(500), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                    }
                }
            }
        }

        if (buildRecords.isNotEmpty()) {
            item { Text("Recent Build History (${buildRecords.size})", style = MaterialTheme.typography.titleMedium) }
            items(buildRecords.take(8), key = { it.id }) { rec ->
                NexaCard(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${rec.appName} (${rec.packageId})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        NexaStatusPill(
                            label = rec.status,
                            color = if (rec.status == "SUCCEEDED") EmeraldSuccess else AmberWarning
                        )
                    }
                    Text("${rec.artifactType} · ${rec.buildMode} · v${rec.versionName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (rec.logSummary.isNotBlank()) {
                        Text(rec.logSummary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showGenerateKeyDialog) {
        var alias by remember { mutableStateOf("nexa_release") }
        var storePass by remember { mutableStateOf("") }
        var keyPass by remember { mutableStateOf("") }
        var cn by remember { mutableStateOf("Nexa Developer") }
        var org by remember { mutableStateOf("Nexa Code Studio") }
        AlertDialog(
            onDismissRequest = { showGenerateKeyDialog = false },
            title = { Text("Generate PKCS12 Signing Keystore") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = alias, onValueChange = { alias = it }, label = { Text("Key Alias") }, singleLine = true)
                    OutlinedTextField(value = storePass, onValueChange = { storePass = it }, label = { Text("Keystore Password (min 6 chars)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    OutlinedTextField(value = keyPass, onValueChange = { keyPass = it }, label = { Text("Key Password (min 6 chars)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    OutlinedTextField(value = cn, onValueChange = { cn = it }, label = { Text("Common Name (CN)") }, singleLine = true)
                    OutlinedTextField(value = org, onValueChange = { org = it }, label = { Text("Organization (O)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    toolsViewModel.generateSigningKey(alias, storePass, keyPass.ifBlank { storePass }, cn, org)
                    showGenerateKeyDialog = false
                }) { Text("Generate") }
            },
            dismissButton = { TextButton(onClick = { showGenerateKeyDialog = false }) { Text("Cancel") } }
        )
    }

    pendingImportKeyUri?.let { uri ->
        var pass by remember { mutableStateOf("") }
        var alias by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingImportKeyUri = null },
            title = { Text("Unlock Imported Keystore") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = pass, onValueChange = { pass = it }, label = { Text("Keystore Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    OutlinedTextField(value = alias, onValueChange = { alias = it }, label = { Text("Alias (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    toolsViewModel.importSigningKey(uri, pass, alias.ifBlank { null })
                    pendingImportKeyUri = null
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { pendingImportKeyUri = null }) { Text("Cancel") } }
        )
    }
}
