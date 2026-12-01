package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.builder.AppBuildConfig
import com.example.builder.CloudBuildJobResponse
import com.example.builder.CompatibilityReport
import com.example.builder.ReleaseReadinessReport
import com.example.data.local.BuildRecordEntity
import com.example.data.local.DatabaseConnectionEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.QueryHistoryEntity
import com.example.data.local.SigningKeyEntity
import com.example.data.local.TerminalHistoryEntity
import com.example.security.EncryptedVault
import com.example.tools.AiCompatibilityReport
import com.example.tools.AiProviderMode
import com.example.tools.DeploymentResult
import com.example.tools.GitHubRepoSummary
import com.example.tools.GitRepoSummary
import com.example.tools.SqlExecutionResult
import com.example.tools.SqlTableSchema
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.UUID

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String) : AiUiState
    data class Success(val text: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

class ToolsAndBuilderViewModel(
    private val container: NexaStudioContainer
) : ViewModel() {

    private val dbDao = container.database.databaseConnectionDao()
    private val terminalDao = container.database.terminalHistoryDao()
    private val builderDao = container.database.appBuilderDao()

    // Database Studio state
    val dbConnections: StateFlow<List<DatabaseConnectionEntity>> = dbDao.observeConnections()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedDbConnection = MutableStateFlow<DatabaseConnectionEntity?>(null)
    val selectedDbConnection: StateFlow<DatabaseConnectionEntity?> = _selectedDbConnection.asStateFlow()

    private val _sqlSchemas = MutableStateFlow<List<SqlTableSchema>>(emptyList())
    val sqlSchemas: StateFlow<List<SqlTableSchema>> = _sqlSchemas.asStateFlow()

    private val _sqlResult = MutableStateFlow<SqlExecutionResult?>(null)
    val sqlResult: StateFlow<SqlExecutionResult?> = _sqlResult.asStateFlow()

    private val _sqlError = MutableStateFlow<String?>(null)
    val sqlError: StateFlow<String?> = _sqlError.asStateFlow()

    private val _sqlDumpPreview = MutableStateFlow<String?>(null)
    val sqlDumpPreview: StateFlow<String?> = _sqlDumpPreview.asStateFlow()

    // Git & GitHub state
    private val _gitSummary = MutableStateFlow<GitRepoSummary?>(null)
    val gitSummary: StateFlow<GitRepoSummary?> = _gitSummary.asStateFlow()

    private val _gitDiffOutput = MutableStateFlow("")
    val gitDiffOutput: StateFlow<String> = _gitDiffOutput.asStateFlow()

    private val _githubRepos = MutableStateFlow<List<GitHubRepoSummary>>(emptyList())
    val githubRepos: StateFlow<List<GitHubRepoSummary>> = _githubRepos.asStateFlow()

    private val _gitStatusMessage = MutableStateFlow<String?>(null)
    val gitStatusMessage: StateFlow<String?> = _gitStatusMessage.asStateFlow()

    // Terminal state
    private val _activeTerminalSession = MutableStateFlow("session_1")
    val activeTerminalSession: StateFlow<String> = _activeTerminalSession.asStateFlow()

    private val _terminalLogs = MutableStateFlow<List<TerminalHistoryEntity>>(emptyList())
    val terminalLogs: StateFlow<List<TerminalHistoryEntity>> = _terminalLogs.asStateFlow()

    // AI Assistant state
    private val _aiUiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val aiUiState: StateFlow<AiUiState> = _aiUiState.asStateFlow()
    private var aiJob: Job? = null

    // Deployment state
    private val _deploymentResult = MutableStateFlow<DeploymentResult?>(null)
    val deploymentResult: StateFlow<DeploymentResult?> = _deploymentResult.asStateFlow()

    // Module 23 Builder state
    private val _compatibilityReport = MutableStateFlow<CompatibilityReport?>(null)
    val compatibilityReport: StateFlow<CompatibilityReport?> = _compatibilityReport.asStateFlow()

    private val _aiCompatibilityReport = MutableStateFlow<AiCompatibilityReport?>(null)
    val aiCompatibilityReport: StateFlow<AiCompatibilityReport?> = _aiCompatibilityReport.asStateFlow()

    private val _buildConfig = MutableStateFlow(
        AppBuildConfig(appName = "My Web App", packageId = "com.nexa.myapp")
    )
    val buildConfig: StateFlow<AppBuildConfig> = _buildConfig.asStateFlow()

    private val _qaReport = MutableStateFlow<ReleaseReadinessReport?>(null)
    val qaReport: StateFlow<ReleaseReadinessReport?> = _qaReport.asStateFlow()

    val signingKeys: StateFlow<List<SigningKeyEntity>> = builderDao.observeSigningKeys()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val buildRecords: StateFlow<List<BuildRecordEntity>> = builderDao.observeAllBuilds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _cloudBuildStatus = MutableStateFlow<CloudBuildJobResponse?>(null)
    val cloudBuildStatus: StateFlow<CloudBuildJobResponse?> = _cloudBuildStatus.asStateFlow()

    private val _builderMessage = MutableStateFlow<String?>(null)
    val builderMessage: StateFlow<String?> = _builderMessage.asStateFlow()

    init {
        switchTerminalSession("session_1")
    }

    // --- DATABASE STUDIO ---
    fun ensureProjectSqliteConnection(project: ProjectEntity) {
        viewModelScope.launch {
            val id = "sqlite_${project.id}"
            val dbFile = File(project.rootPath, "db/app.sqlite")
            val existing = dbConnections.value.firstOrNull { it.id == id }
            if (existing == null) {
                val conn = DatabaseConnectionEntity(
                    id = id,
                    projectId = project.id,
                    name = "${project.name} SQLite",
                    engine = "SQLITE",
                    host = "local",
                    port = 0,
                    databaseName = dbFile.absolutePath,
                    username = "local"
                )
                dbDao.upsert(conn)
                selectDatabaseConnection(conn)
            } else if (_selectedDbConnection.value == null) {
                selectDatabaseConnection(existing)
            }
        }
    }

    fun selectDatabaseConnection(conn: DatabaseConnectionEntity) {
        _selectedDbConnection.value = conn
        _sqlError.value = null
        if (conn.engine == "SQLITE") {
            inspectSqlite(File(conn.databaseName))
        }
    }

    fun addRemoteDatabaseConnection(
        projectId: String,
        name: String,
        engine: String,
        host: String,
        port: Int,
        dbName: String,
        username: String,
        password: String,
        bridgeUrl: String
    ) {
        viewModelScope.launch {
            val id = "db_" + UUID.randomUUID().toString().take(8)
            val entity = DatabaseConnectionEntity(
                id = id,
                projectId = projectId,
                name = name.ifBlank { "$engine @ $host" },
                engine = engine,
                host = host,
                port = port,
                databaseName = dbName,
                username = username,
                bridgeEndpointUrl = bridgeUrl
            )
            container.vault.putSecret(EncryptedVault.dbPasswordKey(id), password)
            dbDao.upsert(entity)
            selectDatabaseConnection(entity)
        }
    }

    fun inspectSqlite(dbFile: File) {
        viewModelScope.launch {
            container.sqliteManager.inspectSchema(dbFile)
                .onSuccess { _sqlSchemas.value = it }
                .onFailure { _sqlError.value = it.message }
        }
    }

    fun runSqlQuery(sql: String) {
        val conn = _selectedDbConnection.value ?: return
        viewModelScope.launch {
            _sqlError.value = null
            val result = if (conn.engine == "SQLITE") {
                container.sqliteManager.executeQuery(File(conn.databaseName), sql)
            } else {
                val pass = container.vault.getSecret(EncryptedVault.dbPasswordKey(conn.id)).orEmpty()
                container.sqliteManager.executeRemoteBridgeQuery(
                    bridgeUrl = conn.bridgeEndpointUrl,
                    engine = conn.engine,
                    host = conn.host,
                    port = conn.port,
                    databaseName = conn.databaseName,
                    username = conn.username,
                    password = pass,
                    sql = sql
                )
            }
            result.onSuccess { res ->
                _sqlResult.value = res
                dbDao.insertHistory(
                    QueryHistoryEntity(
                        connectionId = conn.id,
                        sql = sql,
                        rowCount = res.affectedRows,
                        durationMs = res.durationMs,
                        succeeded = true
                    )
                )
                if (conn.engine == "SQLITE") inspectSqlite(File(conn.databaseName))
            }.onFailure { err ->
                _sqlError.value = err.message ?: "SQL execution error"
                dbDao.insertHistory(
                    QueryHistoryEntity(
                        connectionId = conn.id,
                        sql = sql,
                        rowCount = 0,
                        durationMs = 0L,
                        succeeded = false,
                        errorMessage = err.message
                    )
                )
            }
        }
    }

    fun exportSqliteDump() {
        val conn = _selectedDbConnection.value ?: return
        if (conn.engine != "SQLITE") return
        viewModelScope.launch {
            container.sqliteManager.exportSqlDump(File(conn.databaseName))
                .onSuccess { _sqlDumpPreview.value = it }
                .onFailure { _sqlError.value = it.message }
        }
    }

    // --- GIT & GITHUB ---
    fun refreshGitStatus(projectDir: File) {
        viewModelScope.launch {
            _gitSummary.value = container.gitEngine.getStatus(projectDir)
        }
    }

    fun initGit(projectDir: File) {
        viewModelScope.launch {
            container.gitEngine.initRepository(projectDir)
            refreshGitStatus(projectDir)
            _gitStatusMessage.value = "Initialized .git repository"
        }
    }

    fun commitGit(projectDir: File, message: String) {
        viewModelScope.launch {
            container.gitEngine.commitAll(projectDir, message)
                .onSuccess {
                    refreshGitStatus(projectDir)
                    _gitStatusMessage.value = "Committed [${it.hash}] ${it.message}"
                }
                .onFailure { _gitStatusMessage.value = "Commit failed: ${it.message}" }
        }
    }

    fun createAndCheckoutBranch(projectDir: File, branchName: String) {
        viewModelScope.launch {
            container.gitEngine.createBranch(projectDir, branchName, checkout = true)
                .onSuccess {
                    refreshGitStatus(projectDir)
                    _gitStatusMessage.value = "Switched to branch '$branchName'"
                }
                .onFailure { _gitStatusMessage.value = it.message }
        }
    }

    fun checkoutBranch(projectDir: File, branchName: String) {
        viewModelScope.launch {
            container.gitEngine.checkoutBranch(projectDir, branchName)
            refreshGitStatus(projectDir)
        }
    }

    fun loadDiff(projectDir: File, filePath: String) {
        viewModelScope.launch {
            _gitDiffOutput.value = container.gitEngine.diffFile(projectDir, filePath)
        }
    }

    fun loadGitHubRepos() {
        viewModelScope.launch {
            val pat = container.vault.getSecret(EncryptedVault.KEY_GITHUB_PAT).orEmpty()
            container.gitEngine.fetchGitHubUserRepos(pat)
                .onSuccess { _githubRepos.value = it }
                .onFailure { _gitStatusMessage.value = it.message }
        }
    }

    fun cloneGitHubIntoProject(ownerRepo: String, branch: String, projectDir: File) {
        viewModelScope.launch {
            val pat = container.vault.getSecret(EncryptedVault.KEY_GITHUB_PAT)
            container.gitEngine.cloneGitHubRepo(ownerRepo, branch, pat, projectDir)
                .onSuccess { count ->
                    refreshGitStatus(projectDir)
                    _gitStatusMessage.value = "Cloned $count files from $ownerRepo"
                }
                .onFailure { _gitStatusMessage.value = "Clone failed: ${it.message}" }
        }
    }

    fun pushFileToGitHub(ownerRepo: String, branch: String, relPath: String, projectDir: File) {
        viewModelScope.launch {
            val pat = container.vault.getSecret(EncryptedVault.KEY_GITHUB_PAT).orEmpty()
            val file = File(projectDir, relPath)
            if (!file.exists()) {
                _gitStatusMessage.value = "File missing: $relPath"
                return@launch
            }
            container.gitEngine.pushFileToGitHub(
                ownerRepo = ownerRepo,
                branch = branch,
                filePath = relPath,
                content = file.readText(),
                commitMessage = "Update $relPath from Nexa Code Studio",
                pat = pat
            ).onSuccess {
                _gitStatusMessage.value = "Pushed $relPath to GitHub ($ownerRepo)"
            }.onFailure {
                _gitStatusMessage.value = "Push failed: ${it.message}"
            }
        }
    }

    // --- INTEGRATED TERMINAL ---
    fun switchTerminalSession(sessionId: String) {
        _activeTerminalSession.value = sessionId
        viewModelScope.launch {
            terminalDao.observeSessionHistory(sessionId).collect {
                _terminalLogs.value = it
            }
        }
    }

    fun runTerminalCommand(projectDir: File, rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return
        val session = _activeTerminalSession.value
        viewModelScope.launch {
            if (cmd == "clear") {
                terminalDao.clearSession(session)
                return@launch
            }
            val (exitCode, output) = executeScopedCommand(projectDir, cmd)
            terminalDao.insert(
                TerminalHistoryEntity(
                    sessionId = session,
                    command = cmd,
                    outputPreview = output,
                    exitCode = exitCode
                )
            )
        }
    }

    private suspend fun executeScopedCommand(projectDir: File, cmd: String): Pair<Int, String> {
        val parts = cmd.split(Regex("\\s+"))
        return when (parts.first().lowercase()) {
            "help" -> 0 to "Commands: ls, pwd, cat <file>, php <args>, git status, git log, json-format <file>, html-check <file>, clear"
            "pwd" -> 0 to projectDir.absolutePath
            "ls" -> {
                val list = projectDir.listFiles()?.sortedBy { it.name }?.joinToString("\n") {
                    (if (it.isDirectory) "[DIR]  " else "[FILE] ") + it.name
                } ?: "(empty)"
                0 to list
            }
            "cat" -> {
                val target = parts.getOrNull(1) ?: return 1 to "Usage: cat <relative-path>"
                runCatching {
                    val f = container.workspaceManager.resolveSafePath(projectDir, target)
                    0 to f.readText().take(4000)
                }.getOrElse { 1 to (it.message ?: "Cannot read file") }
            }
            "json-format" -> {
                val target = parts.getOrNull(1) ?: return 1 to "Usage: json-format <file.json>"
                runCatching {
                    val f = container.workspaceManager.resolveSafePath(projectDir, target)
                    val formatted = JSONObject(f.readText()).toString(2)
                    f.writeText(formatted)
                    0 to "Formatted $target (${formatted.length} bytes)"
                }.getOrElse { 1 to "Invalid JSON: ${it.message}" }
            }
            "html-check" -> {
                val target = parts.getOrNull(1) ?: return 1 to "Usage: html-check <file.html>"
                runCatching {
                    val f = container.workspaceManager.resolveSafePath(projectDir, target)
                    val text = f.readText()
                    val issues = mutableListOf<String>()
                    if (!text.contains("<!DOCTYPE", ignoreCase = true)) issues.add("Missing <!DOCTYPE html>")
                    if (!text.contains("<meta name=\"viewport\"", ignoreCase = true)) issues.add("Missing responsive viewport meta tag")
                    if (!text.contains("<title>", ignoreCase = true)) issues.add("Missing <title> element")
                    0 to if (issues.isEmpty()) "HTML validation passed for $target" else issues.joinToString("\n")
                }.getOrElse { 1 to (it.message ?: "Validation error") }
            }
            "git" -> {
                val sub = parts.getOrNull(1).orEmpty()
                when (sub) {
                    "status" -> {
                        val st = container.gitEngine.getStatus(projectDir)
                        0 to if (!st.initialized) "Not a git repository (run Git > Init)" else {
                            "Branch: ${st.currentBranch}\n" +
                                if (st.statuses.isEmpty()) "Working tree clean"
                                else st.statuses.joinToString("\n") { "${it.state}: ${it.path}" }
                        }
                    }
                    "log" -> {
                        val st = container.gitEngine.getStatus(projectDir)
                        0 to (st.commits.take(10).joinToString("\n") { "${it.hash} (${it.branch}) ${it.message}" }.ifBlank { "No commits yet" })
                    }
                    else -> 0 to "Supported terminal git subcommands: git status, git log (use Git panel for clone/push/branch)"
                }
            }
            "php" -> {
                val s = container.settingsStore.settingsFlow.first()
                val token = container.vault.getSecret(EncryptedVault.KEY_PHP_RUNNER_TOKEN)
                val res = container.phpEngine.executeCli(
                    projectDir = projectDir,
                    arguments = parts.drop(1),
                    remoteUrl = s.phpRemoteEndpoint,
                    authToken = token
                )
                res.fold(
                    onSuccess = { it.exitCode to (it.stdout + if (it.stderr.isNotBlank()) "\n[stderr] ${it.stderr}" else "").ifBlank { "(no output)" } },
                    onFailure = { 1 to (it.message ?: "PHP CLI unavailable") }
                )
            }
            else -> 127 to "Restricted workspace shell: '${parts.first()}' is not permitted. Type 'help' for supported tools."
        }
    }

    // --- AI CODING ASSISTANT ---
    fun askAi(prompt: String, projectContext: String) {
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _aiUiState.value = AiUiState.Loading
            val s = container.settingsStore.settingsFlow.first()
            val mode = when (s.aiProviderMode) {
                "CUSTOM_OPENAI" -> AiProviderMode.CUSTOM_OPENAI
                "DISABLED" -> AiProviderMode.DISABLED
                else -> AiProviderMode.FIREBASE_GEMINI
            }
            val key = container.vault.getSecret(EncryptedVault.KEY_AI_CUSTOM_API_KEY)
            try {
                var finalOutput = ""
                container.aiRepository.streamPrompt(
                    prompt = prompt,
                    projectContext = projectContext,
                    providerMode = mode,
                    customEndpoint = s.customAiEndpoint,
                    customModel = s.customAiModel,
                    customApiKey = key
                ).collect { chunk ->
                    finalOutput = chunk
                    _aiUiState.value = AiUiState.Streaming(chunk)
                }
                if (finalOutput.isNotBlank()) {
                    _aiUiState.value = AiUiState.Success(finalOutput)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _aiUiState.value = AiUiState.Error(e.message ?: "AI request failed")
            }
        }
    }

    // --- DEPLOYMENT ---
    fun deployViaFtp(
        projectDir: File,
        host: String,
        port: Int,
        username: String,
        password: String,
        remoteDir: String,
        useFtps: Boolean
    ) {
        viewModelScope.launch {
            container.vault.putSecret(EncryptedVault.KEY_FTP_PASSWORD, password)
            _deploymentResult.value = container.deploymentEngine.deployFtp(
                projectDir = projectDir,
                host = host,
                port = port,
                username = username,
                password = password,
                remoteBaseDir = remoteDir,
                useFtps = useFtps
            )
        }
    }

    fun deployViaHostingWebhook(projectDir: File, webhookUrl: String, authToken: String?) {
        viewModelScope.launch {
            val zipFile = File(container.workspaceManager.exportsRoot, "deploy_${System.currentTimeMillis()}.zip")
            zipFile.outputStream().use { os -> container.workspaceManager.exportToZip(projectDir, os) }
            _deploymentResult.value = container.deploymentEngine.deployToHostingWebhook(webhookUrl, zipFile, authToken)
        }
    }

    // --- MODULE 23: APK & AAB BUILDER ---
    fun analyzeProjectForAndroid(project: ProjectEntity) {
        viewModelScope.launch {
            val dir = File(project.rootPath)
            val report = container.projectAnalyzer.analyze(dir, project.name)
            _compatibilityReport.value = report
            val sanitizedPkg = "com.nexa." + project.name.lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "webapp" }
            _buildConfig.value = _buildConfig.value.copy(
                appName = project.name.take(30),
                packageId = sanitizedPkg,
                buildMode = report.recommendedMode
            )
            _qaReport.value = container.gradleGenerator.runQaChecks(_buildConfig.value, report)

            // Optional structured AI compatibility enrichment via Firebase AI Logic
            val s = container.settingsStore.settingsFlow.first()
            if (s.aiProviderMode == "FIREBASE_GEMINI") {
                val summary = "Name: ${project.name}, HTML=${report.htmlCount}, CSS=${report.cssCount}, JS=${report.jsCount}, PHP=${report.phpCount}, Endpoints=${report.apiEndpoints.joinToString()}"
                container.aiRepository.analyzeProjectWithAi(summary, AiProviderMode.FIREBASE_GEMINI)
                    .onSuccess { _aiCompatibilityReport.value = it }
            }
        }
    }

    fun updateBuildConfig(transform: (AppBuildConfig) -> AppBuildConfig) {
        val next = transform(_buildConfig.value)
        _buildConfig.value = next
        _compatibilityReport.value?.let { rep ->
            _qaReport.value = container.gradleGenerator.runQaChecks(next, rep)
        }
    }

    fun generateSigningKey(alias: String, storePass: String, keyPass: String, cn: String, org: String) {
        viewModelScope.launch {
            container.signingKeyManager.generatePkcs12Keystore(alias, storePass, keyPass, cn, org)
                .onSuccess { res ->
                    val id = "ks_" + UUID.randomUUID().toString().take(8)
                    container.vault.putSecret(EncryptedVault.keystorePasswordKey(id), storePass)
                    container.vault.putSecret(EncryptedVault.keyAliasPasswordKey(id), keyPass)
                    val entity = SigningKeyEntity(
                        id = id,
                        alias = res.alias,
                        keystorePath = res.keystoreFile.absolutePath,
                        storeType = res.storeType,
                        organization = org.ifBlank { "Nexa Studio" },
                        validityYears = 25,
                        sha256Fingerprint = res.sha256Fingerprint
                    )
                    builderDao.upsertSigningKey(entity)
                    updateBuildConfig { it.copy(signingKeyAlias = res.alias, keystoreFileName = res.keystoreFile.name) }
                    _builderMessage.value = "Generated PKCS12 keystore (${res.alias})"
                }
                .onFailure { _builderMessage.value = "Keystore generation failed: ${it.message}" }
        }
    }

    fun importSigningKey(uri: Uri, storePass: String, preferredAlias: String?) {
        viewModelScope.launch {
            runCatching {
                container.appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    container.signingKeyManager.importAndValidateKeystore(stream, "imported.p12", storePass, preferredAlias)
                        .getOrThrow()
                } ?: throw IllegalStateException("Cannot read keystore URI")
            }.onSuccess { res ->
                val id = "ks_" + UUID.randomUUID().toString().take(8)
                container.vault.putSecret(EncryptedVault.keystorePasswordKey(id), storePass)
                builderDao.upsertSigningKey(
                    SigningKeyEntity(
                        id = id,
                        alias = res.alias,
                        keystorePath = res.keystoreFile.absolutePath,
                        storeType = res.storeType,
                        organization = "Imported",
                        validityYears = 25,
                        sha256Fingerprint = res.sha256Fingerprint
                    )
                )
                updateBuildConfig { it.copy(signingKeyAlias = res.alias, keystoreFileName = res.keystoreFile.name) }
                _builderMessage.value = "Imported keystore alias '${res.alias}'"
            }.onFailure {
                _builderMessage.value = "Keystore import failed: ${it.message}"
            }
        }
    }

    fun generateGradleSourceBundle(project: ProjectEntity, exportZipUri: Uri? = null) {
        viewModelScope.launch {
            runCatching {
                val cfg = _buildConfig.value
                val buildId = "bld_" + UUID.randomUUID().toString().take(8)
                val outWorkspace = File(container.workspaceManager.buildsRoot, buildId)
                container.gradleGenerator.generateGradleWorkspace(File(project.rootPath), outWorkspace, cfg)
                val zipDest = File(container.workspaceManager.exportsRoot, "${cfg.packageId}_gradle_project.zip")
                container.gradleGenerator.zipDirectory(outWorkspace, zipDest)

                if (exportZipUri != null) {
                    container.appContext.contentResolver.openOutputStream(exportZipUri)?.use { os ->
                        zipDest.inputStream().use { it.copyTo(os) }
                    }
                }

                builderDao.upsertBuild(
                    BuildRecordEntity(
                        id = buildId,
                        projectId = project.id,
                        appName = cfg.appName,
                        packageId = cfg.packageId,
                        buildMode = cfg.buildMode,
                        artifactType = "GRADLE_SOURCE",
                        versionCode = cfg.versionCode,
                        versionName = cfg.versionName,
                        status = "SUCCEEDED",
                        outputPath = zipDest.absolutePath,
                        logSummary = "Generated full Android Studio Gradle workspace (${zipDest.length() / 1024} KB)"
                    )
                )
                _builderMessage.value = "Android Gradle project generated: ${zipDest.name}"
            }.onFailure {
                _builderMessage.value = "Gradle generation failed: ${it.message}"
            }
        }
    }

    fun triggerCloudBuildWorker(project: ProjectEntity) {
        viewModelScope.launch {
            val s = container.settingsStore.settingsFlow.first()
            val workerUrl = s.cloudBuildWorkerUrl.trim()
            if (workerUrl.isBlank()) {
                _builderMessage.value = "Cloud Build Worker URL is not configured in Settings. Use Export Gradle Source ZIP or configure an HTTPS build worker."
                return@launch
            }
            val cfg = _buildConfig.value
            val buildId = "bld_" + UUID.randomUUID().toString().take(8)
            val outWorkspace = File(container.workspaceManager.buildsRoot, buildId)
            container.gradleGenerator.generateGradleWorkspace(File(project.rootPath), outWorkspace, cfg)
            val zipDest = File(container.workspaceManager.exportsRoot, "${buildId}_src.zip")
            container.gradleGenerator.zipDirectory(outWorkspace, zipDest)
            val token = container.vault.getSecret(EncryptedVault.KEY_CLOUD_BUILD_TOKEN)

            container.gradleGenerator.dispatchCloudBuild(workerUrl, zipDest, cfg, token)
                .onSuccess { resp ->
                    _cloudBuildStatus.value = resp
                    builderDao.upsertBuild(
                        BuildRecordEntity(
                            id = buildId,
                            projectId = project.id,
                            appName = cfg.appName,
                            packageId = cfg.packageId,
                            buildMode = cfg.buildMode,
                            artifactType = cfg.artifactType,
                            versionCode = cfg.versionCode,
                            versionName = cfg.versionName,
                            status = resp.status,
                            outputPath = resp.downloadUrl.orEmpty(),
                            logSummary = resp.logs.take(300)
                        )
                    )
                    _builderMessage.value = "Cloud build ${resp.status} (Job ${resp.jobId})"
                }
                .onFailure { err ->
                    _builderMessage.value = "Cloud build failed: ${err.message}"
                }
        }
    }

    fun clearBuilderMessage() {
        _builderMessage.value = null
    }
}
