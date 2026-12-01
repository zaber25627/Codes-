package com.example

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.builder.SigningKeyManager
import com.example.data.local.ProjectEntity
import com.example.data.workspace.ProjectTemplate
import com.example.data.workspace.ProjectWorkspaceManager
import com.example.runtime.HybridPhpRuntimeEngine
import com.example.runtime.PhpEngineState
import com.example.security.EncryptedVault
import com.example.security.VaultCipher
import com.example.tools.GitEngine
import com.example.tools.SqliteManager
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.NexaCodeStudioTheme
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `app name and manifest permissions comply with camera-free preview policy`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Nexa Studio", context.getString(R.string.app_name))

        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse("CAMERA must not be requested", perms.contains(android.Manifest.permission.CAMERA))
        assertFalse("READ_EXTERNAL_STORAGE must not be requested", perms.contains(android.Manifest.permission.READ_EXTERNAL_STORAGE))
        assertFalse("WRITE_EXTERNAL_STORAGE must not be requested", perms.contains(android.Manifest.permission.WRITE_EXTERNAL_STORAGE))
        assertTrue(perms.contains(android.Manifest.permission.INTERNET))
    }

    @Test
    fun `workspace manager handles templates, traversal blocking, zip slip, and backups`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val ws = ProjectWorkspaceManager(context)

        val dir = ws.createProjectFromTemplate("Demo", ProjectTemplate.PHP_MVC, "test_proj_1")
        assertTrue(File(dir, "index.php").exists())

        // Path traversal must throw IllegalArgumentException
        var blockedTraversal = false
        try {
            ws.resolveSafePath(dir, "../../etc/passwd")
        } catch (_: IllegalArgumentException) {
            blockedTraversal = true
        }
        assertTrue(blockedTraversal)

        // Backup & restore
        val backup = ws.createBackupSnapshot(dir)
        assertTrue(backup.exists())
        File(dir, "index.php").writeText("modified")
        val restoredCount = ws.restoreBackup(dir, backup)
        assertTrue(restoredCount > 0)
        assertTrue(File(dir, "index.php").readText().contains("<?php"))

        // Zip Slip protection
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("../../evil.txt"))
            zos.write("malicious".toByteArray())
            zos.closeEntry()
        }
        var zipSlipBlocked = false
        try {
            ws.importFromZip(ByteArrayInputStream(baos.toByteArray()), File(ws.projectsRoot, "zip_slip_test"))
        } catch (_: SecurityException) {
            zipSlipBlocked = true
        }
        assertTrue(zipSlipBlocked)
    }

    @Test
    fun `sqlite manager creates tables, inspects schema, queries rows, and exports dump`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.cacheDir, "nexa_test_${System.nanoTime()}.sqlite")
        val sqlite = SqliteManager()

        sqlite.executeQuery(dbFile, "CREATE TABLE tasks (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL);").getOrThrow()
        sqlite.executeQuery(dbFile, "INSERT INTO tasks (title) VALUES ('Build IDE'), ('Ship Tests');").getOrThrow()

        val select = sqlite.executeQuery(dbFile, "SELECT id, title FROM tasks ORDER BY id;").getOrThrow()
        assertEquals(listOf("id", "title"), select.columns)
        assertEquals(2, select.rows.size)
        assertEquals("Build IDE", select.rows[0][1])

        val schema = sqlite.inspectSchema(dbFile).getOrThrow()
        assertEquals(1, schema.size)
        assertEquals("tasks", schema[0].name)
        assertEquals(2, schema[0].rowCount)

        val dump = sqlite.exportSqlDump(dbFile).getOrThrow()
        assertTrue(dump.contains("CREATE TABLE tasks"))
        assertTrue(dump.contains("INSERT INTO \"tasks\""))
    }

    @Test
    fun `signing key manager generates and verifies real pkcs12 keystore`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val mgr = SigningKeyManager(context)

        val gen = mgr.generatePkcs12Keystore(
            alias = "nexa_test_key",
            storePassword = "secret123",
            keyPassword = "secret123",
            commonName = "Nexa QA",
            organization = "Nexa Studio"
        ).getOrThrow()

        assertTrue(gen.keystoreFile.exists())
        assertEquals("PKCS12", gen.storeType)
        assertTrue(gen.sha256Fingerprint.contains(":"))

        val reimported = gen.keystoreFile.inputStream().use { stream ->
            mgr.importAndValidateKeystore(stream, gen.keystoreFile.name, "secret123", "nexa_test_key").getOrThrow()
        }
        assertEquals(gen.sha256Fingerprint, reimported.sha256Fingerprint)
    }

    @Test
    fun `hybrid php runtime reports not configured honestly when no binary or remote endpoint exists`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val php = HybridPhpRuntimeEngine(context)
        val projectDir = File(context.filesDir, "php_probe_test").apply { mkdirs() }
        val state = php.start(projectDir, port = 8080, docRoot = ".", remoteUrl = null, authToken = null)
        assertTrue(state is PhpEngineState.NotConfigured)
    }

    @Test
    fun `encrypted vault stores and retrieves obfuscated secrets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val testCipher = object : VaultCipher {
            override fun encrypt(plaintext: String): String =
                Base64.getEncoder().encodeToString(plaintext.reversed().toByteArray())

            override fun decrypt(ciphertext: String): String =
                String(Base64.getDecoder().decode(ciphertext)).reversed()
        }
        val vault = EncryptedVault(context, testCipher)
        vault.putSecret(EncryptedVault.KEY_GITHUB_PAT, "ghp_test_token_123")
        assertTrue(vault.hasSecret(EncryptedVault.KEY_GITHUB_PAT))
        assertEquals("ghp_test_token_123", vault.getSecret(EncryptedVault.KEY_GITHUB_PAT))
        vault.removeSecret(EncryptedVault.KEY_GITHUB_PAT)
        assertFalse(vault.hasSecret(EncryptedVault.KEY_GITHUB_PAT))
    }

    @Test
    fun `home screen renders obsidian studio controls and dispatches editor and builder actions`() {
        val sampleProject = ProjectEntity(
            id = "p1",
            name = "Nexa Portfolio",
            rootPath = "/tmp/p1",
            frameworkType = "STATIC_WEB",
            entryFile = "index.html",
            fileCount = 4,
            sizeBytes = 4096
        )
        var openedEditor = false
        var launchedTool: String? = null

        composeTestRule.setContent {
            NexaCodeStudioTheme(darkTheme = true) {
                HomeScreen(
                    activeProject = sampleProject,
                    projects = listOf(sampleProject),
                    staticPort = 8080,
                    phpState = PhpEngineState.Stopped,
                    onOpenEditor = { openedEditor = true },
                    onOpenPreview = {},
                    onOpenProject = {},
                    onCreateFromTemplate = { _, _ -> },
                    onStartPhp = {},
                    onStopPhp = {},
                    onLaunchTool = { launchedTool = it }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("NEXA CODE STUDIO").assertIsDisplayed()
        composeTestRule.onNodeWithText("Nexa Portfolio").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_open_editor").performClick()
        assertTrue(openedEditor)

        composeTestRule.onNodeWithTag("home_tool_builder").performClick()
        assertEquals("BUILDER", launchedTool)
    }

    @Test
    fun `git engine initializes, commits, branches, and diffs files`() = runTest {
        val dir = Files.createTempDirectory("nexa_git_test").toFile()
        try {
            File(dir, "index.html").writeText("<h1>v1</h1>")
            val git = GitEngine()

            assertTrue(git.initRepository(dir, "main").isSuccess)
            val preCommit = git.getStatus(dir)
            assertTrue(preCommit.initialized)
            assertEquals("main", preCommit.currentBranch)
            assertTrue(preCommit.statuses.any { it.path == "index.html" && it.state == "ADDED" })

            val commit = git.commitAll(dir, "Initial commit").getOrThrow()
            assertEquals(2, commit.fileCount)

            val clean = git.getStatus(dir)
            assertTrue(clean.statuses.isEmpty())

            File(dir, "index.html").writeText("<h1>v2</h1>")
            val modified = git.getStatus(dir)
            assertTrue(modified.statuses.any { it.path == "index.html" && it.state == "MODIFIED" })

            val diff = git.diffFile(dir, "index.html")
            assertTrue(diff.contains("- <h1>v1</h1>"))
            assertTrue(diff.contains("+ <h1>v2</h1>"))

            assertTrue(git.createBranch(dir, "feature/ui", checkout = true).isSuccess)
            assertEquals("feature/ui", git.getStatus(dir).currentBranch)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `all five project templates create valid entry files`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val ws = ProjectWorkspaceManager(context)
        ProjectTemplate.entries.forEach { tpl ->
            val dir = ws.createProjectFromTemplate("Template ${tpl.id}", tpl, "tpl_${tpl.id}")
            assertTrue("Missing entry file for ${tpl.id}", File(dir, tpl.entryFile).exists())
        }
    }
}
