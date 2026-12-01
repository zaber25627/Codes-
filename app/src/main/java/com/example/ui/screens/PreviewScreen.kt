package com.example.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.local.ProjectEntity
import com.example.runtime.HttpTrafficEntry
import com.example.runtime.PhpEngineState
import com.example.ui.components.NexaCard
import com.example.ui.components.NexaPrimaryButton
import com.example.ui.components.NexaStatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldSuccess
import com.example.viewmodel.ConsoleLogEntry
import com.example.viewmodel.ViewportPreset

@Composable
fun PreviewScreen(
    activeProject: ProjectEntity?,
    previewUrl: String,
    phpRenderedHtml: String?,
    phpState: PhpEngineState,
    phpLogs: List<String>,
    httpTraffic: List<HttpTrafficEntry>,
    consoleLogs: List<ConsoleLogEntry>,
    viewportPreset: ViewportPreset,
    isLandscape: Boolean,
    zoomPercent: Int,
    revision: Int,
    onRefresh: () -> Unit,
    onSelectViewport: (ViewportPreset) -> Unit,
    onToggleOrientation: () -> Unit,
    onZoomChange: (Int) -> Unit,
    onStartPhpServer: () -> Unit,
    onConsoleLog: (String, String, String) -> Unit,
    onClearConsole: () -> Unit,
    modifier: Modifier = Modifier
) {
    var fullscreen by remember { mutableStateOf(false) }
    var showDevTools by remember { mutableStateOf(false) }
    var devToolsTab by remember { mutableIntStateOf(0) }

    Column(modifier = modifier.fillMaxSize()) {
        if (!fullscreen) {
            // Top Preview Control Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        activeProject?.name ?: "Preview",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (phpRenderedHtml != null) "PHP Rendered Output" else previewUrl.ifBlank { "about:blank" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefresh, modifier = Modifier.testTag("preview_refresh_button")) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh Preview")
                    }
                    IconButton(onClick = onToggleOrientation) {
                        Icon(Icons.Default.ScreenRotation, contentDescription = "Toggle Orientation")
                    }
                    IconButton(onClick = { showDevTools = !showDevTools }, modifier = Modifier.testTag("preview_devtools_toggle")) {
                        Icon(
                            Icons.Default.BugReport,
                            contentDescription = "Toggle DevTools",
                            tint = if (showDevTools) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = { fullscreen = true }) {
                        Icon(Icons.Default.Fullscreen, contentDescription = "Fullscreen Preview")
                    }
                }
            }

            // Viewport & Zoom Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ViewportPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = viewportPreset == preset,
                        onClick = { onSelectViewport(preset) },
                        label = { Text(preset.label) }
                    )
                }
                IconButton(onClick = { onZoomChange(zoomPercent - 15) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ZoomOut, contentDescription = "Zoom Out", modifier = Modifier.size(18.dp))
                }
                Text("$zoomPercent%", style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = { onZoomChange(zoomPercent + 15) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ZoomIn, contentDescription = "Zoom In", modifier = Modifier.size(18.dp))
                }
            }
        }

        // PHP Not-Configured Banner (Never fake PHP in WebView!)
        if (activeProject?.frameworkType == "PHP_APP" && phpState is PhpEngineState.NotConfigured) {
            NexaCard(modifier = Modifier.fillMaxWidth().padding(10.dp), highlighted = true) {
                Text("Real PHP Execution Setup", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    phpState.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NexaPrimaryButton(text = "Retry PHP Probe", icon = Icons.Default.PlayArrow, onClick = onStartPhpServer)
                }
            }
        }

        // Main Camera-Safe WebView Viewport Container
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF05070B)),
            contentAlignment = Alignment.Center
        ) {
            val targetW = when {
                viewportPreset == ViewportPreset.FULL -> maxWidth
                isLandscape -> minOf(maxWidth, viewportPreset.heightDp.dp)
                else -> minOf(maxWidth, viewportPreset.widthDp.dp)
            }
            val targetH = when {
                viewportPreset == ViewportPreset.FULL -> maxHeight
                isLandscape -> minOf(maxHeight, viewportPreset.widthDp.dp)
                else -> minOf(maxHeight, viewportPreset.heightDp.dp)
            }

            Box(
                modifier = Modifier
                    .width(targetW)
                    .height(targetH)
                    .clip(RoundedCornerShape(if (viewportPreset == ViewportPreset.FULL) 0.dp else 12.dp))
                    .border(
                        width = if (viewportPreset == ViewportPreset.FULL) 0.dp else 1.dp,
                        color = MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(12.dp)
                    )
            ) {
                InternalPreviewWebView(
                    previewUrl = previewUrl,
                    phpRenderedHtml = phpRenderedHtml,
                    revision = revision,
                    zoomPercent = zoomPercent,
                    onConsoleLog = onConsoleLog
                )
                if (fullscreen) {
                    IconButton(
                        onClick = { fullscreen = false },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50))
                    ) {
                        Icon(Icons.Default.FullscreenExit, contentDescription = "Exit Fullscreen", tint = Color.White)
                    }
                }
            }
        }

        // Expandable DevTools Drawer (Console / Network / PHP Logs / Cookies)
        AnimatedVisibility(visible = showDevTools && !fullscreen) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TabRow(selectedTabIndex = devToolsTab, modifier = Modifier.weight(1f)) {
                            Tab(selected = devToolsTab == 0, onClick = { devToolsTab = 0 }, text = { Text("Console (${consoleLogs.size})") })
                            Tab(selected = devToolsTab == 1, onClick = { devToolsTab = 1 }, text = { Text("Network (${httpTraffic.size})") })
                            Tab(selected = devToolsTab == 2, onClick = { devToolsTab = 2 }, text = { Text("PHP Logs") })
                            Tab(selected = devToolsTab == 3, onClick = { devToolsTab = 3 }, text = { Text("Cookies") })
                        }
                        if (devToolsTab == 0) {
                            TextButton(onClick = onClearConsole) { Text("Clear") }
                        }
                        IconButton(onClick = { showDevTools = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Close DevTools")
                        }
                    }

                    when (devToolsTab) {
                        0 -> LazyColumn(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                            items(consoleLogs, key = { it.id }) { entry ->
                                val col = when (entry.level) {
                                    "ERROR" -> CrimsonDanger
                                    "WARN" -> AmberWarning
                                    else -> EmeraldSuccess
                                }
                                Text(
                                    "[${entry.level}] ${entry.message} (${entry.source})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = col,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                        }
                        1 -> LazyColumn(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                            items(httpTraffic, key = { it.id }) { req ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${req.method} ${req.path}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), maxLines = 1)
                                    NexaStatusPill(
                                        label = "${req.statusCode} · ${req.durationMs}ms",
                                        color = if (req.statusCode < 400) EmeraldSuccess else CrimsonDanger
                                    )
                                }
                            }
                        }
                        2 -> LazyColumn(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                            items(phpLogs) { line ->
                                Text(line, style = MaterialTheme.typography.labelMedium, color = CyanInfo)
                            }
                        }
                        3 -> {
                            val cookieValue = remember(previewUrl, revision) {
                                runCatching { CookieManager.getInstance().getCookie(previewUrl) }.getOrNull().orEmpty()
                            }
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Cookie Jar ($previewUrl)", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    cookieValue.ifBlank { "No cookies stored for current origin." },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Hardened Internal WebView Preview:
 * - Strictly renders inside the app's WebView (never opens external browser or camera intents).
 * - File inputs route exclusively via SAF OpenMultipleDocuments.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InternalPreviewWebView(
    previewUrl: String,
    phpRenderedHtml: String?,
    revision: Int,
    zoomPercent: Int,
    onConsoleLog: (String, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val safPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        pendingFileCallback?.onReceiveValue(uris.toTypedArray())
        pendingFileCallback = null
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(previewUrl, phpRenderedHtml, revision, zoomPercent) {
        val wv = webViewRef ?: return@LaunchedEffect
        wv.settings.textZoom = zoomPercent
        if (phpRenderedHtml != null) {
            wv.loadDataWithBaseURL(previewUrl.ifBlank { "http://127.0.0.1/" }, phpRenderedHtml, "text/html", "UTF-8", null)
        } else if (previewUrl.isNotBlank()) {
            wv.loadUrl(previewUrl)
        }
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    setSupportZoom(true)
                    builtInZoomControls = true
                    displayZoomControls = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    textZoom = zoomPercent
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val uri = request?.url ?: return true
                        val scheme = uri.scheme?.lowercase().orEmpty()
                        // Strictly block external intent/camera/market/tel redirects inside preview
                        return scheme != "http" && scheme != "https"
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        onConsoleLog("ERROR", error?.description?.toString() ?: "Load error", request?.url?.toString() ?: "WebView")
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                        consoleMessage?.let {
                            val lvl = when (it.messageLevel()) {
                                ConsoleMessage.MessageLevel.ERROR -> "ERROR"
                                ConsoleMessage.MessageLevel.WARNING -> "WARN"
                                else -> "LOG"
                            }
                            onConsoleLog(lvl, it.message(), "${it.sourceId().substringAfterLast('/')}:${it.lineNumber()}")
                        }
                        return true
                    }

                    override fun onShowFileChooser(
                        webView: WebView?,
                        filePathCallback: ValueCallback<Array<Uri>>?,
                        fileChooserParams: FileChooserParams?
                    ): Boolean {
                        // Never launch camera; always route to Storage Access Framework document picker
                        pendingFileCallback?.onReceiveValue(null)
                        pendingFileCallback = filePathCallback
                        safPicker.launch(arrayOf("*/*"))
                        return true
                    }
                }
                if (phpRenderedHtml != null) {
                    loadDataWithBaseURL(previewUrl.ifBlank { "http://127.0.0.1/" }, phpRenderedHtml, "text/html", "UTF-8", null)
                } else if (previewUrl.isNotBlank()) {
                    loadUrl(previewUrl)
                }
                webViewRef = this
            }
        },
        modifier = modifier.fillMaxSize().testTag("preview_webview")
    )
}
