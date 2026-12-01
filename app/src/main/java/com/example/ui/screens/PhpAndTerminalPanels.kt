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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.IdeSettings
import com.example.data.local.ProjectEntity
import com.example.runtime.PhpEngineState
import com.example.ui.components.NexaCard
import com.example.ui.components.NexaEmptyState
import com.example.ui.components.NexaPrimaryButton
import com.example.ui.components.NexaSecondaryButton
import com.example.ui.components.NexaStatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldSuccess
import com.example.viewmodel.IdeMainViewModel
import com.example.viewmodel.ToolsAndBuilderViewModel
import java.io.File

@Composable
fun PhpServerToolPanel(
    activeProject: ProjectEntity?,
    settings: IdeSettings,
    phpState: PhpEngineState,
    ideViewModel: IdeMainViewModel,
    toolsViewModel: ToolsAndBuilderViewModel,
    modifier: Modifier = Modifier
) {
    val logs by ideViewModel.phpLogs.collectAsStateWithLifecycle()
    val abis = remember { Build.SUPPORTED_ABIS.joinToString(", ") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("PHP 8.x Execution Engine", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Device ABIs: $abis · Mode: ${settings.phpMode}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                val (label, col) = when (phpState) {
                    is PhpEngineState.RunningLocal -> "Running Local PHP ${phpState.phpVersion} on :${phpState.port} (${phpState.abi})" to EmeraldSuccess
                    is PhpEngineState.ConnectedRemote -> "Connected Remote PHP ${phpState.phpVersion} (${phpState.endpoint})" to CyanInfo
                    is PhpEngineState.NotConfigured -> "Not Configured: ${phpState.reason}" to AmberWarning
                    is PhpEngineState.Error -> "Error: ${phpState.message}" to CrimsonDanger
                    PhpEngineState.Stopped -> "Server Stopped" to MaterialTheme.colorScheme.onSurfaceVariant
                }
                NexaStatusPill(label = label, color = col)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NexaPrimaryButton(
                        text = "Start / Probe PHP",
                        icon = Icons.Default.PlayArrow,
                        onClick = { ideViewModel.startPhpServerForActiveProject() },
                        enabled = activeProject != null,
                        modifier = Modifier.weight(1f).testTag("php_start_button")
                    )
                    NexaSecondaryButton(
                        text = "Stop",
                        icon = Icons.Default.Stop,
                        onClick = { ideViewModel.stopPhpServer() },
                        modifier = Modifier.weight(1f).testTag("php_stop_button")
                    )
                }
            }
        }

        if (activeProject != null) {
            item {
                NexaCard(modifier = Modifier.fillMaxWidth()) {
                    Text("PHP CLI Quick Actions", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NexaSecondaryButton(
                            text = "php -v",
                            icon = Icons.Default.Code,
                            onClick = { toolsViewModel.runTerminalCommand(File(activeProject.rootPath), "php -v") }
                        )
                        NexaSecondaryButton(
                            text = "Lint Entry",
                            icon = Icons.Default.Code,
                            onClick = { toolsViewModel.runTerminalCommand(File(activeProject.rootPath), "php -l ${activeProject.entryFile}") }
                        )
                        NexaSecondaryButton(
                            text = "Run Preview",
                            icon = Icons.Default.PlayArrow,
                            onClick = { ideViewModel.refreshPreview() }
                        )
                    }
                    if (settings.phpRemoteEndpoint.isBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "No remote PHP runner endpoint is configured. Add a bundled ARM64 PHP binary (libphp.so) or set an HTTPS PHP Runner URL in Settings for full PHP 8 execution.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWarning
                        )
                    }
                }
            }
        }

        item {
            Text("PHP Server & Execution Logs", style = MaterialTheme.typography.titleMedium)
        }
        if (logs.isEmpty()) {
            item {
                NexaCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No PHP runtime logs recorded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(logs.reversed()) { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    color = CyanInfo,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun TerminalToolPanel(
    activeProject: ProjectEntity?,
    toolsViewModel: ToolsAndBuilderViewModel,
    modifier: Modifier = Modifier
) {
    val activeSession by toolsViewModel.activeTerminalSession.collectAsStateWithLifecycle()
    val logs by toolsViewModel.terminalLogs.collectAsStateWithLifecycle()
    var commandText by remember { mutableStateOf("") }

    if (activeProject == null) {
        NexaEmptyState(
            icon = Icons.Default.Code,
            title = "No Active Workspace",
            subtitle = "Open or create a project before using the workspace terminal.",
            modifier = modifier
        )
        return
    }
    val projectDir = remember(activeProject.rootPath) { File(activeProject.rootPath) }

    Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("session_1" to "Tab 1", "session_2" to "Tab 2").forEach { (id, label) ->
                FilterChip(
                    selected = activeSession == id,
                    onClick = { toolsViewModel.switchTerminalSession(id) },
                    label = { Text(label) }
                )
            }
            listOf("help", "ls", "php -v", "git status", "html-check ${activeProject.entryFile}", "clear").forEach { quick ->
                TextButton(onClick = { toolsViewModel.runTerminalCommand(projectDir, quick) }) {
                    Text(quick, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        NexaCard(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (logs.isEmpty()) {
                Text(
                    "Nexa Restricted Workspace Shell (${activeProject.name})\nType 'help' for supported PHP, Git, JSON & HTML commands.",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(logs, key = { it.id }) { entry ->
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "$ ${entry.command}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = EmeraldSuccess
                                )
                                Text(
                                    "exit ${entry.exitCode}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (entry.exitCode == 0) MaterialTheme.colorScheme.onSurfaceVariant else CrimsonDanger
                                )
                            }
                            Text(
                                entry.outputPreview,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = commandText,
                onValueChange = { commandText = it },
                label = { Text("Command (e.g. ls, php -v, git status)") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("terminal_command_input")
            )
            NexaPrimaryButton(
                text = "Run",
                icon = Icons.Default.Send,
                onClick = {
                    toolsViewModel.runTerminalCommand(projectDir, commandText)
                    commandText = ""
                },
                modifier = Modifier.testTag("terminal_run_button")
            )
        }
    }
}

@Composable
fun DeploymentToolPanel(
    activeProject: ProjectEntity?,
    toolsViewModel: ToolsAndBuilderViewModel,
    modifier: Modifier = Modifier
) {
    val deployResult by toolsViewModel.deploymentResult.collectAsStateWithLifecycle()
    var ftpHost by remember { mutableStateOf("") }
    var ftpPort by remember { mutableStateOf("21") }
    var ftpUser by remember { mutableStateOf("") }
    var ftpPass by remember { mutableStateOf("") }
    var ftpDir by remember { mutableStateOf("/public_html") }
    var useFtps by remember { mutableStateOf(false) }

    var webhookUrl by remember { mutableStateOf("") }
    var webhookToken by remember { mutableStateOf("") }

    if (activeProject == null) {
        NexaEmptyState(
            icon = Icons.Default.CloudUpload,
            title = "No Active Project",
            subtitle = "Select a project first to deploy files.",
            modifier = modifier
        )
        return
    }
    val projectDir = remember(activeProject.rootPath) { File(activeProject.rootPath) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("FTP / FTPS Hosting Deployment", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = ftpHost, onValueChange = { ftpHost = it }, label = { Text("FTP Host") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = ftpPort, onValueChange = { ftpPort = it }, label = { Text("Port") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = ftpDir, onValueChange = { ftpDir = it }, label = { Text("Remote Dir") }, singleLine = true, modifier = Modifier.weight(2f))
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = ftpUser, onValueChange = { ftpUser = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = ftpPass,
                    onValueChange = { ftpPass = it },
                    label = { Text("Password (stored in Keystore Vault)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Use Explicit FTPS (TLS)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = useFtps, onCheckedChange = { useFtps = it })
                }
                Spacer(Modifier.height(10.dp))
                NexaPrimaryButton(
                    text = "Deploy via FTP/FTPS",
                    icon = Icons.Default.CloudUpload,
                    onClick = {
                        toolsViewModel.deployViaFtp(
                            projectDir = projectDir,
                            host = ftpHost,
                            port = ftpPort.toIntOrNull() ?: 21,
                            username = ftpUser,
                            password = ftpPass,
                            remoteDir = ftpDir,
                            useFtps = useFtps
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("deploy_ftp_button")
                )
            }
        }

        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("HTTPS Hosting Webhook (ZIP Upload)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = webhookUrl, onValueChange = { webhookUrl = it }, label = { Text("Deploy Webhook URL (https://...)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = webhookToken,
                    onValueChange = { webhookToken = it },
                    label = { Text("Optional Bearer Token") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                NexaSecondaryButton(
                    text = "Upload Bundle ZIP",
                    icon = Icons.Default.CloudUpload,
                    onClick = { toolsViewModel.deployViaHostingWebhook(projectDir, webhookUrl, webhookToken.ifBlank { null }) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        deployResult?.let { res ->
            item {
                NexaCard(modifier = Modifier.fillMaxWidth(), highlighted = res.succeeded) {
                    NexaStatusPill(
                        label = if (res.succeeded) "Deployed (${res.uploadedFiles} items)" else "Deployment Failed",
                        color = if (res.succeeded) EmeraldSuccess else CrimsonDanger
                    )
                    Spacer(Modifier.height(8.dp))
                    res.logs.forEach { line ->
                        Text(line, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace))
                    }
                }
            }
        }
    }
}
