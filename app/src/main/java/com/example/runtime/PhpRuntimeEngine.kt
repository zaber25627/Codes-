package com.example.runtime

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

sealed interface PhpEngineState {
    data object Stopped : PhpEngineState
    data class RunningLocal(val port: Int, val phpVersion: String, val abi: String) : PhpEngineState
    data class ConnectedRemote(val endpoint: String, val phpVersion: String) : PhpEngineState
    data class NotConfigured(val reason: String, val supportedAbis: String) : PhpEngineState
    data class Error(val message: String) : PhpEngineState
}

data class PhpHttpRequest(
    val method: String = "GET",
    val path: String = "/index.php",
    val queryString: String = "",
    val headers: Map<String, String> = emptyMap(),
    val formBody: Map<String, String> = emptyMap(),
    val rawBody: ByteArray? = null,
    val cookies: String = ""
)

data class PhpExecutionResult(
    val statusCode: Int,
    val headers: Map<String, String>,
    val setCookies: List<String>,
    val bodyBytes: ByteArray,
    val phpErrors: List<String>,
    val executionTimeMs: Long,
    val backendLabel: String
)

data class PhpCliResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val backendLabel: String
)

interface PhpRuntimeEngine {
    val state: StateFlow<PhpEngineState>
    val serverLogs: StateFlow<List<String>>
    suspend fun start(projectDir: File, port: Int, docRoot: String, remoteUrl: String?, authToken: String?): PhpEngineState
    suspend fun stop()
    suspend fun executeHttp(projectDir: File, request: PhpHttpRequest, remoteUrl: String?, authToken: String?): Result<PhpExecutionResult>
    suspend fun executeCli(projectDir: File, arguments: List<String>, remoteUrl: String?, authToken: String?): Result<PhpCliResult>
}

class HybridPhpRuntimeEngine(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) : PhpRuntimeEngine {

    private val _state = MutableStateFlow<PhpEngineState>(PhpEngineState.Stopped)
    override val state: StateFlow<PhpEngineState> = _state.asStateFlow()

    private val _serverLogs = MutableStateFlow<List<String>>(emptyList())
    override val serverLogs: StateFlow<List<String>> = _serverLogs.asStateFlow()

    private var localProcess: Process? = null
    private var localPort: Int? = null

    private fun appendLog(line: String) {
        val current = _serverLogs.value.toMutableList()
        current.add(line)
        if (current.size > 250) {
            _serverLogs.value = current.takeLast(250)
        } else {
            _serverLogs.value = current
        }
    }

    fun clearLogs() {
        _serverLogs.value = emptyList()
    }

    fun detectLocalPhpBinary(): File? {
        val candidates = listOf(
            File(context.applicationInfo.nativeLibraryDir, "libphp.so"),
            File(context.filesDir, "bin/php")
        )
        return candidates.firstOrNull { it.exists() && it.canExecute() }
    }

    private fun loadProjectEnv(projectDir: File): Map<String, String> {
        val envFile = File(projectDir, ".env")
        if (!envFile.exists()) return emptyMap()
        val map = mutableMapOf<String, String>()
        envFile.readLines().forEach { raw ->
            val line = raw.trim()
            if (line.isNotEmpty() && !line.startsWith("#") && line.contains("=")) {
                val key = line.substringBefore("=").trim()
                val value = line.substringAfter("=").trim().trim('"').trim('\'')
                if (key.isNotEmpty()) map[key] = value
            }
        }
        return map
    }

