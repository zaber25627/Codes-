package com.example.builder

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class CompatibilityReport(
    val projectName: String,
    val totalFiles: Int,
    val totalBytes: Long,
    val htmlCount: Int,
    val cssCount: Int,
    val jsCount: Int,
    val phpCount: Int,
    val assetCount: Int,
    val detectedLibraries: List<String>,
    val apiEndpoints: List<String>,
    val envVariables: List<String>,
    val requiresPhpBackend: Boolean,
    val requiresDatabase: Boolean,
    val usesAuthOrSessions: Boolean,
    val unsupportedBrowserFeatures: List<String>,
    val recommendedMode: String, // WEBVIEW, HYBRID, NATIVE_COMPOSE, CUSTOM
    val warnings: List<String>
)

class ProjectAnalyzer {

    suspend fun analyze(projectDir: File, projectName: String): CompatibilityReport =
        withContext(Dispatchers.IO) {
            var totalFiles = 0
            var totalBytes = 0L
            var htmlCount = 0
            var cssCount = 0
            var jsCount = 0
            var phpCount = 0
            var assetCount = 0

            val libraries = linkedSetOf<String>()
            val endpoints = linkedSetOf<String>()
            val envVars = linkedSetOf<String>()
            val unsupported = linkedSetOf<String>()
            val warnings = mutableListOf<String>()
            var usesSessions = false
            var usesDb = false

            val fetchRegex = Regex("""(?:fetch|axios\.(?:get|post|put|delete)|open\()\s*\(\s*['"`]([^'"`]+)['"`]""")
            val formRegex = Regex("""<form[^>]*action\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
            val cdnRegex = Regex("""https?://[^\s"'<>]+\.(?:js|css)""")

            projectDir.walkTopDown().forEach { file ->
                if (!file.isFile) return@forEach
                val rel = file.relativeTo(projectDir).path.replace(File.separatorChar, '/')
                if (rel.startsWith(".nexa/") || rel.startsWith(".git/")) return@forEach

                totalFiles++
                totalBytes += file.length()
                val ext = file.extension.lowercase()

                when (ext) {
                    "html", "htm" -> htmlCount++
                    "css", "scss" -> cssCount++
                    "js", "mjs", "ts", "tsx", "jsx" -> jsCount++
                    "php" -> phpCount++
                    "png", "jpg", "jpeg", "webp", "svg", "woff", "woff2", "ttf", "json" -> assetCount++
                    "sql", "sqlite", "db" -> usesDb = true
                }

                if (file.name == ".env") {
                    file.readLines().forEach { line ->
                        val t = line.trim()
                        if (t.isNotEmpty() && !t.startsWith("#") && t.contains("=")) {
                            envVars.add(t.substringBefore("=").trim())
                        }
                    }
                }

                if (file.length() <= 512_000 && ext in setOf("html", "htm", "js", "ts", "tsx", "jsx", "php", "css")) {
                    val content = runCatching { file.readText() }.getOrDefault("")
                    fetchRegex.findAll(content).forEach { endpoints.add(it.groupValues[1]) }
                    formRegex.findAll(content).forEach { endpoints.add(it.groupValues[1]) }
                    cdnRegex.findAll(content).forEach { libraries.add(it.value.substringAfterLast('/').substringBefore('?')) }

                    if (content.contains("session_start", true) || content.contains("localStorage") || content.contains("document.cookie")) {
                        usesSessions = true
                    }
                    if (content.contains("PDO(") || content.contains("mysqli") || content.contains("sqlite")) {
                        usesDb = true
                    }
                    if (content.contains("navigator.mediaDevices") || content.contains("getUserMedia")) {
                        unsupported.add("WebRTC getUserMedia (requires explicit Android CAMERA/AUDIO permission opt-in)")
                    }
                    if (content.contains("navigator.usb") || content.contains("navigator.serial")) {
                        unsupported.add("WebUSB / WebSerial (unsupported in standard Android WebView)")
                    }
                    if (content.contains("window.open(")) {
                        unsupported.add("Popups via window.open (routed inside single-window WebView)")
                    }
                }
            }

            val requiresPhp = phpCount > 0
            if (requiresPhp) {
                warnings.add("PHP backend detected ($phpCount file(s)). PHP scripts will NOT run offline inside a WebView APK without configuring an external PHP server URL or Hybrid backend.")
            }
            if (libraries.isNotEmpty()) {
                warnings.add("External CDN scripts detected (${libraries.size}). Enable offline asset caching or bundle locally for airplane-mode reliability.")
            }
            if (totalFiles == 0) {
                warnings.add("Project directory has no files yet.")
            }

            val recommended = when {
                requiresPhp || endpoints.isNotEmpty() -> "HYBRID"
                jsCount > 0 && htmlCount == 0 -> "NATIVE_COMPOSE"
                else -> "WEBVIEW"
            }

            CompatibilityReport(
                projectName = projectName,
                totalFiles = totalFiles,
                totalBytes = totalBytes,
                htmlCount = htmlCount,
                cssCount = cssCount,
                jsCount = jsCount,
                phpCount = phpCount,
                assetCount = assetCount,
                detectedLibraries = libraries.toList(),
                apiEndpoints = endpoints.toList(),
                envVariables = envVars.toList(),
                requiresPhpBackend = requiresPhp,
                requiresDatabase = usesDb,
                usesAuthOrSessions = usesSessions,
                unsupportedBrowserFeatures = unsupported.toList(),
                recommendedMode = recommended,
                warnings = warnings
            )
        }
}
