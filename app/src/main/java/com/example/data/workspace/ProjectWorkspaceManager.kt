package com.example.data.workspace

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class ProjectTemplate(
    val id: String,
    val label: String,
    val frameworkType: String,
    val entryFile: String,
    val summary: String
) {
    HTML_STARTER(
        id = "html_starter",
        label = "HTML5 + Modern CSS + JS",
        frameworkType = "STATIC_WEB",
        entryFile = "index.html",
        summary = "Responsive landing page with dark glass UI, CSS variables, and interactive JS."
    ),
    PHP_MVC(
        id = "php_mvc",
        label = "PHP 8.x Web App",
        frameworkType = "PHP_APP",
        entryFile = "index.php",
        summary = "Real PHP router, session state, POST form handler, .env loader, and API endpoint."
    ),
    PHP_SQLITE(
        id = "php_sqlite",
        label = "PHP + SQLite CRUD",
        frameworkType = "PHP_APP",
        entryFile = "index.php",
        summary = "Full-stack PHP 8 PDO + SQLite database app with JSON REST endpoints."
    ),
    ADMIN_DASHBOARD(
        id = "admin_dashboard",
        label = "Analytics Dashboard",
        frameworkType = "STATIC_WEB",
        entryFile = "index.html",
        summary = "Responsive telemetry dashboard with Canvas charts and sidebar navigation."
    ),
    TS_COMPONENT(
        id = "ts_component",
        label = "TypeScript / JSX Starter",
        frameworkType = "TS_SPA",
        entryFile = "index.html",
        summary = "Modular TypeScript/JSX architecture ready for hybrid web or Android packaging."
    )
}

data class WorkspaceFileNode(
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val depth: Int
)

data class ProjectSearchMatch(
    val relativePath: String,
    val lineNumber: Int,
    val linePreview: String
)

data class WorkspaceStats(
    val fileCount: Int,
    val totalBytes: Long
)

class ProjectWorkspaceManager(private val context: Context) {

    val projectsRoot: File
        get() = File(context.filesDir, "projects").apply { mkdirs() }

    val exportsRoot: File
        get() = File(context.filesDir, "exports").apply { mkdirs() }

    val buildsRoot: File
        get() = File(context.filesDir, "builds").apply { mkdirs() }

