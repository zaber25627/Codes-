package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.cloud.CloudProjectSnapshot
import com.example.data.local.EditorTabEntity
import com.example.data.local.IdeSettings
import com.example.data.local.ProjectEntity
import com.example.data.workspace.ProjectSearchMatch
import com.example.data.workspace.ProjectTemplate
import com.example.data.workspace.WorkspaceFileNode
import com.example.runtime.HttpTrafficEntry
import com.example.runtime.PhpEngineState
import com.example.runtime.PhpExecutionResult
import com.example.runtime.PhpHttpRequest
import com.example.security.EncryptedVault
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class ViewportPreset(val label: String, val widthDp: Int, val heightDp: Int) {
    MOBILE("Mobile", 375, 667),
    TABLET("Tablet", 768, 1024),
    DESKTOP("Desktop", 1280, 800),
    FULL("Fluid", 0, 0)
}

data class ConsoleLogEntry(
    val id: Long = System.nanoTime(),
    val level: String, // LOG, WARN, ERROR, INFO
    val message: String,
    val source: String,
    val timestamp: Long = System.currentTimeMillis()
)

class IdeMainViewModel(
    private val container: NexaStudioContainer
) : ViewModel() {

    private val projectDao = container.database.projectDao()
    private val tabDao = container.database.editorTabDao()
    private val workspace = container.workspaceManager
    private val settingsStore = container.settingsStore

    val settings: StateFlow<IdeSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), IdeSettings())

    val projects: StateFlow<List<ProjectEntity>> = projectDao.observeAllProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeProject = MutableStateFlow<ProjectEntity?>(null)
    val activeProject: StateFlow<ProjectEntity?> = _activeProject.asStateFlow()

    private val _fileTree = MutableStateFlow<List<WorkspaceFileNode>>(emptyList())
    val fileTree: StateFlow<List<WorkspaceFileNode>> = _fileTree.asStateFlow()

    private val _openTabs = MutableStateFlow<List<EditorTabEntity>>(emptyList())
    val openTabs: StateFlow<List<EditorTabEntity>> = _openTabs.asStateFlow()

    private val _activeTabPath = MutableStateFlow<String?>(null)
    val activeTabPath: StateFlow<String?> = _activeTabPath.asStateFlow()

    private val _activeFileContent = MutableStateFlow("")
    val activeFileContent: StateFlow<String> = _activeFileContent.asStateFlow()

    private val _cursorPosition = MutableStateFlow(1 to 1)
    val cursorPosition: StateFlow<Pair<Int, Int>> = _cursorPosition.asStateFlow()

    private val _searchMatches = MutableStateFlow<List<ProjectSearchMatch>>(emptyList())
    val searchMatches: StateFlow<List<ProjectSearchMatch>> = _searchMatches.asStateFlow()

    private val _backups = MutableStateFlow<List<File>>(emptyList())
    val backups: StateFlow<List<File>> = _backups.asStateFlow()

    private val _previewRevision = MutableStateFlow(1)
    val previewRevision: StateFlow<Int> = _previewRevision.asStateFlow()

    private val _staticServerPort = container.staticHttpServer.runningPort
    val staticServerPort: StateFlow<Int?> = _staticServerPort

    val httpTraffic: StateFlow<List<HttpTrafficEntry>> = container.staticHttpServer.traffic
    val phpState: StateFlow<PhpEngineState> = container.phpEngine.state
    val phpLogs: StateFlow<List<String>> = container.phpEngine.serverLogs

    private val _consoleLogs = MutableStateFlow<List<ConsoleLogEntry>>(emptyList())
    val consoleLogs: StateFlow<List<ConsoleLogEntry>> = _consoleLogs.asStateFlow()

    private val _viewportPreset = MutableStateFlow(ViewportPreset.FULL)
    val viewportPreset: StateFlow<ViewportPreset> = _viewportPreset.asStateFlow()

    private val _isLandscapePreview = MutableStateFlow(false)
    val isLandscapePreview: StateFlow<Boolean> = _isLandscapePreview.asStateFlow()

    private val _previewZoomPercent = MutableStateFlow(100)
    val previewZoomPercent: StateFlow<Int> = _previewZoomPercent.asStateFlow()

    private val _previewUrl = MutableStateFlow("")
    val previewUrl: StateFlow<String> = _previewUrl.asStateFlow()

    private val _phpRenderedHtml = MutableStateFlow<String?>(null)
    val phpRenderedHtml: StateFlow<String?> = _phpRenderedHtml.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private var autoSaveJob: Job? = null
    private var copiedRelativePath: String? = null

    init {
        bootstrapInitialProjectIfNeeded()
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    private fun bootstrapInitialProjectIfNeeded() {
        viewModelScope.launch {
            val existing = projectDao.observeAllProjects().first()
            if (existing.isEmpty()) {
                createProject("Nexa Starter", ProjectTemplate.HTML_STARTER)
            } else {
                val prefId = settingsStore.settingsFlow.first().activeProjectId
                val target = existing.firstOrNull { it.id == prefId } ?: existing.first()
                openProject(target.id)
            }
        }
    }

    fun createProject(name: String, template: ProjectTemplate) {
        viewModelScope.launch {
            runCatching {
                val id = "proj_" + UUID.randomUUID().toString().take(8)
                val dir = workspace.createProjectFromTemplate(name.trim().ifBlank { "Untitled" }, template, id)
                val stats = workspace.computeStats(dir)
                val entity = ProjectEntity(
                    id = id,
                    name = name.trim().ifBlank { "Untitled" },
                    rootPath = dir.absolutePath,
                    frameworkType = template.frameworkType,
                    entryFile = template.entryFile,
                    description = template.summary,
                    sizeBytes = stats.totalBytes,
                    fileCount = stats.fileCount
                )
                projectDao.upsert(entity)
                openProject(id)
                _toastMessage.value = "Created project '${entity.name}'"
            }.onFailure {
                _toastMessage.value = "Failed to create project: ${it.message}"
            }
        }
    }

    fun openProject(projectId: String) {
        viewModelScope.launch {
            val proj = projectDao.getById(projectId) ?: return@launch
            projectDao.touchLastOpened(projectId)
            settingsStore.update { it.copy(activeProjectId = projectId) }
            _activeProject.value = proj
            val dir = File(proj.rootPath)
            refreshFileTree()
            refreshBackups()
            val port = container.staticHttpServer.start(dir)
            val tabs = tabDao.getTabsForProject(projectId)
            _openTabs.value = tabs
            val targetPath = tabs.firstOrNull()?.filePath ?: proj.entryFile
            if (File(dir, targetPath).exists()) {
                openFileInEditor(targetPath)
            } else {
                _activeTabPath.value = null
                _activeFileContent.value = ""
            }
            _previewUrl.value = "http://127.0.0.1:$port/${proj.entryFile}"
            if (proj.frameworkType == "PHP_APP" || proj.entryFile.endsWith(".php", true)) {
                startPhpServerForActiveProject()
            } else {
                _phpRenderedHtml.value = null
            }
        }
    }

    fun toggleFavorite(project: ProjectEntity) {
        viewModelScope.launch {
            projectDao.setFavorite(project.id, !project.isFavorite)
            if (_activeProject.value?.id == project.id) {
                _activeProject.value = project.copy(isFavorite = !project.isFavorite)
            }
        }
    }

    fun deleteProject(project: ProjectEntity) {
        viewModelScope.launch {
            tabDao.clearProjectTabs(project.id)
            projectDao.deleteById(project.id)
            File(project.rootPath).deleteRecursively()
            if (_activeProject.value?.id == project.id) {
                val remaining = projectDao.observeAllProjects().first()
                if (remaining.isNotEmpty()) openProject(remaining.first().id)
                else _activeProject.value = null
            }
            _toastMessage.value = "Deleted '${project.name}'"
        }
    }

    fun refreshFileTree() {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            val dir = File(proj.rootPath)
            val showHidden = settings.value.showHiddenFiles
            _fileTree.value = workspace.listFilesTree(dir, includeHidden = showHidden)
            val stats = workspace.computeStats(dir)
            projectDao.updateStats(proj.id, stats.totalBytes, stats.fileCount)
            _activeProject.value = proj.copy(sizeBytes = stats.totalBytes, fileCount = stats.fileCount)
        }
    }

    fun openFileInEditor(relativePath: String) {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            val dir = File(proj.rootPath)
            val existingTab = _openTabs.value.firstOrNull { it.filePath == relativePath }
            val text = existingTab?.unsavedDraft ?: runCatching {
                workspace.readTextFile(dir, relativePath)
            }.getOrElse {
                _toastMessage.value = "Unable to open $relativePath: ${it.message}"
                return@launch
            }
            val tab = existingTab ?: EditorTabEntity(
                tabId = "${proj.id}::$relativePath",
                projectId = proj.id,
                filePath = relativePath,
                displayName = relativePath.substringAfterLast('/'),
                sortOrder = _openTabs.value.size
            ).also {
                tabDao.upsert(it)
                _openTabs.value = tabDao.getTabsForProject(proj.id)
            }
            _activeTabPath.value = tab.filePath
            _activeFileContent.value = text
            _cursorPosition.value = tab.cursorLine to tab.cursorColumn
        }
    }

    fun closeTab(tab: EditorTabEntity) {
        viewModelScope.launch {
            tabDao.deleteTab(tab.tabId)
            val remaining = tabDao.getTabsForProject(tab.projectId)
            _openTabs.value = remaining
            if (_activeTabPath.value == tab.filePath) {
                val next = remaining.firstOrNull()
                if (next != null) {
                    openFileInEditor(next.filePath)
                } else {
                    _activeTabPath.value = null
                    _activeFileContent.value = ""
                }
            }
        }
    }

    fun onEditorContentChanged(filePath: String, newContent: String) {
        if (filePath != _activeTabPath.value) return
        _activeFileContent.value = newContent
        val proj = _activeProject.value ?: return
        val tabId = "${proj.id}::$filePath"
        val currentTab = _openTabs.value.firstOrNull { it.tabId == tabId } ?: return
        val updatedTab = currentTab.copy(
            unsavedDraft = newContent,
            isDirty = true,
            updatedAt = System.currentTimeMillis()
        )
        _openTabs.value = _openTabs.value.map { if (it.tabId == tabId) updatedTab else it }

        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            tabDao.upsert(updatedTab)
            if (settings.value.autoSave) {
                delay(700L)
                saveActiveFile(silent = true)
            }
        }
    }

    fun onCursorChanged(line: Int, col: Int) {
        _cursorPosition.value = line to col
    }

    fun saveActiveFile(silent: Boolean = false) {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            val path = _activeTabPath.value ?: return@launch
            val content = _activeFileContent.value
            val dir = File(proj.rootPath)
            runCatching {
                workspace.writeTextFile(dir, path, content)
                val tabId = "${proj.id}::$path"
                val cur = _openTabs.value.firstOrNull { it.tabId == tabId }
                if (cur != null) {
                    val clean = cur.copy(unsavedDraft = null, isDirty = false, updatedAt = System.currentTimeMillis())
                    tabDao.upsert(clean)
                    _openTabs.value = _openTabs.value.map { if (it.tabId == tabId) clean else it }
                }
                refreshFileTree()
                if (settings.value.autoRefreshPreview) {
                    refreshPreview()
                }
                if (!silent) _toastMessage.value = "Saved $path"
            }.onFailure {
                _toastMessage.value = "Save failed: ${it.message}"
            }
        }
    }

    fun createNewFile(relativePath: String, initialContent: String = "") {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            val dir = File(proj.rootPath)
            runCatching {
                workspace.writeTextFile(dir, relativePath.trim(), initialContent)
                refreshFileTree()
                openFileInEditor(relativePath.trim())
                _toastMessage.value = "Created $relativePath"
            }.onFailure {
                _toastMessage.value = "Create file failed: ${it.message}"
            }
        }
    }

    fun createNewFolder(relativePath: String) {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            runCatching {
                workspace.createFolder(File(proj.rootPath), relativePath.trim())
                refreshFileTree()
            }.onFailure {
                _toastMessage.value = "Create folder failed: ${it.message}"
            }
        }
    }

    fun renameFile(oldPath: String, newName: String) {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            runCatching {
                workspace.renameEntry(File(proj.rootPath), oldPath, newName)
                val parent = oldPath.substringBeforeLast('/', "")
                val newRel = if (parent.isEmpty()) newName else "$parent/$newName"
                if (_activeTabPath.value == oldPath) {
                    tabDao.deleteTab("${proj.id}::$oldPath")
                    openFileInEditor(newRel)
                }
                refreshFileTree()
            }.onFailure {
                _toastMessage.value = "Rename failed: ${it.message}"
            }
        }
    }

    fun deleteFile(relativePath: String) {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            workspace.deleteEntry(File(proj.rootPath), relativePath)
            val tab = _openTabs.value.firstOrNull { it.filePath == relativePath }
            if (tab != null) closeTab(tab)
            refreshFileTree()
        }
    }

    fun markCopyPath(relativePath: String) {
        copiedRelativePath = relativePath
        _toastMessage.value = "Copied $relativePath to clipboard"
    }

    fun pasteIntoFolder(destFolder: String) {
        val src = copiedRelativePath ?: return
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            val baseName = src.substringAfterLast('/')
            val dest = if (destFolder.isBlank()) "copy_$baseName" else "$destFolder/$baseName"
            runCatching {
                workspace.copyEntry(File(proj.rootPath), src, dest)
                refreshFileTree()
                _toastMessage.value = "Pasted to $dest"
            }.onFailure {
                _toastMessage.value = "Paste failed: ${it.message}"
            }
        }
    }

    fun searchProject(query: String) {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            _searchMatches.value = workspace.searchInProject(File(proj.rootPath), query)
        }
    }

    fun importZipProject(uri: Uri, projectName: String) {
        viewModelScope.launch {
            runCatching {
                val id = "proj_" + UUID.randomUUID().toString().take(8)
                val dir = workspace.getProjectDir(id)
                container.appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    workspace.importFromZip(stream, dir)
                } ?: throw IllegalStateException("Cannot read selected ZIP")
                val entry = detectEntryFile(dir)
                val framework = if (entry.endsWith(".php")) "PHP_APP" else "STATIC_WEB"
                val stats = workspace.computeStats(dir)
                val entity = ProjectEntity(
                    id = id,
                    name = projectName.trim().ifBlank { "Imported ZIP" },
                    rootPath = dir.absolutePath,
                    frameworkType = framework,
                    entryFile = entry,
                    sizeBytes = stats.totalBytes,
                    fileCount = stats.fileCount
                )
                projectDao.upsert(entity)
                openProject(id)
                _toastMessage.value = "Imported ${stats.fileCount} files from ZIP"
            }.onFailure {
                _toastMessage.value = "ZIP import failed: ${it.message}"
            }
        }
    }

    fun importFolderProject(treeUri: Uri, projectName: String) {
        viewModelScope.launch {
            runCatching {
                val id = "proj_" + UUID.randomUUID().toString().take(8)
                val dir = workspace.getProjectDir(id)
                val count = workspace.importFolderFromSafTree(treeUri, dir)
                val entry = detectEntryFile(dir)
                val framework = if (entry.endsWith(".php")) "PHP_APP" else "STATIC_WEB"
                val stats = workspace.computeStats(dir)
                val entity = ProjectEntity(
                    id = id,
                    name = projectName.trim().ifBlank { "Imported Folder" },
                    rootPath = dir.absolutePath,
                    frameworkType = framework,
                    entryFile = entry,
                    sizeBytes = stats.totalBytes,
                    fileCount = stats.fileCount
                )
                projectDao.upsert(entity)
                openProject(id)
                _toastMessage.value = "Imported $count files from folder"
            }.onFailure {
                _toastMessage.value = "Folder import failed: ${it.message}"
            }
        }
    }

    fun importFileIntoActiveProject(uri: Uri) {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            runCatching {
                val imported = workspace.importSingleFileFromSaf(uri, File(proj.rootPath))
                refreshFileTree()
                val rel = imported.relativeTo(File(proj.rootPath)).path.replace(File.separatorChar, '/')
                openFileInEditor(rel)
                _toastMessage.value = "Imported $rel"
            }.onFailure {
                _toastMessage.value = "File import failed: ${it.message}"
            }
        }
    }

    fun exportActiveProjectZip(destUri: Uri) {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            runCatching {
                container.appContext.contentResolver.openOutputStream(destUri)?.use { os ->
                    val count = workspace.exportToZip(File(proj.rootPath), os)
                    _toastMessage.value = "Exported $count files to ZIP"
                }
            }.onFailure {
                _toastMessage.value = "Export failed: ${it.message}"
            }
        }
    }

    fun createBackup() {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            runCatching {
                val f = workspace.createBackupSnapshot(File(proj.rootPath))
                refreshBackups()
                _toastMessage.value = "Backup created: ${f.name}"
            }.onFailure {
                _toastMessage.value = "Backup failed: ${it.message}"
            }
        }
    }

    fun restoreBackup(backupFile: File) {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            runCatching {
                val restored = workspace.restoreBackup(File(proj.rootPath), backupFile)
                refreshFileTree()
                _toastMessage.value = "Restored $restored files from backup"
            }.onFailure {
                _toastMessage.value = "Restore failed: ${it.message}"
            }
        }
    }

    private fun refreshBackups() {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            _backups.value = workspace.listBackups(File(proj.rootPath))
        }
    }

    fun refreshPreview() {
        val proj = _activeProject.value ?: return
        val port = container.staticHttpServer.runningPort.value
            ?: container.staticHttpServer.start(File(proj.rootPath))
        val targetFile = _activeTabPath.value?.takeIf {
            it.endsWith(".html", true) || it.endsWith(".htm", true) || it.endsWith(".php", true)
        } ?: proj.entryFile

        if (targetFile.endsWith(".php", true)) {
            executePhpPreview(targetFile)
        } else {
            _phpRenderedHtml.value = null
            _previewUrl.value = "http://127.0.0.1:$port/$targetFile"
        }
        _previewRevision.value += 1
    }

    fun startPhpServerForActiveProject() {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            val s = settings.value
            val token = container.vault.getSecret(EncryptedVault.KEY_PHP_RUNNER_TOKEN)
            val result = container.phpEngine.start(
                projectDir = File(proj.rootPath),
                port = proj.phpPort,
                docRoot = proj.phpDocRoot,
                remoteUrl = s.phpRemoteEndpoint,
                authToken = token
            )
            if (result is PhpEngineState.RunningLocal || result is PhpEngineState.ConnectedRemote) {
                executePhpPreview(proj.entryFile)
            }
        }
    }

    fun stopPhpServer() {
        viewModelScope.launch {
            container.phpEngine.stop()
        }
    }

    fun executePhpPreview(path: String, method: String = "GET", form: Map<String, String> = emptyMap()) {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            val s = settings.value
            val token = container.vault.getSecret(EncryptedVault.KEY_PHP_RUNNER_TOKEN)
            val result = container.phpEngine.executeHttp(
                projectDir = File(proj.rootPath),
                request = PhpHttpRequest(method = method, path = path, formBody = form),
                remoteUrl = s.phpRemoteEndpoint,
                authToken = token
            )
            result.onSuccess { res ->
                _phpRenderedHtml.value = String(res.bodyBytes, Charsets.UTF_8)
                _previewRevision.value += 1
            }.onFailure { err ->
                _phpRenderedHtml.value = null
                appendConsole("ERROR", err.message ?: "PHP server not configured", "PHP Runtime")
            }
        }
    }

    fun setViewportPreset(preset: ViewportPreset) {
        _viewportPreset.value = preset
    }

    fun togglePreviewOrientation() {
        _isLandscapePreview.value = !_isLandscapePreview.value
    }

    fun setPreviewZoom(percent: Int) {
        _previewZoomPercent.value = percent.coerceIn(50, 200)
    }

    fun appendConsole(level: String, message: String, source: String) {
        val list = _consoleLogs.value.toMutableList()
        list.add(0, ConsoleLogEntry(level = level, message = message, source = source))
        _consoleLogs.value = list.take(150)
    }

    fun clearConsole() {
        _consoleLogs.value = emptyList()
    }

    fun updateSettings(transform: (IdeSettings) -> IdeSettings) {
        viewModelScope.launch {
            settingsStore.update(transform)
        }
    }

    fun syncActiveProjectToCloud(userId: String) {
        viewModelScope.launch {
            val proj = _activeProject.value ?: return@launch
            val dir = File(proj.rootPath)
            val manifest = workspace.exportFileManifestJson(dir)
            val result = container.firebaseSyncRepository.syncProjectSnapshot(
                projectId = proj.id,
                name = proj.name,
                frameworkType = proj.frameworkType,
                entryFile = proj.entryFile,
                description = proj.description,
                fileCount = proj.fileCount,
                sizeBytes = proj.sizeBytes,
                favorite = proj.isFavorite,
                manifestJson = manifest
            )
            _toastMessage.value = if (result.isSuccess) {
                "Synced '${proj.name}' to Firestore Cloud"
            } else {
                "Cloud sync failed: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    fun observeCloudProjects(userId: String): StateFlow<List<CloudProjectSnapshot>> =
        container.firebaseSyncRepository.observeCloudProjects(userId)
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private fun detectEntryFile(dir: File): String {
        val candidates = listOf("index.php", "index.html", "public/index.php", "public/index.html")
        return candidates.firstOrNull { File(dir, it).exists() }
            ?: dir.walkTopDown().firstOrNull { it.isFile && (it.extension == "html" || it.extension == "php") }
                ?.relativeTo(dir)?.path?.replace(File.separatorChar, '/')
            ?: "index.html"
    }

    override fun onCleared() {
        super.onCleared()
        container.staticHttpServer.stop()
    }
}