    override suspend fun start(
        projectDir: File,
        port: Int,
        docRoot: String,
        remoteUrl: String?,
        authToken: String?
    ): PhpEngineState = withContext(Dispatchers.IO) {
        stop()
        val abis = Build.SUPPORTED_ABIS.joinToString(", ")
        val localBin = detectLocalPhpBinary()
        if (localBin != null) {
            return@withContext try {
                val resolvedRoot = File(projectDir, docRoot).canonicalFile
                val pb = ProcessBuilder(
                    localBin.absolutePath,
                    "-S",
                    "127.0.0.1:$port",
                    "-t",
                    resolvedRoot.absolutePath
                )
                pb.directory(resolvedRoot)
                pb.environment().putAll(loadProjectEnv(projectDir))
                pb.redirectErrorStream(true)
                val proc = pb.start()
                localProcess = proc
                localPort = port
                appendLog("[PHP Local] Started ${localBin.name} on 127.0.0.1:$port ($abis)")
                Thread {
                    runCatching {
                        BufferedReader(InputStreamReader(proc.inputStream)).useLines { lines ->
                            lines.forEach { appendLog("[PHP] $it") }
                        }
                    }
                }.start()
                val version = runCatching {
                    val vProc = ProcessBuilder(localBin.absolutePath, "-r", "echo PHP_VERSION;").start()
                    vProc.inputStream.bufferedReader().readText().trim().ifBlank { "8.x" }
                }.getOrDefault("8.x")
                val running = PhpEngineState.RunningLocal(port, version, abis)
                _state.value = running
                running
            } catch (e: Exception) {
                appendLog("[PHP Local Error] ${e.message}")
                val err = PhpEngineState.Error("Failed to start local PHP process: ${e.message}")
                _state.value = err
                err
            }
        }

        val cleanRemote = remoteUrl?.trim()?.trimEnd('/')
        if (!cleanRemote.isNullOrBlank()) {
            return@withContext try {
                val reqBuilder = Request.Builder()
                    .url("$cleanRemote/health")
                    .get()
                if (!authToken.isNullOrBlank()) {
                    reqBuilder.header("Authorization", "Bearer $authToken")
                }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val msg = "Remote PHP runner returned HTTP ${resp.code}"
                        appendLog("[PHP Remote] $msg")
                        PhpEngineState.Error(msg).also { _state.value = it }
                    } else {
                        val ver = runCatching { JSONObject(bodyStr).optString("phpVersion", "8.x") }
                            .getOrDefault("8.x")
                        appendLog("[PHP Remote] Connected to $cleanRemote (PHP $ver)")
                        PhpEngineState.ConnectedRemote(cleanRemote, ver).also { _state.value = it }
                    }
                }
            } catch (e: Exception) {
                appendLog("[PHP Remote Error] ${e.message}")
                PhpEngineState.Error("Remote PHP runner unreachable: ${e.message}").also { _state.value = it }
            }
        }

        val notConfigured = PhpEngineState.NotConfigured(
            reason = "No bundled PHP binary found on device ($abis) and no Remote Isolated PHP Runner URL configured.",
            supportedAbis = abis
        )
        appendLog("[PHP Info] ${notConfigured.reason}")
        _state.value = notConfigured
        notConfigured
    }

    override suspend fun stop() = withContext(Dispatchers.IO) {
        runCatching { localProcess?.destroy() }
        localProcess = null
        localPort = null
        _state.value = PhpEngineState.Stopped
        appendLog("[PHP] Server stopped")
    }

    override suspend fun executeHttp(
        projectDir: File,
        request: PhpHttpRequest,
        remoteUrl: String?,
        authToken: String?
    ): Result<PhpExecutionResult> = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val port = localPort
        if (localProcess != null && port != null) {
            return@withContext try {
                val querySuffix = if (request.queryString.isNotBlank()) "?${request.queryString}" else ""
                val cleanPath = if (request.path.startsWith("/")) request.path else "/${request.path}"
                val url = "http://127.0.0.1:$port$cleanPath$querySuffix"
                val builder = Request.Builder().url(url)
                if (request.cookies.isNotBlank()) builder.header("Cookie", request.cookies)
                request.headers.forEach { (k, v) -> builder.header(k, v) }

                if (request.method.equals("POST", ignoreCase = true)) {
                    val body = if (request.rawBody != null) {
                        request.rawBody.toRequestBody("application/octet-stream".toMediaType())
                    } else {
                        val formBuilder = okhttp3.FormBody.Builder()
                        request.formBody.forEach { (k, v) -> formBuilder.add(k, v) }
                        formBuilder.build()
                    }
                    builder.post(body)
                } else {
                    builder.get()
                }

                httpClient.newCall(builder.build()).execute().use { resp ->
                    val bytes = resp.body?.bytes() ?: ByteArray(0)
                    val headersMap = resp.headers.names().associateWith { resp.header(it).orEmpty() }
                    val setCookies = resp.headers("Set-Cookie")
                    Result.success(
                        PhpExecutionResult(
                            statusCode = resp.code,
                            headers = headersMap,
                            setCookies = setCookies,
                            bodyBytes = bytes,
                            phpErrors = emptyList(),
                            executionTimeMs = System.currentTimeMillis() - startTime,
                            backendLabel = "Local PHP ($port)"
                        )
                    )
                }
            } catch (e: Exception) {
                appendLog("[PHP Local Request Error] ${e.message}")
                Result.failure(e)
            }
        }

        val cleanRemote = remoteUrl?.trim()?.trimEnd('/')
        if (cleanRemote.isNullOrBlank()) {
            return@withContext Result.failure(
                IllegalStateException(
                    "PHP execution requires either an ARM64/x86_64 bundled PHP binary or a configured Remote Isolated PHP Runner URL in Settings / Tools."
                )
            )
        }

        try {
            val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("method", request.method)
                .addFormDataPart("path", request.path)
                .addFormDataPart("query", request.queryString)
                .addFormDataPart("cookies", request.cookies)
                .addFormDataPart("env", JSONObject(loadProjectEnv(projectDir)).toString())
                .addFormDataPart("form", JSONObject(request.formBody).toString())

            // Attach project PHP/asset files up to safe workspace limit
            projectDir.walkTopDown().forEach { f ->
                if (f.isFile && !f.absolutePath.contains(".nexa") && !f.absolutePath.contains(".git") && f.length() <= 512_000) {
                    val rel = f.relativeTo(projectDir).path.replace(File.separatorChar, '/')
                    multipart.addFormDataPart(
                        "files[$rel]",
                        rel,
                        f.readBytes().toRequestBody("application/octet-stream".toMediaType())
                    )
                }
            }

            val reqBuilder = Request.Builder()
                .url("$cleanRemote/execute")
                .post(multipart.build())
            if (!authToken.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer $authToken")
            }

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Remote PHP runner error HTTP ${resp.code}: $raw"))
                }
                val json = JSONObject(raw)
                val status = json.optInt("statusCode", 200)
                val htmlBody = json.optString("body", "")
                val errorsArr = json.optJSONArray("errors")
                val errors = buildList {
                    if (errorsArr != null) {
                        for (i in 0 until errorsArr.length()) add(errorsArr.getString(i))
                    }
                }
                errors.forEach { appendLog("[PHP Remote Error] $it") }
                Result.success(
                    PhpExecutionResult(
                        statusCode = status,
                        headers = mapOf("Content-Type" to json.optString("contentType", "text/html; charset=UTF-8")),
                        setCookies = emptyList(),
                        bodyBytes = htmlBody.toByteArray(Charsets.UTF_8),
                        phpErrors = errors,
                        executionTimeMs = System.currentTimeMillis() - startTime,
                        backendLabel = "Remote PHP 8.x Sandbox"
                    )
                )
            }
        } catch (e: Exception) {
            appendLog("[PHP Remote Request Error] ${e.message}")
            Result.failure(e)
        }
    }

    override suspend fun executeCli(
        projectDir: File,
        arguments: List<String>,
        remoteUrl: String?,
        authToken: String?
    ): Result<PhpCliResult> = withContext(Dispatchers.IO) {
        val localBin = detectLocalPhpBinary()
        if (localBin != null) {
            return@withContext try {
                val pb = ProcessBuilder(listOf(localBin.absolutePath) + arguments)
                pb.directory(projectDir)
                pb.environment().putAll(loadProjectEnv(projectDir))
                val proc = pb.start()
                val stdout = proc.inputStream.bufferedReader().readText()
                val stderr = proc.errorStream.bufferedReader().readText()
                val exit = proc.waitFor()
                Result.success(PhpCliResult(exit, stdout, stderr, "Local PHP CLI"))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        val cleanRemote = remoteUrl?.trim()?.trimEnd('/')
        if (cleanRemote.isNullOrBlank()) {
            return@withContext Result.failure(
                IllegalStateException("PHP CLI unavailable: no local PHP binary on ABI (${Build.SUPPORTED_ABIS.firstOrNull()}) and no remote PHP endpoint configured.")
            )
        }

        try {
            val payload = JSONObject().apply {
                put("args", org.json.JSONArray(arguments))
            }.toString()
            val reqBuilder = Request.Builder()
                .url("$cleanRemote/cli")
                .post(payload.toRequestBody("application/json".toMediaType()))
            if (!authToken.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer $authToken")
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Remote PHP CLI failed: HTTP ${resp.code}"))
                }
                val json = JSONObject(raw)
                Result.success(
                    PhpCliResult(
                        exitCode = json.optInt("exitCode", 0),
                        stdout = json.optString("stdout", ""),
                        stderr = json.optString("stderr", ""),
                        backendLabel = "Remote PHP CLI"
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