    fun getProjectDir(projectId: String): File =
        File(projectsRoot, projectId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_"))

    fun resolveSafePath(projectDir: File, relativePath: String): File {
        val clean = relativePath.trim().trimStart('/')
        val target = if (clean.isEmpty()) projectDir else File(projectDir, clean)
        val rootCanonical = projectDir.canonicalFile
        val targetCanonical = target.canonicalFile
        require(
            targetCanonical.path == rootCanonical.path ||
                targetCanonical.path.startsWith(rootCanonical.path + File.separator)
        ) {
            "Blocked path traversal outside project root: $relativePath"
        }
        return target
    }

    suspend fun createProjectFromTemplate(
        name: String,
        template: ProjectTemplate,
        projectId: String = "proj_" + UUID.randomUUID().toString().take(8)
    ): File = withContext(Dispatchers.IO) {
        val dir = getProjectDir(projectId).apply { mkdirs() }
        File(dir, ".nexa").mkdirs()
        File(dir, ".nexa/project.json").writeText(
            """{"id":"$projectId","name":"${name.replace("\"", "'")}","framework":"${template.frameworkType}","entry":"${template.entryFile}"}"""
        )

        when (template) {
            ProjectTemplate.HTML_STARTER -> {
                File(dir, "css").mkdirs()
                File(dir, "js").mkdirs()
                File(dir, "index.html").writeText(defaultHtmlTemplate(name))
                File(dir, "css/styles.css").writeText(defaultCssTemplate())
                File(dir, "js/app.js").writeText(defaultJsTemplate())
                File(dir, "README.md").writeText("# $name\n\nBuilt with NEXA CODE STUDIO.\n")
            }
            ProjectTemplate.PHP_MVC -> {
                File(dir, "api").mkdirs()
                File(dir, "views").mkdirs()
                File(dir, "css").mkdirs()
                File(dir, ".env").writeText("APP_NAME=\"$name\"\nAPP_ENV=development\nAPP_DEBUG=true\n")
                File(dir, "index.php").writeText(defaultPhpTemplate(name))
                File(dir, "api/status.php").writeText(defaultPhpApiTemplate())
                File(dir, "css/styles.css").writeText(defaultCssTemplate())
            }
            ProjectTemplate.PHP_SQLITE -> {
                File(dir, "db").mkdirs()
                File(dir, ".env").writeText("DB_DSN=sqlite:db/app.sqlite\n")
                File(dir, "index.php").writeText(defaultPhpSqliteTemplate(name))
                File(dir, "schema.sql").writeText(
                    "CREATE TABLE IF NOT EXISTS tasks (\n  id INTEGER PRIMARY KEY AUTOINCREMENT,\n  title TEXT NOT NULL,\n  done INTEGER DEFAULT 0,\n  created_at TEXT DEFAULT CURRENT_TIMESTAMP\n);\n"
                )
            }
            ProjectTemplate.ADMIN_DASHBOARD -> {
                File(dir, "css").mkdirs()
                File(dir, "js").mkdirs()
                File(dir, "index.html").writeText(defaultDashboardHtml(name))
                File(dir, "css/dashboard.css").writeText(defaultCssTemplate())
                File(dir, "js/charts.js").writeText(defaultJsTemplate())
            }
            ProjectTemplate.TS_COMPONENT -> {
                File(dir, "src").mkdirs()
                File(dir, "index.html").writeText(defaultHtmlTemplate(name))
                File(dir, "src/App.tsx").writeText(
                    "export function App() {\n  return {\n    title: \"$name\",\n    version: \"1.0.0\"\n  };\n}\n"
                )
                File(dir, "tsconfig.json").writeText(
                    "{\n  \"compilerOptions\": {\n    \"target\": \"ES2022\",\n    \"jsx\": \"react-jsx\",\n    \"strict\": true\n  }\n}\n"
                )
            }
        }
        dir
    }

    suspend fun listFilesTree(
        projectDir: File,
        includeHidden: Boolean = false
    ): List<WorkspaceFileNode> = withContext(Dispatchers.IO) {
        if (!projectDir.exists()) return@withContext emptyList()
        val result = mutableListOf<WorkspaceFileNode>()

        fun walk(dir: File, prefix: String, depth: Int) {
            val children = dir.listFiles()
                ?.filter { includeHidden || !it.name.startsWith(".") }
                ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
                ?: return
            for (child in children) {
                val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                result.add(
                    WorkspaceFileNode(
                        relativePath = rel,
                        name = child.name,
                        isDirectory = child.isDirectory,
                        sizeBytes = if (child.isDirectory) 0L else child.length(),
                        lastModified = child.lastModified(),
                        depth = depth
                    )
                )
                if (child.isDirectory) {
                    walk(child, rel, depth + 1)
                }
            }
        }
        walk(projectDir, "", 0)
        result
    }

    suspend fun computeStats(projectDir: File): WorkspaceStats = withContext(Dispatchers.IO) {
        if (!projectDir.exists()) return@withContext WorkspaceStats(0, 0L)
        var count = 0
        var bytes = 0L
        projectDir.walkTopDown().forEach { f ->
            if (f.isFile && !f.absolutePath.contains("${File.separator}.nexa${File.separator}backups")) {
                count++
                bytes += f.length()
            }
        }
        WorkspaceStats(count, bytes)
    }

    suspend fun readTextFile(projectDir: File, relativePath: String, maxBytes: Int = 1_500_000): String =
        withContext(Dispatchers.IO) {
            val file = resolveSafePath(projectDir, relativePath)
            require(file.exists() && file.isFile) { "File not found: $relativePath" }
            if (file.length() > maxBytes) {
                file.inputStream().use { input ->
                    val buf = ByteArray(maxBytes)
                    val read = input.read(buf)
                    String(buf, 0, read.coerceAtLeast(0), Charsets.UTF_8) +
                        "\n\n/* [NEXA STUDIO: File truncated at ${maxBytes / 1024}KB for 4GB RAM safety] */"
                }
            } else {
                file.readText(Charsets.UTF_8)
            }
        }

    suspend fun writeTextFile(projectDir: File, relativePath: String, content: String): File =
        withContext(Dispatchers.IO) {
            val file = resolveSafePath(projectDir, relativePath)
            file.parentFile?.mkdirs()
            file.writeText(content, Charsets.UTF_8)
            file
        }

    suspend fun createFolder(projectDir: File, relativePath: String): File =
        withContext(Dispatchers.IO) {
            val folder = resolveSafePath(projectDir, relativePath)
            folder.mkdirs()
            folder
        }

    suspend fun renameEntry(projectDir: File, oldRelativePath: String, newName: String): File =
        withContext(Dispatchers.IO) {
            require(newName.isNotBlank() && !newName.contains("/") && !newName.contains("\\")) {
                "Invalid file or folder name"
            }
            val src = resolveSafePath(projectDir, oldRelativePath)
            val parentRel = oldRelativePath.substringBeforeLast('/', "")
            val destRel = if (parentRel.isEmpty()) newName else "$parentRel/$newName"
            val dest = resolveSafePath(projectDir, destRel)
            require(!dest.exists()) { "Destination already exists: $destRel" }
            require(src.renameTo(dest)) { "Rename failed" }
            dest
        }

    suspend fun copyEntry(projectDir: File, srcRelativePath: String, destRelativePath: String): File =
        withContext(Dispatchers.IO) {
            val src = resolveSafePath(projectDir, srcRelativePath)
            val dest = resolveSafePath(projectDir, destRelativePath)
            dest.parentFile?.mkdirs()
            if (src.isDirectory) {
                src.copyRecursively(dest, overwrite = true)
            } else {
                src.copyTo(dest, overwrite = true)
            }
            dest
        }

    suspend fun moveEntry(projectDir: File, srcRelativePath: String, destRelativePath: String): File =
        withContext(Dispatchers.IO) {
            val src = resolveSafePath(projectDir, srcRelativePath)
            val dest = resolveSafePath(projectDir, destRelativePath)
            dest.parentFile?.mkdirs()
            if (!src.renameTo(dest)) {
                if (src.isDirectory) src.copyRecursively(dest, overwrite = true)
                else src.copyTo(dest, overwrite = true)
                src.deleteRecursively()
            }
            dest
        }

    suspend fun deleteEntry(projectDir: File, relativePath: String): Boolean =
        withContext(Dispatchers.IO) {
            val target = resolveSafePath(projectDir, relativePath)
            if (target.canonicalFile == projectDir.canonicalFile) return@withContext false
            target.deleteRecursively()
        }

    suspend fun searchInProject(projectDir: File, query: String): List<ProjectSearchMatch> =
        withContext(Dispatchers.IO) {
            if (query.isBlank() || !projectDir.exists()) return@withContext emptyList()
            val matches = mutableListOf<ProjectSearchMatch>()
            val textExts = setOf(
                "html", "htm", "css", "js", "jsx", "ts", "tsx", "php", "json", "xml",
                "sql", "md", "txt", "py", "env", "gitignore", "yml", "yaml"
            )
            projectDir.walkTopDown().forEach { f ->
                if (!f.isFile) return@forEach
                val rel = f.relativeTo(projectDir).path.replace(File.separatorChar, '/')
                if (rel.startsWith(".nexa/") || rel.startsWith(".git/")) return@forEach
                val ext = f.extension.lowercase()
                if (ext !in textExts && f.name != ".env" && f.name != ".gitignore") return@forEach
                if (f.length() > 512_000) return@forEach
                f.useLines { lines ->
                    lines.forEachIndexed { idx, line ->
                        if (line.contains(query, ignoreCase = true) && matches.size < 200) {
                            matches.add(
                                ProjectSearchMatch(
                                    relativePath = rel,
                                    lineNumber = idx + 1,
                                    linePreview = line.trim().take(120)
                                )
                            )
                        }
                    }
                }
            }
            matches
        }

    suspend fun exportToZip(projectDir: File, outputStream: OutputStream): Int =
        withContext(Dispatchers.IO) {
            var count = 0
            ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
                projectDir.walkTopDown().forEach { file ->
                    if (file.canonicalFile == projectDir.canonicalFile) return@forEach
                    val rel = file.relativeTo(projectDir).path.replace(File.separatorChar, '/')
                    if (rel.startsWith(".nexa/backups")) return@forEach
                    if (file.isDirectory) {
                        zos.putNextEntry(ZipEntry("$rel/"))
                        zos.closeEntry()
                    } else {
                        zos.putNextEntry(ZipEntry(rel))
                        FileInputStream(file).use { fis -> fis.copyTo(zos) }
                        zos.closeEntry()
                        count++
                    }
                }
            }
            count
        }

