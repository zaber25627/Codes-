package com.example

import com.example.builder.AppBuildConfig
import com.example.builder.GradleProjectGenerator
import com.example.builder.ProjectAnalyzer
import com.example.runtime.LocalStaticHttpServer
import com.example.tools.DesignStudioGenerators
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.util.zip.ZipInputStream

class ExampleUnitTest {

    @Test
    fun `local static http server serves files and logs traffic`() {
        val dir = Files.createTempDirectory("nexa_http_test").toFile()
        try {
            File(dir, "index.html").writeText("<!DOCTYPE html><html><body><h1>Nexa</h1></body></html>")
            File(dir, "app.js").writeText("console.log('ready');")

            val server = LocalStaticHttpServer()
            val port = server.start(dir, preferredPort = 0)
            assertTrue(port > 0)

            val conn = URL("http://127.0.0.1:$port/index.html").openConnection() as HttpURLConnection
            assertEquals(200, conn.responseCode)
            assertTrue(conn.contentType.startsWith("text/html"))
            val body = conn.inputStream.bufferedReader().readText()
            assertTrue(body.contains("<h1>Nexa</h1>"))
            conn.disconnect()

            val notFound = URL("http://127.0.0.1:$port/missing.js").openConnection() as HttpURLConnection
            assertEquals(404, notFound.responseCode)
            notFound.disconnect()

            Thread.sleep(50)
            assertTrue(server.traffic.value.any { it.path == "/index.html" && it.statusCode == 200 })
            assertTrue(server.traffic.value.any { it.path == "/missing.js" && it.statusCode == 404 })
            server.stop()
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `project analyzer and module 23 gradle generator work end to end`() = runTest {
        val srcDir = Files.createTempDirectory("nexa_web_src").toFile()
        val outDir = Files.createTempDirectory("nexa_gradle_out").toFile()
        val zipFile = File.createTempFile("nexa_export_", ".zip")
        try {
            File(srcDir, "index.php").writeText("<?php session_start(); echo 'ok'; ?>")
            File(srcDir, "app.js").writeText("fetch('/api/users.php');")
            File(srcDir, "style.css").writeText("body { color: #fff; }")

            val analyzer = ProjectAnalyzer()
            val report = analyzer.analyze(srcDir, "ShopApp")
            assertTrue(report.requiresPhpBackend)
            assertTrue(report.usesAuthOrSessions)
            assertEquals("HYBRID", report.recommendedMode)
            assertTrue(report.apiEndpoints.contains("/api/users.php"))

            val generator = GradleProjectGenerator()
            val incompleteCfg = AppBuildConfig(
                appName = "ShopApp",
                packageId = "com.nexa.shopapp",
                artifactType = "RELEASE_APK",
                phpRemoteBackendUrl = "",
                signingKeyAlias = ""
            )
            val failedQa = generator.runQaChecks(incompleteCfg, report)
            assertFalse(failedQa.overallReady)

            val readyCfg = incompleteCfg.copy(
                phpRemoteBackendUrl = "https://php.example.com",
                signingKeyAlias = "nexa_release"
            )
            val passedQa = generator.runQaChecks(readyCfg, report)
            assertTrue(passedQa.overallReady)

            generator.generateGradleWorkspace(srcDir, outDir, readyCfg)
            assertTrue(File(outDir, "settings.gradle.kts").exists())
            assertTrue(File(outDir, "app/build.gradle.kts").exists())
            assertTrue(File(outDir, "app/src/main/AndroidManifest.xml").exists())
            assertTrue(File(outDir, "app/src/main/assets/www/app.js").exists())
            assertFalse(File(outDir, "app/src/main/assets/www/index.php").exists())

            generator.zipDirectory(outDir, zipFile)
            assertTrue(zipFile.length() > 500)
            val entries = mutableListOf<String>()
            ZipInputStream(zipFile.inputStream()).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    entries.add(e.name)
                    e = zis.nextEntry
                }
            }
            assertTrue(entries.any { it.endsWith("app/build.gradle.kts") })
        } finally {
            srcDir.deleteRecursively()
            outDir.deleteRecursively()
            zipFile.delete()
        }
    }

    @Test
    fun `design studio generators emit valid css snippets`() {
        val grad = DesignStudioGenerators.generateGradientCss("#FF7A18", "#080B10", 135)
        assertTrue(grad.contains("linear-gradient(135deg, #FF7A18 0%, #080B10 100%)"))
        val btn = DesignStudioGenerators.generateButtonCss("#FF7A18", "#080B10", 12)
        assertTrue(btn.contains("border-radius: 12px"))
    }
}
