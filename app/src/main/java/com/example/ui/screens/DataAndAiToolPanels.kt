package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.IdeSettings
import com.example.data.local.ProjectEntity
import com.example.tools.DesignStudioGenerators
import com.example.ui.components.NexaCard
import com.example.ui.components.NexaEmptyState
import com.example.ui.components.NexaPrimaryButton
import com.example.ui.components.NexaSecondaryButton
import com.example.ui.components.NexaStatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldSuccess
import com.example.viewmodel.AiUiState
import com.example.viewmodel.IdeMainViewModel
import com.example.viewmodel.ToolsAndBuilderViewModel
import java.io.File

@Composable
fun DatabaseStudioPanel(
    activeProject: ProjectEntity?,
    toolsViewModel: ToolsAndBuilderViewModel,
    modifier: Modifier = Modifier
) {
    val connections by toolsViewModel.dbConnections.collectAsStateWithLifecycle()
    val selectedConn by toolsViewModel.selectedDbConnection.collectAsStateWithLifecycle()
    val schemas by toolsViewModel.sqlSchemas.collectAsStateWithLifecycle()
    val sqlResult by toolsViewModel.sqlResult.collectAsStateWithLifecycle()
    val sqlError by toolsViewModel.sqlError.collectAsStateWithLifecycle()
    val sqlDump by toolsViewModel.sqlDumpPreview.collectAsStateWithLifecycle()

    var sqlQuery by remember {
        mutableStateOf("CREATE TABLE IF NOT EXISTS notes (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, created_at TEXT);\nSELECT name, type FROM sqlite_master WHERE type='table';")
    }
    var showAddRemoteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(activeProject?.id) {
        activeProject?.let { toolsViewModel.ensureProjectSqliteConnection(it) }
    }

    if (activeProject == null) {
        NexaEmptyState(icon = Icons.Default.Storage, title = "No Project", subtitle = "Open a project to inspect SQLite or remote SQL databases.", modifier = modifier)
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                connections.forEach { conn ->
                    FilterChip(
                        selected = selectedConn?.id == conn.id,
                        onClick = { toolsViewModel.selectDatabaseConnection(conn) },
                        label = { Text("${conn.name} (${conn.engine})") }
                    )
                }
                NexaSecondaryButton(text = "Add Remote SQL", icon = Icons.Default.Add, onClick = { showAddRemoteDialog = true })
            }
        }

        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("SQL Query Editor", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = sqlQuery,
                    onValueChange = { sqlQuery = it },
                    label = { Text("SQL Statement") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().testTag("sql_query_input")
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NexaPrimaryButton(
                        text = "Execute SQL",
                        icon = Icons.Default.PlayArrow,
                        onClick = { toolsViewModel.runSqlQuery(sqlQuery) },
                        modifier = Modifier.weight(1f).testTag("sql_run_button")
                    )
                    if (selectedConn?.engine == "SQLITE") {
                        NexaSecondaryButton(
                            text = "Export SQL",
                            icon = Icons.Default.Download,
                            onClick = { toolsViewModel.exportSqliteDump() },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        sqlError?.let { err ->
            item {
                NexaCard(modifier = Modifier.fillMaxWidth()) {
                    Text("SQL Error: $err", style = MaterialTheme.typography.bodySmall, color = CrimsonDanger)
                }
            }
        }

        sqlResult?.let { res ->
            item {
                NexaCard(modifier = Modifier.fillMaxWidth(), highlighted = true) {
                    Text("${res.message} · ${res.durationMs}ms", style = MaterialTheme.typography.labelMedium, color = EmeraldSuccess)
                    if (res.columns.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            Text(
                                res.columns.joinToString(" | "),
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                                color = CyanInfo
                            )
                            res.rows.take(50).forEach { row ->
                                Text(
                                    row.joinToString(" | "),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Tables & Schema (${schemas.size})", style = MaterialTheme.typography.titleMedium)
        }
        items(schemas, key = { it.name }) { tbl ->
            NexaCard(
                onClick = { sqlQuery = "SELECT * FROM \"${tbl.name}\" LIMIT 50;" },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tbl.name, style = MaterialTheme.typography.titleMedium)
                    NexaStatusPill(label = "${tbl.rowCount} rows", color = EmeraldSuccess)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    tbl.columns.joinToString { "${it.name}:${it.type}${if (it.isPrimaryKey) " PK" else ""}" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        sqlDump?.let { dump ->
            item {
                NexaCard(modifier = Modifier.fillMaxWidth()) {
                    Text("SQLite SQL Dump Preview", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(dump.take(1500), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                }
            }
        }
    }

    if (showAddRemoteDialog) {
        var name by remember { mutableStateOf("") }
        var engine by remember { mutableStateOf("MYSQL") }
        var host by remember { mutableStateOf("") }
        var port by remember { mutableStateOf("3306") }
        var dbName by remember { mutableStateOf("") }
        var user by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        var bridgeUrl by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddRemoteDialog = false },
            title = { Text("Add Remote Database Bridge") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("MYSQL", "MARIADB", "POSTGRES").forEach { e ->
                            FilterChip(selected = engine == e, onClick = {
                                engine = e
                                port = if (e == "POSTGRES") "5432" else "3306"
                            }, label = { Text(e) })
                        }
                    }
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Connection Name") }, singleLine = true)
                    OutlinedTextField(value = bridgeUrl, onValueChange = { bridgeUrl = it }, label = { Text("HTTPS SQL Bridge URL") }, singleLine = true)
                    OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("DB Host") }, singleLine = true)
                    OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("Port") }, singleLine = true)
                    OutlinedTextField(value = dbName, onValueChange = { dbName = it }, label = { Text("Database Name") }, singleLine = true)
                    OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("Username") }, singleLine = true)
                    OutlinedTextField(value = pass, onValueChange = { pass = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    toolsViewModel.addRemoteDatabaseConnection(
                        projectId = activeProject.id,
                        name = name,
                        engine = engine,
                        host = host,
                        port = port.toIntOrNull() ?: 3306,
                        dbName = dbName,
                        username = user,
                        password = pass,
                        bridgeUrl = bridgeUrl
                    )
                    showAddRemoteDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddRemoteDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun GitHubToolPanel(
    activeProject: ProjectEntity?,
    toolsViewModel: ToolsAndBuilderViewModel,
    ideViewModel: IdeMainViewModel,
    modifier: Modifier = Modifier
) {
    val summary by toolsViewModel.gitSummary.collectAsStateWithLifecycle()
    val diffText by toolsViewModel.gitDiffOutput.collectAsStateWithLifecycle()
    val ghRepos by toolsViewModel.githubRepos.collectAsStateWithLifecycle()
    val gitMsg by toolsViewModel.gitStatusMessage.collectAsStateWithLifecycle()
    val activeTabPath by ideViewModel.activeTabPath.collectAsStateWithLifecycle()

    var commitMessage by remember { mutableStateOf("") }
    var newBranch by remember { mutableStateOf("") }
    var ownerRepo by remember { mutableStateOf("") }
    var targetBranch by remember { mutableStateOf("main") }

    if (activeProject == null) {
        NexaEmptyState(icon = Icons.Default.Code, title = "No Project", subtitle = "Open a project to manage Git commits & GitHub sync.", modifier = modifier)
        return
    }
    val projectDir = remember(activeProject.rootPath) { File(activeProject.rootPath) }
    LaunchedEffect(activeProject.rootPath) { toolsViewModel.refreshGitStatus(projectDir) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        gitMsg?.let { msg ->
            item {
                NexaStatusPill(label = msg, color = CyanInfo)
            }
        }

        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                val st = summary
                if (st == null || !st.initialized) {
                    Text("Local Git Repository Not Initialized", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    NexaPrimaryButton(
                        text = "Initialize .git Repository",
                        icon = Icons.Default.Add,
                        onClick = { toolsViewModel.initGit(projectDir) },
                        modifier = Modifier.fillMaxWidth().testTag("git_init_button")
                    )
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Branch: ${st.currentBranch}", style = MaterialTheme.typography.titleMedium)
                        NexaStatusPill(label = "${st.statuses.size} changes", color = if (st.statuses.isEmpty()) EmeraldSuccess else AmberWarning)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        st.branches.forEach { b ->
                            FilterChip(selected = b == st.currentBranch, onClick = { toolsViewModel.checkoutBranch(projectDir, b) }, label = { Text(b) })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = newBranch, onValueChange = { newBranch = it }, label = { Text("New branch") }, singleLine = true, modifier = Modifier.weight(1f))
                        NexaSecondaryButton(text = "Branch", onClick = {
                            if (newBranch.isNotBlank()) {
                                toolsViewModel.createAndCheckoutBranch(projectDir, newBranch.trim())
                                newBranch = ""
                            }
                        })
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = commitMessage, onValueChange = { commitMessage = it }, label = { Text("Commit message") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("git_commit_input"))
                    Spacer(Modifier.height(8.dp))
                    NexaPrimaryButton(
                        text = "Commit All Changes",
                        icon = Icons.Default.Check,
                        onClick = {
                            toolsViewModel.commitGit(projectDir, commitMessage.ifBlank { "Update workspace" })
                            commitMessage = ""
                        },
                        modifier = Modifier.fillMaxWidth().testTag("git_commit_button")
                    )
                }
            }
        }

        val changed = summary?.statuses.orEmpty()
        if (changed.isNotEmpty()) {
            item { Text("Changed Files (Tap for Diff)", style = MaterialTheme.typography.titleMedium) }
            items(changed) { item ->
                NexaCard(onClick = { toolsViewModel.loadDiff(projectDir, item.path) }, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(item.path, style = MaterialTheme.typography.bodyMedium)
                        NexaStatusPill(label = item.state, color = AmberWarning)
                    }
                }
            }
        }

        if (diffText.isNotBlank()) {
            item {
                NexaCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Diff Output", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(diffText.take(2000), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                }
            }
        }

        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("GitHub Cloud Integration", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Configure GitHub Personal Access Token in Settings > Encrypted Vault.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = ownerRepo, onValueChange = { ownerRepo = it }, label = { Text("owner/repo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = targetBranch, onValueChange = { targetBranch = it }, label = { Text("Branch") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NexaSecondaryButton(text = "My Repos", icon = Icons.Default.Refresh, onClick = { toolsViewModel.loadGitHubRepos() }, modifier = Modifier.weight(1f))
                    NexaSecondaryButton(text = "Clone", icon = Icons.Default.CloudDownload, onClick = {
                        if (ownerRepo.isNotBlank()) toolsViewModel.cloneGitHubIntoProject(ownerRepo.trim(), targetBranch.trim(), projectDir)
                    }, modifier = Modifier.weight(1f))
                    NexaPrimaryButton(text = "Push File", icon = Icons.Default.CloudUpload, onClick = {
                        val rel = activeTabPath ?: activeProject.entryFile
                        if (ownerRepo.isNotBlank()) toolsViewModel.pushFileToGitHub(ownerRepo.trim(), targetBranch.trim(), rel, projectDir)
                    }, modifier = Modifier.weight(1f))
                }
                if (ghRepos.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    ghRepos.take(6).forEach { repo ->
                        TextButton(onClick = {
                            ownerRepo = repo.fullName
                            targetBranch = repo.defaultBranch
                        }) {
                            Text("${repo.fullName} (${repo.defaultBranch})")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AiAssistantPanel(
    activeProject: ProjectEntity?,
    settings: IdeSettings,
    ideViewModel: IdeMainViewModel,
    toolsViewModel: ToolsAndBuilderViewModel,
    onJumpToEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val aiState by toolsViewModel.aiUiState.collectAsStateWithLifecycle()
    val activeTabPath by ideViewModel.activeTabPath.collectAsStateWithLifecycle()
    val activeCode by ideViewModel.activeFileContent.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var prompt by remember { mutableStateOf("") }

    val contextText = remember(activeProject?.name, activeTabPath, activeCode) {
        "Project: ${activeProject?.name ?: "None"} (${activeProject?.frameworkType ?: ""})\nActive File: ${activeTabPath ?: "None"}\n```\n${activeCode.take(3500)}\n```"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("AI Engineering Assistant", style = MaterialTheme.typography.titleMedium)
                    NexaStatusPill(label = settings.aiProviderMode, color = CyanInfo)
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "Explain this file" to "Explain what ${activeTabPath ?: "this project"} does and highlight potential bugs.",
                        "Refactor & Optimize" to "Refactor and improve ${activeTabPath ?: "the code"} with clean structure and responsiveness.",
                        "Generate PHP API" to "Write a clean PHP 8 JSON REST endpoint with input validation and PDO SQLite handling.",
                        "Security Audit" to "Audit this code for XSS, SQL injection, CSRF, and path traversal risks."
                    ).forEach { (chipLabel, fullPrompt) ->
                        FilterChip(
                            selected = false,
                            onClick = { toolsViewModel.askAi(fullPrompt, contextText) },
                            label = { Text(chipLabel) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Ask Gemini or custom AI to write, debug, or convert code...") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("ai_prompt_input")
                )
                Spacer(Modifier.height(8.dp))
                NexaPrimaryButton(
                    text = "Run AI Assistant",
                    icon = Icons.Default.AutoAwesome,
                    isLoading = aiState is AiUiState.Loading || aiState is AiUiState.Streaming,
                    onClick = { if (prompt.isNotBlank()) toolsViewModel.askAi(prompt, contextText) },
                    modifier = Modifier.fillMaxWidth().testTag("ai_send_button")
                )
            }
        }

        when (val st = aiState) {
            is AiUiState.Error -> item {
                NexaCard(modifier = Modifier.fillMaxWidth()) {
                    Text("AI Notice: ${st.message}", style = MaterialTheme.typography.bodySmall, color = CrimsonDanger)
                }
            }
            is AiUiState.Streaming, is AiUiState.Success -> {
                val output = if (st is AiUiState.Streaming) st.text else (st as AiUiState.Success).text
                item {
                    NexaCard(modifier = Modifier.fillMaxWidth(), highlighted = st is AiUiState.Success) {
                        Text(output, style = MaterialTheme.typography.bodySmall)
                        if (st is AiUiState.Success) {
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NexaSecondaryButton(
                                    text = "Copy",
                                    icon = Icons.Default.ContentCopy,
                                    onClick = {
                                        clipboard.setText(AnnotatedString(output))
                                        ideViewModel.showToast("Copied AI response")
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                val extractedCode = remember(output) {
                                    Regex("```[a-zA-Z]*\\n([\\s\\S]*?)```").find(output)?.groupValues?.get(1)?.trim() ?: output
                                }
                                if (activeTabPath != null) {
                                    NexaPrimaryButton(
                                        text = "Apply to File",
                                        icon = Icons.Default.Code,
                                        onClick = {
                                            ideViewModel.onEditorContentChanged(activeTabPath!!, extractedCode)
                                            ideViewModel.saveActiveFile()
                                            onJumpToEditor()
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> Unit
        }
    }
}

@Composable
fun DesignStudioPanel(
    activeProject: ProjectEntity?,
    ideViewModel: IdeMainViewModel,
    onJumpToEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeTabPath by ideViewModel.activeTabPath.collectAsStateWithLifecycle()
    val activeContent by ideViewModel.activeFileContent.collectAsStateWithLifecycle()
    var gradStart by remember { mutableStateOf("#FF7A18") }
    var gradEnd by remember { mutableStateOf("#10151D") }
    var radiusPx by remember { mutableStateOf("12") }

    if (activeProject == null) {
        NexaEmptyState(icon = Icons.Default.Code, title = "No Project", subtitle = "Open a workspace to insert UI blocks & CSS.", modifier = modifier)
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Prebuilt UI Sections (Insert into Active File)", style = MaterialTheme.typography.titleMedium)
        }
        items(DesignStudioGenerators.blockPresets, key = { it.id }) { block ->
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(block.title, style = MaterialTheme.typography.titleMedium)
                    NexaStatusPill(label = block.category, color = CyanInfo)
                }
                Spacer(Modifier.height(6.dp))
                Text(block.htmlSnippet, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                NexaPrimaryButton(
                    text = "Insert HTML + CSS",
                    icon = Icons.Default.Add,
                    onClick = {
                        val target = activeTabPath ?: activeProject.entryFile
                        val appended = activeContent + "\n<style>\n${block.cssSnippet}\n</style>\n${block.htmlSnippet}\n"
                        ideViewModel.openFileInEditor(target)
                        ideViewModel.onEditorContentChanged(target, appended)
                        ideViewModel.saveActiveFile()
                        onJumpToEditor()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Text("CSS Gradient & Button Generator", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = gradStart, onValueChange = { gradStart = it }, label = { Text("Start Hex") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = gradEnd, onValueChange = { gradEnd = it }, label = { Text("End Hex") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = radiusPx, onValueChange = { radiusPx = it }, label = { Text("Radius px") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                val generated = remember(gradStart, gradEnd, radiusPx) {
                    DesignStudioGenerators.generateGradientCss(gradStart, gradEnd, 135) + "\n" +
                        DesignStudioGenerators.generateButtonCss(gradStart, "#080B10", radiusPx.toIntOrNull() ?: 12) + "\n" +
                        DesignStudioGenerators.generateKeyframesCss("nxFadeUp", 320)
                }
                Text(generated, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = EmeraldSuccess)
                Spacer(Modifier.height(8.dp))
                NexaSecondaryButton(
                    text = "Append to styles.css",
                    icon = Icons.Default.Code,
                    onClick = {
                        ideViewModel.createNewFile("styles.css", generated)
                        ideViewModel.showToast("Generated styles.css snippet")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