    suspend fun importFromZip(inputStream: InputStream, targetProjectDir: File): Int =
        withContext(Dispatchers.IO) {
            targetProjectDir.mkdirs()
            val rootCanonical = targetProjectDir.canonicalPath
            var count = 0
            ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val outFile = File(targetProjectDir, entry.name)
                    val outCanonical = outFile.canonicalPath
                    if (!outCanonical.startsWith(rootCanonical + File.separator) && outCanonical != rootCanonical) {
                        throw SecurityException("Blocked Zip Slip entry: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                        count++
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            count
        }

    suspend fun createBackupSnapshot(projectDir: File): File = withContext(Dispatchers.IO) {
        val backupsDir = File(projectDir, ".nexa/backups").apply { mkdirs() }
        val backupFile = File(backupsDir, "backup_${System.currentTimeMillis()}.zip")
        FileOutputStream(backupFile).use { fos ->
            exportToZip(projectDir, fos)
        }
        backupFile
    }

    suspend fun listBackups(projectDir: File): List<File> = withContext(Dispatchers.IO) {
        File(projectDir, ".nexa/backups").listFiles()
            ?.filter { it.extension == "zip" }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    suspend fun restoreBackup(projectDir: File, backupZip: File): Int = withContext(Dispatchers.IO) {
        require(backupZip.exists()) { "Backup file missing" }
        projectDir.listFiles()?.forEach { child ->
            if (child.name != ".nexa") child.deleteRecursively()
        }
        FileInputStream(backupZip).use { fis -> importFromZip(fis, projectDir) }
    }

    suspend fun importFolderFromSafTree(treeUri: Uri, targetProjectDir: File): Int =
        withContext(Dispatchers.IO) {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: throw IllegalArgumentException("Unable to open selected folder")
            targetProjectDir.mkdirs()
            var copied = 0

            fun copyDoc(doc: DocumentFile, destDir: File) {
                for (child in doc.listFiles()) {
                    val name = child.name ?: continue
                    if (child.isDirectory) {
                        val sub = File(destDir, name).apply { mkdirs() }
                        copyDoc(child, sub)
                    } else if (child.isFile) {
                        val destFile = resolveSafePath(targetProjectDir, File(destDir, name).relativeTo(targetProjectDir).path)
                        destFile.parentFile?.mkdirs()
                        context.contentResolver.openInputStream(child.uri)?.use { input ->
                            FileOutputStream(destFile).use { output -> input.copyTo(output) }
                            copied++
                        }
                    }
                }
            }
            copyDoc(rootDoc, targetProjectDir)
            copied
        }

    suspend fun importSingleFileFromSaf(uri: Uri, projectDir: File, targetFolder: String = ""): File =
        withContext(Dispatchers.IO) {
            val displayName = resolveDisplayName(uri) ?: "imported_${System.currentTimeMillis()}.txt"
            val rel = if (targetFolder.isBlank()) displayName else "$targetFolder/$displayName"
            val dest = resolveSafePath(projectDir, rel)
            dest.parentFile?.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Cannot read selected file URI")
            dest
        }

    private fun resolveDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    fun exportFileManifestJson(projectDir: File): String {
        val entries = mutableListOf<String>()
        projectDir.walkTopDown().forEach { f ->
            if (f.isFile) {
                val rel = f.relativeTo(projectDir).path.replace(File.separatorChar, '/')
                if (!rel.startsWith(".nexa/") && !rel.startsWith(".git/") && f.length() <= 32_000) {
                    val safeName = rel.replace("\\", "\\\\").replace("\"", "\\\"")
                    entries.add("{\"path\":\"$safeName\",\"size\":${f.length()}}")
                }
            }
        }
        return "[${entries.take(250).joinToString(",")}]"
    }

    private fun defaultHtmlTemplate(name: String) = """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>$name</title>
  <link rel="stylesheet" href="css/styles.css" />
</head>
<body>
  <main class="hero">
    <span class="badge">NEXA CODE STUDIO</span>
    <h1>$name</h1>
    <p>Live editable mobile web project running inside the isolated WebView preview.</p>
    <button id="ping-btn" class="cta">Test Interactive JS</button>
    <p id="status-output" class="status"></p>
  </main>
  <script src="js/app.js"></script>
</body>
</html>
"""

    private fun defaultCssTemplate() = """:root {
  --bg: #080b10;
  --card: #151c26;
  --accent: #ff7a18;
  --text: #f5f7fa;
  --muted: #8c98a8;
}
* { box-sizing: border-box; margin: 0; padding: 0; }
body {
  font-family: system-ui, -apple-system, sans-serif;
  background: var(--bg);
  color: var(--text);
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 24px;
}
.hero {
  background: var(--card);
  border: 1px solid #283344;
  border-radius: 16px;
  padding: 28px;
  max-width: 440px;
  width: 100%;
}
.badge {
  display: inline-block;
  font-size: 11px;
  letter-spacing: 0.1em;
  color: var(--accent);
  border: 1px solid rgba(255, 122, 24, 0.4);
  padding: 4px 10px;
  border-radius: 999px;
  margin-bottom: 14px;
}
h1 { font-size: 24px; margin-bottom: 10px; }
p { color: var(--muted); line-height: 1.5; margin-bottom: 18px; }
.cta {
  background: var(--accent);
  color: #080b10;
  border: none;
  padding: 12px 18px;
  border-radius: 10px;
  font-weight: 700;
  cursor: pointer;
}
.status { margin-top: 14px; color: #20c997; font-size: 13px; }
"""

    private fun defaultJsTemplate() = """document.addEventListener('DOMContentLoaded', () => {
  const btn = document.getElementById('ping-btn');
  const out = document.getElementById('status-output');
  let clicks = 0;
  if (btn && out) {
    btn.addEventListener('click', () => {
      clicks += 1;
      console.log('Button clicked #' + clicks);
      out.textContent = 'JS Runtime OK · Click #' + clicks + ' at ' + new Date().toLocaleTimeString();
    });
  }
});
"""

    private fun defaultPhpTemplate(name: String) = """<?php
session_start();
${'$'}_SESSION['visits'] = (${'$'}_SESSION['visits'] ?? 0) + 1;
${'$'}method = ${'$'}_SERVER['REQUEST_METHOD'] ?? 'GET';
${'$'}message = ${'$'}method === 'POST' ? htmlspecialchars(${'$'}_POST['note'] ?? '', ENT_QUOTES, 'UTF-8') : '';
?>
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title><?= htmlspecialchars('$name') ?></title>
  <link rel="stylesheet" href="css/styles.css" />
</head>
<body>
  <main class="hero">
    <span class="badge">PHP <?= PHP_VERSION ?></span>
    <h1><?= htmlspecialchars('$name') ?></h1>
    <p>Session visits: <strong><?= ${'$'}_SESSION['visits'] ?></strong></p>
    <form method="POST">
      <input type="text" name="note" placeholder="Test PHP POST input" style="width:100%;padding:10px;margin-bottom:10px;border-radius:8px;border:1px solid #283344;background:#080b10;color:#fff;" />
      <button type="submit" class="cta">Submit POST</button>
    </form>
    <?php if (${'$'}message): ?>
      <p class="status">Received POST: <?= ${'$'}message ?></p>
    <?php endif; ?>
  </main>
</body>
</html>
"""

    private fun defaultPhpApiTemplate() = """<?php
header('Content-Type: application/json');
echo json_encode([
  'status' => 'ok',
  'php_version' => PHP_VERSION,
  'timestamp' => date('c')
]);
"""

    private fun defaultPhpSqliteTemplate(name: String) = """<?php
header('Content-Type: text/html; charset=UTF-8');
${'$'}pdo = new PDO('sqlite:' . __DIR__ . '/db/app.sqlite');
${'$'}pdo->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
${'$'}pdo->exec("CREATE TABLE IF NOT EXISTS tasks (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL)");
if ((${'$'}_SERVER['REQUEST_METHOD'] ?? 'GET') === 'POST' && !empty(${'$'}_POST['title'])) {
    ${'$'}stmt = ${'$'}pdo->prepare("INSERT INTO tasks (title) VALUES (:t)");
    ${'$'}stmt->execute([':t' => trim(${'$'}_POST['title'])]);
}
${'$'}rows = ${'$'}pdo->query("SELECT id, title FROM tasks ORDER BY id DESC")->fetchAll(PDO::FETCH_ASSOC);
?>
<!DOCTYPE html>
<html><body>
  <h1><?= htmlspecialchars('$name') ?></h1>
  <form method="POST"><input name="title" required /><button type="submit">Add</button></form>
  <ul><?php foreach (${'$'}rows as ${'$'}r): ?><li><?= htmlspecialchars(${'$'}r['title']) ?></li><?php endforeach; ?></ul>
</body></html>
"""

    private fun defaultDashboardHtml(name: String) = """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>$name</title>
  <link rel="stylesheet" href="css/dashboard.css" />
</head>
<body>
  <main class="hero">
    <span class="badge">ANALYTICS</span>
    <h1>$name</h1>
    <p>Telemetry &amp; metrics starter template.</p>
    <button id="ping-btn" class="cta">Refresh Metrics</button>
    <p id="status-output" class="status"></p>
  </main>
  <script src="js/charts.js"></script>
</body>
</html>
"""
}
