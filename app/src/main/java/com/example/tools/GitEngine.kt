package com.example.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.zip.DeflaterOutputStream

data class GitFileStatus(
    val path: String,
    val state: String // ADDED, MODIFIED, DELETED, IGNORED
)

data class GitCommitEntry(
    val hash: String,
    val message: String,
    val author: String,
    val branch: String,
    val timestamp: Long,
    val fileCount: Int
)

data class GitRepoSummary(
    val initialized: Boolean,
    val currentBranch: String,
    val branches: List<String>,
    val statuses: List<GitFileStatus>,
    val commits: List<GitCommitEntry>,
    val remoteUrl: String
)

data class GitHubRepoSummary(
    val fullName: String,
    val description: String,
    val defaultBranch: String,
    val isPrivate: Boolean,
    val htmlUrl: String
)

class GitEngine(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    suspend fun initRepository(projectDir: File, defaultBranch: String = "main"): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val gitDir = File(projectDir, ".git")
                File(gitDir, "objects").mkdirs()
                File(gitDir, "refs/heads").mkdirs()
                File(gitDir, "nexa/snapshots").mkdirs()
                File(gitDir, "HEAD").writeText("ref: refs/heads/$defaultBranch\n")
                val logFile = File(gitDir, "nexa/commits.json")
                if (!logFile.exists()) logFile.writeText("[]")
                val gitIgnore = File(projectDir, ".gitignore")
                if (!gitIgnore.exists()) {
                    gitIgnore.writeText(".nexa/\n*.log\n.env\n")
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun getStatus(projectDir: File): GitRepoSummary = withContext(Dispatchers.IO) {
        val gitDir = File(projectDir, ".git")
        if (!gitDir.exists()) {
            return@withContext GitRepoSummary(
                initialized = false,
                currentBranch = "main",
                branches = emptyList(),
                statuses = emptyList(),
                commits = emptyList(),
                remoteUrl = ""
            )
        }
        val headText = File(gitDir, "HEAD").takeIf { it.exists() }?.readText()?.trim().orEmpty()
        val currentBranch = headText.removePrefix("ref: refs/heads/").ifBlank { "main" }
        val branches = File(gitDir, "refs/heads").listFiles()
            ?.map { it.name }
            ?.sorted()
            ?.ifEmpty { listOf(currentBranch) }
            ?: listOf(currentBranch)

        val commits = readCommitLog(gitDir)
        val lastSnapshot = loadLastSnapshotMap(gitDir, commits.firstOrNull()?.hash)
        val ignorePatterns = loadGitIgnore(projectDir)

        val currentFiles = mutableMapOf<String, String>()
        projectDir.walkTopDown().forEach { f ->
            if (!f.isFile) return@forEach
            val rel = f.relativeTo(projectDir).path.replace(File.separatorChar, '/')
            if (rel.startsWith(".git/") || rel.startsWith(".nexa/")) return@forEach
            if (isIgnored(rel, ignorePatterns)) return@forEach
            currentFiles[rel] = gitBlobSha1(f.readBytes())
        }

        val statuses = mutableListOf<GitFileStatus>()
        currentFiles.forEach { (path, hash) ->
            val prevHash = lastSnapshot[path]
            when {
                prevHash == null -> statuses.add(GitFileStatus(path, "ADDED"))
                prevHash != hash -> statuses.add(GitFileStatus(path, "MODIFIED"))
            }
        }
        lastSnapshot.keys.filter { it !in currentFiles }.forEach { deletedPath ->
            statuses.add(GitFileStatus(deletedPath, "DELETED"))
        }

        val remoteUrl = File(gitDir, "nexa/remote.txt").takeIf { it.exists() }?.readText()?.trim().orEmpty()
        GitRepoSummary(
            initialized = true,
            currentBranch = currentBranch,
            branches = branches,
            statuses = statuses.sortedBy { it.path },
            commits = commits,
            remoteUrl = remoteUrl
        )
    }

    suspend fun commitAll(projectDir: File, message: String, author: String = "Nexa Developer"): Result<GitCommitEntry> =
        withContext(Dispatchers.IO) {
            try {
                require(message.isNotBlank()) { "Commit message cannot be empty" }
                val gitDir = File(projectDir, ".git")
                if (!gitDir.exists()) initRepository(projectDir)
                val summary = getStatus(projectDir)
                val ignorePatterns = loadGitIgnore(projectDir)
                val snapshotDir = File(gitDir, "nexa/snapshots").apply { mkdirs() }

                val manifest = JSONObject()
                val treeFiles = JSONObject()
                var fileCount = 0
                projectDir.walkTopDown().forEach { f ->
                    if (!f.isFile) return@forEach
                    val rel = f.relativeTo(projectDir).path.replace(File.separatorChar, '/')
                    if (rel.startsWith(".git/") || rel.startsWith(".nexa/")) return@forEach
                    if (isIgnored(rel, ignorePatterns)) return@forEach
                    val bytes = f.readBytes()
                    val blobHash = writeGitBlobObject(gitDir, bytes)
                    treeFiles.put(rel, blobHash)
                    fileCount++
                }

                val commitPayload = "${summary.currentBranch}|$author|${System.currentTimeMillis()}|$message|${treeFiles}"
                val commitHash = sha1Hex(commitPayload.toByteArray()).take(12)
                manifest.put("hash", commitHash)
                manifest.put("files", treeFiles)
                File(snapshotDir, "$commitHash.json").writeText(manifest.toString())

                val branchRef = File(gitDir, "refs/heads/${summary.currentBranch}")
                branchRef.parentFile?.mkdirs()
                branchRef.writeText("$commitHash\n")

                val entry = GitCommitEntry(
                    hash = commitHash,
                    message = message.trim(),
                    author = author,
                    branch = summary.currentBranch,
                    timestamp = System.currentTimeMillis(),
                    fileCount = fileCount
                )
                val existing = readCommitLog(gitDir).toMutableList()
                existing.add(0, entry)
                writeCommitLog(gitDir, existing)
                Result.success(entry)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun createBranch(projectDir: File, branchName: String, checkout: Boolean = true): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val safe = branchName.trim().replace(Regex("[^a-zA-Z0-9_\\-/]"), "-")
                require(safe.isNotEmpty()) { "Invalid branch name" }
                val gitDir = File(projectDir, ".git")
                if (!gitDir.exists()) initRepository(projectDir)
                val headHash = readCommitLog(gitDir).firstOrNull()?.hash ?: "0000000"
                val refFile = File(gitDir, "refs/heads/$safe")
                refFile.parentFile?.mkdirs()
                refFile.writeText("$headHash\n")
                if (checkout) {
                    File(gitDir, "HEAD").writeText("ref: refs/heads/$safe\n")
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun checkoutBranch(projectDir: File, branchName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val gitDir = File(projectDir, ".git")
                File(gitDir, "HEAD").writeText("ref: refs/heads/$branchName\n")
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun diffFile(projectDir: File, relativePath: String): String = withContext(Dispatchers.IO) {
        val gitDir = File(projectDir, ".git")
        val latestHash = readCommitLog(gitDir).firstOrNull()?.hash
        val currentFile = File(projectDir, relativePath)
        val newText = if (currentFile.exists()) currentFile.readLines() else emptyList()
        if (latestHash == null) {
            return@withContext newText.joinToString("\n") { "+ $it" }
        }
        val snapFile = File(gitDir, "nexa/snapshots/$latestHash.json")
        if (!snapFile.exists()) return@withContext newText.joinToString("\n") { "+ $it" }
        val filesObj = JSONObject(snapFile.readText()).optJSONObject("files")
        val oldBlobHash = filesObj?.optString(relativePath, "") ?: ""
        val oldLines = if (oldBlobHash.isNotEmpty()) readGitBlobObject(gitDir, oldBlobHash).lines() else emptyList()

        val sb = StringBuilder("--- a/$relativePath\n+++ b/$relativePath\n")
        val maxLen = maxOf(oldLines.size, newText.size)
        for (i in 0 until maxLen) {
            val oldL = oldLines.getOrNull(i)
            val newL = newText.getOrNull(i)
            when {
                oldL == newL -> sb.append("  ").append(newL.orEmpty()).append('\n')
                oldL == null -> sb.append("+ ").append(newL.orEmpty()).append('\n')
                newL == null -> sb.append("- ").append(oldL).append('\n')
                else -> {
                    sb.append("- ").append(oldL).append('\n')
                    sb.append("+ ").append(newL).append('\n')
                }
            }
        }
        sb.toString()
    }

    suspend fun setRemoteUrl(projectDir: File, url: String) = withContext(Dispatchers.IO) {
        val gitDir = File(projectDir, ".git").apply { mkdirs() }
        File(gitDir, "nexa").mkdirs()
        File(gitDir, "nexa/remote.txt").writeText(url.trim())
    }

    suspend fun fetchGitHubUserRepos(pat: String): Result<List<GitHubRepoSummary>> = withContext(Dispatchers.IO) {
        try {
            require(pat.isNotBlank()) { "GitHub Personal Access Token required" }
            val req = Request.Builder()
                .url("https://api.github.com/user/repos?sort=updated&per_page=30")
                .header("Authorization", "Bearer $pat")
                .header("Accept", "application/vnd.github+json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("GitHub API HTTP ${resp.code}"))
                }
                val arr = JSONArray(raw)
                val list = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    GitHubRepoSummary(
                        fullName = o.getString("full_name"),
                        description = o.optString("description", ""),
                        defaultBranch = o.optString("default_branch", "main"),
                        isPrivate = o.optBoolean("private", false),
                        htmlUrl = o.optString("html_url", "")
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun cloneGitHubRepo(
        ownerRepo: String,
        branch: String,
        pat: String?,
        targetDir: File
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val clean = ownerRepo.trim()
                .removePrefix("https://github.com/")
                .removeSuffix(".git")
                .trim('/')
            require(clean.contains("/")) { "Use owner/repo format" }
            val treeReq = Request.Builder()
                .url("https://api.github.com/repos/$clean/git/trees/$branch?recursive=1")
                .apply {
                    if (!pat.isNullOrBlank()) header("Authorization", "Bearer $pat")
                    header("Accept", "application/vnd.github+json")
                }
                .build()
            var imported = 0
            httpClient.newCall(treeReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("GitHub clone HTTP ${resp.code}"))
                }
                val tree = JSONObject(raw).optJSONArray("tree") ?: JSONArray()
                targetDir.mkdirs()
                for (i in 0 until minOf(tree.length(), 80)) {
                    val item = tree.getJSONObject(i)
                    if (item.optString("type") != "blob") continue
                    val path = item.getString("path")
                    if (item.optLong("size", 0L) > 500_000) continue
                    val contentReq = Request.Builder()
                        .url("https://api.github.com/repos/$clean/contents/$path?ref=$branch")
                        .apply {
                            if (!pat.isNullOrBlank()) header("Authorization", "Bearer $pat")
                            header("Accept", "application/vnd.github.raw+json")
                        }
                        .build()
                    httpClient.newCall(contentReq).execute().use { fileResp ->
                        if (fileResp.isSuccessful) {
                            val bytes = fileResp.body?.bytes() ?: return@use
                            val outFile = File(targetDir, path)
                            if (outFile.canonicalPath.startsWith(targetDir.canonicalPath)) {
                                outFile.parentFile?.mkdirs()
                                outFile.writeBytes(bytes)
                                imported++
                            }
                        }
                    }
                }
            }
            initRepository(targetDir, branch)
            setRemoteUrl(targetDir, "https://github.com/$clean.git")
            commitAll(targetDir, "Initial clone from $clean ($branch)")
            Result.success(imported)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pushFileToGitHub(
        ownerRepo: String,
        branch: String,
        filePath: String,
        content: String,
        commitMessage: String,
        pat: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            require(pat.isNotBlank()) { "GitHub Personal Access Token required for push" }
            val clean = ownerRepo.trim().removePrefix("https://github.com/").removeSuffix(".git").trim('/')
            val url = "https://api.github.com/repos/$clean/contents/$filePath"

            // Check existing SHA if updating
            var existingSha: String? = null
            val getReq = Request.Builder()
                .url("$url?ref=$branch")
                .header("Authorization", "Bearer $pat")
                .header("Accept", "application/vnd.github+json")
                .build()
            httpClient.newCall(getReq).execute().use { r ->
                if (r.isSuccessful) {
                    existingSha = runCatching { JSONObject(r.body?.string().orEmpty()).optString("sha", "") }.getOrNull()
                }
            }

            val payload = JSONObject().apply {
                put("message", commitMessage)
                put("branch", branch)
                put("content", Base64.getEncoder().encodeToString(content.toByteArray(Charsets.UTF_8)))
                if (!existingSha.isNullOrBlank()) put("sha", existingSha)
            }.toString()

            val putReq = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $pat")
                .header("Accept", "application/vnd.github+json")
                .put(payload.toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(putReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("GitHub push HTTP ${resp.code}"))
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun writeGitBlobObject(gitDir: File, content: ByteArray): String {
        val header = "blob ${content.size}\u0000".toByteArray(Charsets.UTF_8)
        val full = header + content
        val hash = sha1Hex(full)
        val objFile = File(gitDir, "objects/${hash.substring(0, 2)}/${hash.substring(2)}")
        if (!objFile.exists()) {
            objFile.parentFile?.mkdirs()
            val baos = ByteArrayOutputStream()
            DeflaterOutputStream(baos).use { it.write(full) }
            objFile.writeBytes(baos.toByteArray())
        }
        return hash
    }

    private fun readGitBlobObject(gitDir: File, hash: String): String {
        val objFile = File(gitDir, "objects/${hash.substring(0, 2)}/${hash.substring(2)}")
        if (!objFile.exists()) return ""
        return runCatching {
            val inflated = java.util.zip.InflaterInputStream(objFile.inputStream()).readBytes()
            val nullIdx = inflated.indexOf(0.toByte())
            if (nullIdx >= 0) String(inflated, nullIdx + 1, inflated.size - nullIdx - 1, Charsets.UTF_8) else ""
        }.getOrDefault("")
    }

    private fun loadLastSnapshotMap(gitDir: File, hash: String?): Map<String, String> {
        if (hash.isNullOrBlank()) return emptyMap()
        val snap = File(gitDir, "nexa/snapshots/$hash.json")
        if (!snap.exists()) return emptyMap()
        val files = JSONObject(snap.readText()).optJSONObject("files") ?: return emptyMap()
        val map = mutableMapOf<String, String>()
        files.keys().forEach { k -> map[k] = files.getString(k) }
        return map
    }

    private fun readCommitLog(gitDir: File): List<GitCommitEntry> {
        val file = File(gitDir, "nexa/commits.json")
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                GitCommitEntry(
                    hash = o.getString("hash"),
                    message = o.getString("message"),
                    author = o.optString("author", "Developer"),
                    branch = o.optString("branch", "main"),
                    timestamp = o.optLong("timestamp", 0L),
                    fileCount = o.optInt("fileCount", 0)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun writeCommitLog(gitDir: File, entries: List<GitCommitEntry>) {
        val arr = JSONArray()
        entries.take(100).forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("hash", e.hash)
                    put("message", e.message)
                    put("author", e.author)
                    put("branch", e.branch)
                    put("timestamp", e.timestamp)
                    put("fileCount", e.fileCount)
                }
            )
        }
        File(gitDir, "nexa/commits.json").parentFile?.mkdirs()
        File(gitDir, "nexa/commits.json").writeText(arr.toString())
    }

    private fun loadGitIgnore(projectDir: File): List<String> {
        val f = File(projectDir, ".gitignore")
        if (!f.exists()) return emptyList()
        return f.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
    }

    private fun isIgnored(relPath: String, patterns: List<String>): Boolean {
        return patterns.any { p ->
            val clean = p.trimEnd('/')
            relPath == clean || relPath.startsWith("$clean/") ||
                (p.startsWith("*.") && relPath.endsWith(p.removePrefix("*")))
        }
    }

    private fun gitBlobSha1(content: ByteArray): String {
        val header = "blob ${content.size}\u0000".toByteArray(Charsets.UTF_8)
        return sha1Hex(header + content)
    }

    private fun sha1Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }
}
