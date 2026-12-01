package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.cloud.CloudProjectSnapshot
import com.example.data.cloud.authStateFlow
import com.example.security.configureAppCheck
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PreviewScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ToolsHubScreen
import com.example.ui.theme.NexaCodeStudioTheme
import com.example.viewmodel.IdeMainViewModel
import com.example.viewmodel.NexaStudioContainer
import com.example.viewmodel.ToolsAndBuilderViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

enum class NexaTab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Default.Home),
    PROJECTS("projects", "Projects", Icons.Default.Folder),
    EDITOR("editor", "Editor", Icons.Default.Code),
    PREVIEW("preview", "Preview", Icons.Default.PlayArrow),
    TOOLS("tools", "Tools", Icons.Default.Build),
    SETTINGS("settings", "Settings", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureAppCheck(this, intent)

        setContent {
            NexaStudioApp()
        }
    }
}

@Composable
fun NexaStudioApp() {
    val context = LocalContext.current
    val container = remember(context) { NexaStudioContainer.get(context) }

    val ideViewModel: IdeMainViewModel = viewModel(
        factory = viewModelFactory { initializer { IdeMainViewModel(container) } }
    )
    val toolsViewModel: ToolsAndBuilderViewModel = viewModel(
        factory = viewModelFactory { initializer { ToolsAndBuilderViewModel(container) } }
    )

    val settings by ideViewModel.settings.collectAsStateWithLifecycle()
    val projects by ideViewModel.projects.collectAsStateWithLifecycle()
    val activeProject by ideViewModel.activeProject.collectAsStateWithLifecycle()
    val fileTree by ideViewModel.fileTree.collectAsStateWithLifecycle()
    val openTabs by ideViewModel.openTabs.collectAsStateWithLifecycle()
    val activeTabPath by ideViewModel.activeTabPath.collectAsStateWithLifecycle()
    val activeFileContent by ideViewModel.activeFileContent.collectAsStateWithLifecycle()
    val cursorPosition by ideViewModel.cursorPosition.collectAsStateWithLifecycle()
    val searchMatches by ideViewModel.searchMatches.collectAsStateWithLifecycle()
    val backups by ideViewModel.backups.collectAsStateWithLifecycle()
    val staticPort by ideViewModel.staticServerPort.collectAsStateWithLifecycle()
    val phpState by ideViewModel.phpState.collectAsStateWithLifecycle()
    val phpLogs by ideViewModel.phpLogs.collectAsStateWithLifecycle()
    val httpTraffic by ideViewModel.httpTraffic.collectAsStateWithLifecycle()
    val consoleLogs by ideViewModel.consoleLogs.collectAsStateWithLifecycle()
    val viewportPreset by ideViewModel.viewportPreset.collectAsStateWithLifecycle()
    val isLandscape by ideViewModel.isLandscapePreview.collectAsStateWithLifecycle()
    val zoomPercent by ideViewModel.previewZoomPercent.collectAsStateWithLifecycle()
    val previewUrl by ideViewModel.previewUrl.collectAsStateWithLifecycle()
    val phpRenderedHtml by ideViewModel.phpRenderedHtml.collectAsStateWithLifecycle()
    val previewRevision by ideViewModel.previewRevision.collectAsStateWithLifecycle()
    val toastMessage by ideViewModel.toastMessage.collectAsStateWithLifecycle()

    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    val uid = currentUser?.uid
    val cloudProjects: List<CloudProjectSnapshot> = if (uid != null) {
        key(uid) {
            val flow = remember(uid) { ideViewModel.observeCloudProjects(uid) }
            val list by flow.collectAsStateWithLifecycle()
            list
        }
    } else {
        emptyList()
    }

    var currentTab by rememberSaveable { mutableStateOf(NexaTab.HOME) }
    var selectedToolId by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            ideViewModel.clearToast()
        }
    }

    NexaCodeStudioTheme(darkTheme = settings.darkTheme) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            NexaTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentTab == tab,
                                    onClick = {
                                        currentTab = tab
                                        if (tab != NexaTab.TOOLS) selectedToolId = null
                                    },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label, maxLines = 1) },
                                    modifier = Modifier.testTag("nav_${tab.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            NexaTab.entries.forEach { tab ->
                                NavigationRailItem(
                                    selected = currentTab == tab,
                                    onClick = {
                                        currentTab = tab
                                        if (tab != NexaTab.TOOLS) selectedToolId = null
                                    },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("nav_${tab.route}")
                                )
                            }
                        }
                    }

                    when (currentTab) {
                        NexaTab.HOME -> HomeScreen(
                            activeProject = activeProject,
                            projects = projects,
                            staticPort = staticPort,
                            phpState = phpState,
                            onOpenEditor = { currentTab = NexaTab.EDITOR },
                            onOpenPreview = {
                                ideViewModel.refreshPreview()
                                currentTab = NexaTab.PREVIEW
                            },
                            onOpenProject = { proj ->
                                ideViewModel.openProject(proj.id)
                                currentTab = NexaTab.EDITOR
                            },
                            onCreateFromTemplate = { name, tpl ->
                                ideViewModel.createProject(name, tpl)
                                currentTab = NexaTab.EDITOR
                            },
                            onStartPhp = { ideViewModel.startPhpServerForActiveProject() },
                            onStopPhp = { ideViewModel.stopPhpServer() },
                            onLaunchTool = { toolId ->
                                selectedToolId = toolId
                                currentTab = NexaTab.TOOLS
                            },
                            modifier = Modifier.weight(1f)
                        )

                        NexaTab.PROJECTS -> ProjectsScreen(
                            projects = projects,
                            activeProject = activeProject,
                            backups = backups,
                            signedInUserId = uid,
                            cloudProjects = cloudProjects,
                            onCreateProject = { name, tpl ->
                                ideViewModel.createProject(name, tpl)
                                currentTab = NexaTab.EDITOR
                            },
                            onOpenProject = { proj ->
                                ideViewModel.openProject(proj.id)
                                currentTab = NexaTab.EDITOR
                            },
                            onToggleFavorite = { ideViewModel.toggleFavorite(it) },
                            onDeleteProject = { ideViewModel.deleteProject(it) },
                            onImportZip = { uri, name -> ideViewModel.importZipProject(uri, name) },
                            onImportFolder = { uri, name -> ideViewModel.importFolderProject(uri, name) },
                            onExportZip = { uri -> ideViewModel.exportActiveProjectZip(uri) },
                            onCreateBackup = { ideViewModel.createBackup() },
                            onRestoreBackup = { ideViewModel.restoreBackup(it) },
                            onSyncActiveToCloud = { userId -> ideViewModel.syncActiveProjectToCloud(userId) },
                            onAuthSuccess = { ideViewModel.showToast("Signed in to Firestore Cloud Sync") },
                            onAuthError = { ideViewModel.showToast(it) },
                            modifier = Modifier.weight(1f)
                        )

                        NexaTab.EDITOR -> EditorScreen(
                            activeProject = activeProject,
                            fileTree = fileTree,
                            openTabs = openTabs,
                            activeTabPath = activeTabPath,
                            activeFileContent = activeFileContent,
                            cursorPosition = cursorPosition,
                            searchMatches = searchMatches,
                            settings = settings,
                            previewUrl = previewUrl,
                            phpRenderedHtml = phpRenderedHtml,
                            previewRevision = previewRevision,
                            onSelectTab = { ideViewModel.openFileInEditor(it) },
                            onCloseTab = { ideViewModel.closeTab(it) },
                            onContentChanged = { path, content -> ideViewModel.onEditorContentChanged(path, content) },
                            onCursorChanged = { line, col -> ideViewModel.onCursorChanged(line, col) },
                            onSave = { ideViewModel.saveActiveFile() },
                            onCreateFile = { ideViewModel.createNewFile(it) },
                            onCreateFolder = { ideViewModel.createNewFolder(it) },
                            onRenameFile = { oldPath, newName -> ideViewModel.renameFile(oldPath, newName) },
                            onDeleteFile = { ideViewModel.deleteFile(it) },
                            onCopyFile = { ideViewModel.markCopyPath(it) },
                            onPasteToFolder = { ideViewModel.pasteIntoFolder(it) },
                            onImportFileUri = { ideViewModel.importFileIntoActiveProject(it) },
                            onProjectSearch = { ideViewModel.searchProject(it) },
                            onRunPreview = {
                                ideViewModel.saveActiveFile(silent = true)
                                ideViewModel.refreshPreview()
                                currentTab = NexaTab.PREVIEW
                            },
                            modifier = Modifier.weight(1f)
                        )

                        NexaTab.PREVIEW -> PreviewScreen(
                            activeProject = activeProject,
                            previewUrl = previewUrl,
                            phpRenderedHtml = phpRenderedHtml,
                            phpState = phpState,
                            phpLogs = phpLogs,
                            httpTraffic = httpTraffic,
                            consoleLogs = consoleLogs,
                            viewportPreset = viewportPreset,
                            isLandscape = isLandscape,
                            zoomPercent = zoomPercent,
                            revision = previewRevision,
                            onRefresh = { ideViewModel.refreshPreview() },
                            onSelectViewport = { ideViewModel.setViewportPreset(it) },
                            onToggleOrientation = { ideViewModel.togglePreviewOrientation() },
                            onZoomChange = { ideViewModel.setPreviewZoom(it) },
                            onStartPhpServer = { ideViewModel.startPhpServerForActiveProject() },
                            onConsoleLog = { lvl, msg, src -> ideViewModel.appendConsole(lvl, msg, src) },
                            onClearConsole = { ideViewModel.clearConsole() },
                            modifier = Modifier.weight(1f)
                        )

                        NexaTab.TOOLS -> ToolsHubScreen(
                            selectedToolId = selectedToolId,
                            onSelectTool = { selectedToolId = it },
                            activeProject = activeProject,
                            settings = settings,
                            phpState = phpState,
                            ideViewModel = ideViewModel,
                            toolsViewModel = toolsViewModel,
                            onJumpToEditor = { currentTab = NexaTab.EDITOR },
                            modifier = Modifier.weight(1f)
                        )

                        NexaTab.SETTINGS -> SettingsScreen(
                            settings = settings,
                            vault = container.vault,
                            currentUser = currentUser,
                            onUpdateSettings = { ideViewModel.updateSettings(it) },
                            onShowMessage = { ideViewModel.showToast(it) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
