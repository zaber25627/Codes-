package com.example.builder

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class AppBuildConfig(
    val appName: String,
    val packageId: String,
    val versionCode: Int = 1,
    val versionName: String = "1.0.0",
    val minSdk: Int = 24,
    val targetSdk: Int = 36,
    val buildMode: String = "WEBVIEW", // WEBVIEW, HYBRID, NATIVE_COMPOSE, CUSTOM
    val artifactType: String = "RELEASE_APK", // DEBUG_APK, RELEASE_APK, AAB, GRADLE_SOURCE
    val primaryColorHex: String = "#FF7A18",
    val backgroundColorHex: String = "#080B10",
    val fullscreen: Boolean = false,
    val pullToRefresh: Boolean = true,
    val enableZoom: Boolean = false,
    val orientation: String = "UNSPECIFIED", // UNSPECIFIED, PORTRAIT, LANDSCAPE
    val offlineCache: Boolean = true,
    val phpRemoteBackendUrl: String = "",
    val enableCameraPermission: Boolean = false,
    val enableLocationPermission: Boolean = false,
    val signingKeyAlias: String = "",
    val keystoreFileName: String = ""
)

data class QaCheckItem(
    val title: String,
    val passed: Boolean,
    val detail: String
)

data class ReleaseReadinessReport(
    val checks: List<QaCheckItem>,
    val overallReady: Boolean
)

data class CloudBuildJobResponse(
    val jobId: String,
    val status: String,
    val logs: String,
    val downloadUrl: String?
)

