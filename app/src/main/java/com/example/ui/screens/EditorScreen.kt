package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.local.EditorTabEntity
import com.example.data.local.IdeSettings
import com.example.data.local.ProjectEntity
import com.example.data.workspace.ProjectSearchMatch
import com.example.data.workspace.WorkspaceFileNode
import com.example.runtime.LocalStaticHttpServer
import com.example.ui.components.NexaEmptyState
import com.example.ui.components.NexaPrimaryButton
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.ElectricOrange
import com.example.ui.theme.EmeraldSuccess
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EditorScreen(
    activeProject: ProjectEntity?,
    fileTree: List<WorkspaceFileNode>,
    openTabs: List<EditorTabEntity>,
    activeTabPath: String?,
    activeFileContent: String,
    cursorPosition: Pair<Int, Int>,
    searchMatches: List<ProjectSearchMatch>,
    settings: IdeSettings,
    previewUrl: String,
    phpRenderedHtml: String?,
    previewRevision: Int,
    onSelectTab: (String) -> Unit,
    onCloseTab: (EditorTabEntity) -> Unit,
    onContentChanged: (String, String) -> Unit,
    onCursorChanged: (Int, Int) -> Unit,
    onSave: () -> Unit,
    onCreateFile: (String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFile: (String, String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onCopyFile: (String) -> Unit,
    onPasteToFolder: (String) -> Unit,
    onImportFileUri: (android.net.Uri) -> Unit,
    onProjectSearch: (String) -> Unit,
    onRunPreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showExplorer by remember { mutableStateOf(false) }
    var showFindBar by remember { mutableStateOf(false) }
    var showSplitPreview by remember { mutableStateOf(false) }
    var showProjectSearch by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showGoToLineDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<String?>(null) }

    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var projectSearchQuery by remember { mutableStateOf("") }

    var editorWebView by remember { mutableStateOf<WebView?>(null) }
    var editorReady by remember { mutableStateOf(false) }
    var lastLoadedPath by remember { mutableStateOf<String?>(null) }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(onImportFileUri)
    }

    // Sync active file into CodeMirror WebView when tab changes
    LaunchedEffect(editorReady, activeTabPath, settings.darkTheme, settings.editorFontSize) {
        val wv = editorWebView ?: return@LaunchedEffect
        if (!editorReady) return@LaunchedEffect
        wv.evaluateJavascript("window.NexaEditor.setTheme('${if (settings.darkTheme) "OBSIDIAN" else "LIGHT"}');", null)
        wv.evaluateJavascript("window.NexaEditor.setFontSize(${settings.editorFontSize});", null)
        if (activeTabPath != null && activeTabPath != lastLoadedPath) {
            lastLoadedPath = activeTabPath
            val ext = activeTabPath.substringAfterLast('.', "html")
            val escapedPath = JSONObject.quote(activeTabPath)
            val escapedContent = JSONObject.quote(activeFileContent)
            val escapedLang = JSONObject.quote(ext)
            wv.evaluateJavascript("window.NexaEditor.setDocument($escapedPath, $escapedContent, $escapedLang);", null)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Top IDE Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { showExplorer = !showExplorer },
                    modifier = Modifier.testTag("editor_toggle_explorer")
                ) {
                    Icon(Icons.Default.Menu, contentDescription = "File Explorer")
                }
                IconButton(onClick = { editorWebView?.evaluateJavascript("window.NexaEditor.undo();", null) }) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                }
                IconButton(onClick = { editorWebView?.evaluateJavascript("window.NexaEditor.redo();", null) }) {
                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                }
                IconButton(onClick = { showFindBar = !showFindBar }) {
                    Icon(Icons.Default.Search, contentDescription = "Find and Replace")
                }
                IconButton(onClick = { editorWebView?.evaluateJavascript("window.NexaEditor.formatCode();", null) }) {
                    Icon(Icons.Default.FormatAlignLeft, contentDescription = "Format Code")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showSplitPreview = !showSplitPreview }) {
                    Icon(
                        Icons.Default.VerticalSplit,
                        contentDescription = "Split Editor Preview",
                        tint = if (showSplitPreview) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = onSave,
                    modifier = Modifier.testTag("editor_save_button")
                ) {
                    Icon(Icons.Default.Save, contentDescription = "Save File", tint = EmeraldSuccess)
                }
                IconButton(
                    onClick = {
                        onSave()
                        onRunPreview()
                    },
                    modifier = Modifier.testTag("editor_run_preview")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Run Preview", tint = ElectricOrange)
                }
            }
        }

        // Open Tabs Strip
        if (openTabs.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(openTabs, key = { it.tabId }) { tab ->
                    val selected = tab.filePath == activeTabPath
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.surfaceContainerHigh
                                else MaterialTheme.colorScheme.surface
                            )
                            .border(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { onSelectTab(tab.filePath) }
                            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                    ) {
                        Text(
                            text = (if (tab.isDirty) "● " else "") + tab.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close tab",
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onCloseTab(tab) }
                        )
                    }
                }
            }
        }

        // Find & Replace Bar
        AnimatedVisibility(visible = showFindBar) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = findText,
                        onValueChange = {
                            findText = it
                            editorWebView?.evaluateJavascript("window.NexaEditor.setSearch(${JSONObject.quote(it)});", null)
                        },
                        placeholder = { Text("Find in file") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = replaceText,
                        onValueChange = { replaceText = it },
                        placeholder = { Text("Replace") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        editorWebView?.evaluateJavascript(
                            "window.NexaEditor.replaceAll(${JSONObject.quote(findText)}, ${JSONObject.quote(replaceText)});",
                            null
                        )
                    }) { Text("All") }
                    TextButton(onClick = { showGoToLineDialog = true }) { Text("Ln") }
                }
            }
        }

        // Main Split Workspace: Explorer Drawer + CodeMirror Engine (+ Optional Live Split Preview)
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isWide = maxWidth >= 700.dp

            Row(modifier = Modifier.fillMaxSize()) {
                // File Explorer Pane
                AnimatedVisibility(visible = showExplorer) {
                    Surface(
                        modifier = Modifier
                            .width(if (isWide) 260.dp else 230.dp)
                            .fillMaxHeight(),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp
                    ) {
                        Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    activeProject?.name ?: "Files",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Row {
                                    IconButton(onClick = { showNewFileDialog = true }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.Add, contentDescription = "New File", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { showNewFolderDialog = true }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.CreateNewFolder, contentDescription = "New Folder", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { importFileLauncher.launch(arrayOf("*/*")) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.FileUpload, contentDescription = "Import File", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { showProjectSearch = !showProjectSearch }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.Search, contentDescription = "Search Project", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))

                            if (showProjectSearch) {
                                OutlinedTextField(
                                    value = projectSearchQuery,
                                    onValueChange = {
                                        projectSearchQuery = it
                                        onProjectSearch(it)
                                    },
                                    placeholder = { Text("Search across project...") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(6.dp))
                                LazyColumn(modifier = Modifier.weight(1f)) {
                                    items(searchMatches) { m ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    onSelectTab(m.relativePath)
                                                    showExplorer = false
                                                }
                                                .padding(vertical = 6.dp)
                                        ) {
                                            Text("${m.relativePath}:${m.lineNumber}", style = MaterialTheme.typography.labelMedium, color = ElectricOrange)
                                            Text(m.linePreview, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            } else {
                                LazyColumn(modifier = Modifier.weight(1f)) {
                                    items(fileTree, key = { it.relativePath }) { node ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (!node.isDirectory) {
                                                        onSelectTab(node.relativePath)
                                                        if (!isWide) showExplorer = false
                                                    }
                                                }
                                                .padding(
                                                    start = (node.depth * 12 + 4).dp,
                                                    top = 6.dp,
                                                    bottom = 6.dp,
                                                    end = 4.dp
                                                ),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (node.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                                                contentDescription = null,
                                                tint = if (node.isDirectory) ElectricOrange else CyanInfo,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                node.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (node.isDirectory) {
                                                Icon(
                                                    Icons.Default.ContentPaste,
                                                    contentDescription = "Paste into folder",
                                                    modifier = Modifier
                                                        .size(15.dp)
                                                        .clickable { onPasteToFolder(node.relativePath) }
                                                )
                                            } else {
                                                Icon(
                                                    Icons.Default.ContentCopy,
                                                    contentDescription = "Copy",
                                                    modifier = Modifier
                                                        .size(14.dp)
                                                        .clickable { onCopyFile(node.relativePath) }
                                                )
                                            }
                                            Spacer(Modifier.width(6.dp))
                                            Icon(
                                                Icons.Default.DriveFileRenameOutline,
                                                contentDescription = "Rename",
                                                modifier = Modifier
                                                    .size(15.dp)
                                                    .clickable { renameTarget = node.relativePath }
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Delete",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier
                                                    .size(15.dp)
                                                    .clickable { onDeleteFile(node.relativePath) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // CodeMirror 6 WebView Surface
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (activeTabPath == null) {
                        NexaEmptyState(
                            icon = Icons.Default.Code,
                            title = "No File Open",
                            subtitle = "Open a file from the File Explorer or create a new one.",
                            actionLabel = "Open Explorer",
                            onAction = { showExplorer = true }
                        )
                    } else {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    this.settings.javaScriptEnabled = true
                                    this.settings.domStorageEnabled = true
                                    addJavascriptInterface(
                                        object {
                                            @JavascriptInterface
                                            fun onContentChanged(path: String, text: String) {
                                                post { onContentChanged(path, text) }
                                            }

                                            @JavascriptInterface
                                            fun onCursorChanged(line: Int, col: Int) {
                                                post { onCursorChanged(line, col) }
                                            }
                                        },
                                        "NexaBridge"
                                    )
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldInterceptRequest(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): WebResourceResponse? {
                                            val url = request?.url ?: return null
                                            if (url.host == "appassets.nexa.local") {
                                                val assetPath = url.path?.trimStart('/') ?: return null
                                                val ext = assetPath.substringAfterLast('.', "txt")
                                                return runCatching {
                                                    val stream = context.assets.open(assetPath)
                                                    WebResourceResponse(
                                                        LocalStaticHttpServer.guessMimeType(ext).substringBefore(";"),
                                                        "UTF-8",
                                                        stream
                                                    )
                                                }.getOrNull()
                                            }
                                            return super.shouldInterceptRequest(view, request)
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            editorReady = true
                                        }
                                    }
                                    loadUrl("https://appassets.nexa.local/editor/index.html")
                                    editorWebView = this
                                }
                            },
                            modifier = Modifier.fillMaxSize().testTag("codemirror_webview")
                        )
                    }
                }

                // Split Live Preview Pane
                if (showSplitPreview) {
                    HorizontalDivider(modifier = Modifier.width(1.dp).fillMaxHeight())
                    Box(modifier = Modifier.weight(0.9f).fillMaxHeight()) {
                        InternalPreviewWebView(
                            previewUrl = previewUrl,
                            phpRenderedHtml = phpRenderedHtml,
                            revision = previewRevision,
                            zoomPercent = 90,
                            onConsoleLog = { _, _, _ -> }
                        )
                    }
                }
            }
        }

        // Status + Developer Quick Symbol Accessory Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Ln ${cursorPosition.first}:${cursorPosition.second}",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricOrange,
                fontWeight = FontWeight.Bold
            )
            val snippets = listOf(
                "TAB" to "  ",
                "<" to "<",
                ">" to ">",
                "/" to "/",
                "{" to "{",
                "}" to "}",
                "(" to "(",
                ")" to ")",
                ";" to ";",
                "=" to "=",
                "$" to "$",
                "->" to "->",
                "<?php" to "<?php\n\n?>"
            )
            snippets.forEach { (label, code) ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.clickable {
                        editorWebView?.evaluateJavascript(
                            "window.NexaEditor.insertSnippet(${JSONObject.quote(code)});",
                            null
                        )
                    }
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.clickable {
                    editorWebView?.evaluateJavascript("window.NexaEditor.toggleComment();", null)
                }
            ) {
                Text("//", style = MaterialTheme.typography.labelMedium, color = ElectricOrange, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.clickable {
                    editorWebView?.evaluateJavascript("window.NexaEditor.triggerAutocomplete();", null)
                }
            ) {
                Text("AC", style = MaterialTheme.typography.labelMedium, color = ElectricOrange, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
    }

    if (showNewFileDialog) {
        var fileName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text("New File") },
            text = {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("Relative path (e.g. api/users.php)") },
                    singleLine = true
                )
            },
            confirmButton = {
                NexaPrimaryButton(text = "Create", onClick = {
                    if (fileName.isNotBlank()) onCreateFile(fileName)
                    showNewFileDialog = false
                })
            },
            dismissButton = { TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") } }
        )
    }

    if (showNewFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("Folder path (e.g. components)") },
                    singleLine = true
                )
            },
            confirmButton = {
                NexaPrimaryButton(text = "Create", onClick = {
                    if (folderName.isNotBlank()) onCreateFolder(folderName)
                    showNewFolderDialog = false
                })
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") } }
        )
    }

    if (renameTarget != null) {
        val target = renameTarget!!
        var newName by remember { mutableStateOf(target.substringAfterLast('/')) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename $target") },
            text = {
                OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true)
            },
            confirmButton = {
                NexaPrimaryButton(text = "Rename", onClick = {
                    onRenameFile(target, newName)
                    renameTarget = null
                })
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    if (showGoToLineDialog) {
        var lineStr by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showGoToLineDialog = false },
            title = { Text("Go to Line") },
            text = {
                OutlinedTextField(value = lineStr, onValueChange = { lineStr = it }, label = { Text("Line number") }, singleLine = true)
            },
            confirmButton = {
                NexaPrimaryButton(text = "Jump", onClick = {
                    val ln = lineStr.toIntOrNull() ?: 1
                    editorWebView?.evaluateJavascript("window.NexaEditor.goToLine($ln);", null)
                    showGoToLineDialog = false
                })
            },
            dismissButton = { TextButton(onClick = { showGoToLineDialog = false }) { Text("Cancel") } }
        )
    }
}
