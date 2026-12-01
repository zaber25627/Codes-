package com.example.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ConcurrentLinkedDeque

data class HttpTrafficEntry(
    val id: Long = System.nanoTime(),
    val method: String,
    val path: String,
    val statusCode: Int,
    val contentType: String,
    val durationMs: Long,
    val timestamp: Long = System.currentTimeMillis()
)

class LocalStaticHttpServer {
    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null
    private var rootDir: File? = null

    private val _runningPort = MutableStateFlow<Int?>(null)
    val runningPort: StateFlow<Int?> = _runningPort.asStateFlow()

    private val _traffic = MutableStateFlow<List<HttpTrafficEntry>>(emptyList())
    val traffic: StateFlow<List<HttpTrafficEntry>> = _traffic.asStateFlow()

    private val trafficBuffer = ConcurrentLinkedDeque<HttpTrafficEntry>()

    @Synchronized
    fun start(projectDir: File, preferredPort: Int = 0): Int {
        if (serverSocket != null && rootDir?.canonicalPath == projectDir.canonicalPath && _runningPort.value != null) {
            return _runningPort.value!!
        }
        stop()
        rootDir = projectDir
        val socket = try {
            ServerSocket(preferredPort, 32, InetAddress.getByName("127.0.0.1"))
        } catch (_: Exception) {
            ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        }
        serverSocket = socket
        val boundPort = socket.localPort
        _runningPort.value = boundPort
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = newScope
        acceptJob = newScope.launch {
            while (isActive && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    launch { handleClient(client, projectDir) }
                } catch (_: Exception) {
                    if (socket.isClosed) break
                }
            }
        }
        return boundPort
    }

    @Synchronized
    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        scope?.cancel()
        scope = null
        _runningPort.value = null
    }

    fun clearTraffic() {
        trafficBuffer.clear()
        _traffic.value = emptyList()
    }

    private fun handleClient(client: Socket, projectDir: File) {
        val startMs = System.currentTimeMillis()
        client.use { sock ->
            sock.soTimeout = 5000
            val input = BufferedInputStream(sock.getInputStream())
            val out = BufferedOutputStream(sock.getOutputStream())
            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawTarget = parts[1].substringBefore("?")
            val decodedPath = runCatching { URLDecoder.decode(rawTarget, "UTF-8") }.getOrDefault(rawTarget)

            // Drain headers
            while (true) {
                val h = readLine(input)
                if (h.isNullOrEmpty()) break
            }

            val cleanRel = decodedPath.trimStart('/')
            val rootCanonical = projectDir.canonicalFile
            var target = if (cleanRel.isEmpty()) File(rootCanonical, "index.html") else File(rootCanonical, cleanRel)
            if (target.isDirectory) {
                target = File(target, "index.html")
            }

            val targetCanonical = target.canonicalFile
            val isInside = targetCanonical.path == rootCanonical.path ||
                targetCanonical.path.startsWith(rootCanonical.path + File.separator)

            if (!isInside || !targetCanonical.exists() || !targetCanonical.isFile) {
                val body = "<h1>404 Not Found</h1><p>$decodedPath</p>".toByteArray()
                writeResponse(out, 404, "Not Found", "text/html; charset=utf-8", body)
                recordTraffic(method, decodedPath, 404, "text/html", System.currentTimeMillis() - startMs)
                return
            }

            val mime = guessMimeType(targetCanonical.extension.lowercase())
            val bytes = FileInputStream(targetCanonical).use { it.readBytes() }
            writeResponse(out, 200, "OK", mime, bytes)
            recordTraffic(method, decodedPath, 200, mime, System.currentTimeMillis() - startMs)
        }
    }

    private fun recordTraffic(method: String, path: String, code: Int, mime: String, durationMs: Long) {
        trafficBuffer.addFirst(
            HttpTrafficEntry(
                method = method,
                path = path,
                statusCode = code,
                contentType = mime,
                durationMs = durationMs
            )
        )
        while (trafficBuffer.size > 100) trafficBuffer.removeLast()
        _traffic.value = trafficBuffer.toList()
    }

    private fun writeResponse(
        out: BufferedOutputStream,
        status: Int,
        reason: String,
        contentType: String,
        body: ByteArray
    ) {
        val header = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun readLine(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) return if (baos.size() == 0) null else baos.toString("UTF-8")
            if (b == '\n'.code) {
                val str = baos.toString("UTF-8")
                return if (prev == '\r'.code && str.isNotEmpty()) str.dropLast(1) else str
            }
            baos.write(b)
            prev = b
        }
    }

    companion object {
        fun guessMimeType(ext: String): String = when (ext) {
            "html", "htm" -> "text/html; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "js", "mjs" -> "application/javascript; charset=utf-8"
            "json" -> "application/json; charset=utf-8"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "woff2" -> "font/woff2"
            "woff" -> "font/woff"
            "ttf" -> "font/ttf"
            "xml" -> "application/xml; charset=utf-8"
            "txt", "md" -> "text/plain; charset=utf-8"
            "pdf" -> "application/pdf"
            else -> "application/octet-stream"
        }
    }
}