class GradleProjectGenerator(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
) {
    fun runQaChecks(config: AppBuildConfig, report: CompatibilityReport): ReleaseReadinessReport {
        val pkgValid = Regex("""^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*){1,6}$""").matches(config.packageId.trim())
        val nameValid = config.appName.trim().length in 1..30
        val versionValid = config.versionCode >= 1 && config.versionName.isNotBlank()
        val phpSatisfied = !report.requiresPhpBackend || config.phpRemoteBackendUrl.startsWith("https://") || config.phpRemoteBackendUrl.startsWith("http://")
        val signingReady = config.artifactType == "DEBUG_APK" || config.artifactType == "GRADLE_SOURCE" || config.signingKeyAlias.isNotBlank()

        val checks = listOf(
            QaCheckItem("Package ID Format", pkgValid, if (pkgValid) config.packageId else "Use reverse-DNS lowercase format (e.g. com.studio.myapp)"),
            QaCheckItem("Play App Name Limit (<=30 chars)", nameValid, "${config.appName.trim().length}/30 chars"),
            QaCheckItem("Version Management", versionValid, "versionCode ${config.versionCode} (${config.versionName})"),
            QaCheckItem("Least-Privilege Permissions", !config.enableCameraPermission && !config.enableLocationPermission, if (!config.enableCameraPermission && !config.enableLocationPermission) "Zero sensitive hardware permissions requested" else "Sensitive permissions explicitly opted in"),
            QaCheckItem("PHP Backend Connectivity", phpSatisfied, if (report.requiresPhpBackend) (if (phpSatisfied) "Remote PHP backend configured" else "PHP detected: configure remote PHP URL before releasing") else "Static HTML/JS/CSS project"),
            QaCheckItem("Release Signing Configuration", signingReady, if (signingReady) "Signing ready (${config.signingKeyAlias.ifBlank { "Debug/Source" }})" else "Select or generate a signing keystore for Release APK/AAB")
        )
        return ReleaseReadinessReport(
            checks = checks,
            overallReady = checks.take(3).all { it.passed } && phpSatisfied && signingReady
        )
    }

    suspend fun generateGradleWorkspace(
        sourceWebDir: File,
        outputProjectDir: File,
        config: AppBuildConfig
    ): File = withContext(Dispatchers.IO) {
        if (outputProjectDir.exists()) outputProjectDir.deleteRecursively()
        outputProjectDir.mkdirs()

        val pkgPath = config.packageId.replace('.', '/')
        val appDir = File(outputProjectDir, "app").apply { mkdirs() }
        val javaDir = File(appDir, "src/main/java/$pkgPath").apply { mkdirs() }
        val resValuesDir = File(appDir, "src/main/res/values").apply { mkdirs() }
        val resXmlDir = File(appDir, "src/main/res/xml").apply { mkdirs() }
        val assetsWwwDir = File(appDir, "src/main/assets/www").apply { mkdirs() }

        // Copy web assets into app/src/main/assets/www
        sourceWebDir.walkTopDown().forEach { f ->
            if (f.isFile) {
                val rel = f.relativeTo(sourceWebDir).path.replace(File.separatorChar, '/')
                if (!rel.startsWith(".nexa/") && !rel.startsWith(".git/") && !rel.endsWith(".php")) {
                    val dest = File(assetsWwwDir, rel)
                    dest.parentFile?.mkdirs()
                    f.copyTo(dest, overwrite = true)
                }
            }
        }

        File(outputProjectDir, "settings.gradle.kts").writeText(
            """pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "${config.appName.replace("\"", "")}"
include(":app")
"""
        )

        File(outputProjectDir, "build.gradle.kts").writeText(
            """plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
}
"""
        )

        val signingBlock = if (config.signingKeyAlias.isNotBlank()) {
            """    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("KEYSTORE_PATH") ?: "${config.keystoreFileName}")
            storePassword = System.getenv("STORE_PASSWORD")
            keyAlias = "${config.signingKeyAlias}"
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }
"""
        } else ""

        File(appDir, "build.gradle.kts").writeText(
            """plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "${config.packageId}"
    compileSdk = ${config.targetSdk}

    defaultConfig {
        applicationId = "${config.packageId}"
        minSdk = ${config.minSdk}
        targetSdk = ${config.targetSdk}
        versionCode = ${config.versionCode}
        versionName = "${config.versionName}"
        buildConfigField("String", "PHP_BACKEND_URL", "\"${config.phpRemoteBackendUrl}\"")
    }

$signingBlock
    buildTypes {
        release {
            isMinifyEnabled = true
            ${if (config.signingKeyAlias.isNotBlank()) "signingConfig = signingConfigs.getByName(\"release\")" else ""}
        }
    }
    buildFeatures {
        buildConfig = true
        ${if (config.buildMode == "NATIVE_COMPOSE") "compose = true" else ""}
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.webkit:webkit:1.12.1")
}
"""
        )

        val permissionsXml = buildString {
            appendLine("""    <uses-permission android:name="android.permission.INTERNET" />""")
            appendLine("""    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />""")
            if (config.enableCameraPermission) {
                appendLine("""    <uses-permission android:name="android.permission.CAMERA" />""")
            }
            if (config.enableLocationPermission) {
                appendLine("""    <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />""")
            }
        }

        val screenOrientationAttr = when (config.orientation) {
            "PORTRAIT" -> """android:screenOrientation="portrait""""
            "LANDSCAPE" -> """android:screenOrientation="landscape""""
            else -> ""
        }

        File(appDir, "src/main/AndroidManifest.xml").writeText(
            """<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
$permissionsXml
    <application
        android:allowBackup="true"
        android:label="@string/app_name"
        android:supportsRtl="true"
        android:theme="@style/Theme.AppCompat.DayNight.NoActionBar">
        <activity
            android:name=".MainActivity"
            android:exported="true"
            $screenOrientationAttr>
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
"""
        )

        File(resValuesDir, "strings.xml").writeText(
            """<resources>
    <string name="app_name">${config.appName.replace("<", "").replace(">", "")}</string>
</resources>
"""
        )

        File(resValuesDir, "colors.xml").writeText(
            """<resources>
    <color name="nexa_primary">${config.primaryColorHex}</color>
    <color name="nexa_background">${config.backgroundColorHex}</color>
</resources>
"""
        )

        File(resXmlDir, "keep_rules.xml").writeText("""<resources/>""")

        val startUrl = if (config.buildMode == "HYBRID" && config.phpRemoteBackendUrl.isNotBlank()) {
            config.phpRemoteBackendUrl
        } else {
            "https://appassets.androidplatform.net/assets/www/index.html"
        }

        File(javaDir, "MainActivity.kt").writeText(
            """package ${config.packageId}

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.WebViewAssetLoader

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        fileUploadCallback?.onReceiveValue(uris.toTypedArray())
        fileUploadCallback = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val swipe = SwipeRefreshLayout(this).apply {
            isEnabled = ${config.pullToRefresh}
        }
        webView = WebView(this)
        swipe.addView(webView)
        setContentView(swipe)

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        CookieManager.getInstance().setAcceptCookie(true)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportZoom(${config.enableZoom})
            builtInZoomControls = ${config.enableZoom}
            displayZoomControls = false
            cacheMode = ${if (config.offlineCache) "WebSettings.LOAD_DEFAULT" else "WebSettings.LOAD_NO_CACHE"}
        }
        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun getPlatform(): String = "Android-${config.buildMode}"
        }, "NexaNative")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                assetLoader.shouldInterceptRequest(request.url)

            override fun onPageFinished(view: WebView?, url: String?) {
                swipe.isRefreshing = false
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                fileUploadCallback?.onReceiveValue(null)
                fileUploadCallback = filePathCallback
                fileChooserLauncher.launch(arrayOf("*/*"))
                return true
            }
        }

        swipe.setOnRefreshListener { webView.reload() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })
        webView.loadUrl("$startUrl")
    }
}
"""
        )
        outputProjectDir
    }

    suspend fun zipDirectory(sourceDir: File, destZip: File): File = withContext(Dispatchers.IO) {
        destZip.parentFile?.mkdirs()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(destZip))).use { zos ->
            sourceDir.walkTopDown().forEach { f ->
                if (f.canonicalFile == sourceDir.canonicalFile) return@forEach
                val rel = f.relativeTo(sourceDir).path.replace(File.separatorChar, '/')
                if (f.isDirectory) {
                    zos.putNextEntry(ZipEntry("$rel/"))
                    zos.closeEntry()
                } else {
                    zos.putNextEntry(ZipEntry(rel))
                    FileInputStream(f).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
        }
        destZip
    }

    suspend fun dispatchCloudBuild(
        workerUrl: String,
        gradleBundleZip: File,
        config: AppBuildConfig,
        authToken: String?
    ): Result<CloudBuildJobResponse> = withContext(Dispatchers.IO) {
        try {
            val clean = workerUrl.trim().trimEnd('/')
            require(clean.startsWith("https://")) { "Cloud Build Worker URL must use HTTPS" }
            val meta = JSONObject().apply {
                put("appName", config.appName)
                put("packageId", config.packageId)
                put("versionCode", config.versionCode)
                put("versionName", config.versionName)
                put("artifactType", config.artifactType)
                put("buildMode", config.buildMode)
            }.toString()
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("metadata", meta)
                .addFormDataPart(
                    "workspace",
                    gradleBundleZip.name,
                    gradleBundleZip.readBytes().toRequestBody("application/zip".toMediaType())
                )
                .build()
            val req = Request.Builder().url("$clean/builds").post(body).apply {
                if (!authToken.isNullOrBlank()) header("Authorization", "Bearer $authToken")
            }.build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Cloud Build Worker HTTP ${resp.code}: $raw"))
                }
                val json = JSONObject(raw)
                Result.success(
                    CloudBuildJobResponse(
                        jobId = json.optString("jobId", "job"),
                        status = json.optString("status", "QUEUED"),
                        logs = json.optString("logs", ""),
                        downloadUrl = json.optString("downloadUrl", "").ifBlank { null }
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
