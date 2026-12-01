package com.example.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocketFactory

data class DeploymentResult(
    val succeeded: Boolean,
    val logs: List<String>,
    val uploadedFiles: Int
)

class DeploymentEngine(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    suspend fun deployFtp(
        projectDir: File,
        host: String,
        port: Int = 21,
        username: String,
        password: String,
        remoteBaseDir: String = "/",
        useFtps: Boolean = false
    ): DeploymentResult = withContext(Dispatchers.IO) {
        val logs = mutableListOf<String>()
        var uploaded = 0
        try {
            require(host.isNotBlank() && username.isNotBlank()) { "FTP host and username are required" }
            val socket = if (useFtps) {
                SSLSocketFactory.getDefault().createSocket(host.trim(), port)
            } else {
                Socket().apply { connect(InetSocketAddress(host.trim(), port), 12_000) }
            }
            socket.soTimeout = 15_000
            socket.use { sock ->
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream()))

                fun send(cmd: String, logCmd: String = cmd): String {
                    logs.add("> $logCmd")
                    writer.write("$cmd\r\n")
                    writer.flush()
                    val resp = reader.readLine().orEmpty()
                    logs.add("< $resp")
                    return resp
                }

                logs.add("< ${reader.readLine().orEmpty()}")
                val userResp = send("USER $username")
                if (!userResp.startsWith("331") && !userResp.startsWith("230")) {
                    return@withContext DeploymentResult(false, logs, 0)
                }
                if (userResp.startsWith("331")) {
                    val passResp = send("PASS $password", "PASS ********")
                    if (!passResp.startsWith("230")) {
                        return@withContext DeploymentResult(false, logs, 0)
                    }
                }
                send("TYPE I")
                if (remoteBaseDir.isNotBlank() && remoteBaseDir != "/") {
                    send("CWD $remoteBaseDir")
                }

                val files = projectDir.walkTopDown().filter {
                    it.isFile && !it.absolutePath.contains(".nexa") && !it.absolutePath.contains(".git")
                }.toList()

                for (file in files) {
                    val pasvResp = send("PASV")
                    val passiveAddr = parsePasv(pasvResp)
                        ?: return@withContext DeploymentResult(false, logs + "Failed PASV parse", uploaded)
                    val relName = file.relativeTo(projectDir).path.replace(File.separatorChar, '/')
                    Socket(passiveAddr.first, passiveAddr.second).use { dataSock ->
                        val storResp = send("STOR $relName")
                        if (storResp.startsWith("150") || storResp.startsWith("125")) {
                            FileInputStream(file).use { fis ->
                                fis.copyTo(dataSock.getOutputStream())
                            }
                            dataSock.getOutputStream().flush()
                        }
                    }
                    val doneResp = reader.readLine().orEmpty()
                    logs.add("< $doneResp")
                    if (doneResp.startsWith("226")) uploaded++
                }
                send("QUIT")
            }
            DeploymentResult(true, logs, uploaded)
        } catch (e: Exception) {
            logs.add("FTP Error: ${e.message}")
            DeploymentResult(false, logs, uploaded)
        }
    }

    suspend fun deployToHostingWebhook(
        endpointUrl: String,
        projectZip: File,
        authToken: String?
    ): DeploymentResult = withContext(Dispatchers.IO) {
        val logs = mutableListOf<String>()
        try {
            require(endpointUrl.startsWith("https://")) { "Hosting deployment URL must use HTTPS" }
            logs.add("Uploading ${projectZip.name} (${projectZip.length()} bytes) to $endpointUrl")
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart(
                    "bundle",
                    projectZip.name,
                    projectZip.readBytes().toRequestBody("application/zip".toMediaType())
                )
                .build()
            val req = Request.Builder().url(endpointUrl).post(body).apply {
                if (!authToken.isNullOrBlank()) header("Authorization", "Bearer $authToken")
            }.build()
            httpClient.newCall(req).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty().take(400)
                logs.add("HTTP ${resp.code}: $respBody")
                DeploymentResult(resp.isSuccessful, logs, if (resp.isSuccessful) 1 else 0)
            }
        } catch (e: Exception) {
            logs.add("Deploy Error: ${e.message}")
            DeploymentResult(false, logs, 0)
        }
    }

    private fun parsePasv(line: String): Pair<String, Int>? {
        val start = line.indexOf('(')
        val end = line.indexOf(')')
        if (start == -1 || end <= start) return null
        val nums = line.substring(start + 1, end).split(",").mapNotNull { it.trim().toIntOrNull() }
        if (nums.size != 6) return null
        val ip = "${nums[0]}.${nums[1]}.${nums[2]}.${nums[3]}"
        val port = nums[4] * 256 + nums[5]
        return ip to port
    }
}
