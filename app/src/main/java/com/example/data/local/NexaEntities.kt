package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val rootPath: String,
    val frameworkType: String, // STATIC_WEB, PHP_APP, HYBRID, TS_SPA
    val entryFile: String,
    val description: String = "",
    val isFavorite: Boolean = false,
    val sizeBytes: Long = 0L,
    val fileCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val lastOpenedAt: Long = System.currentTimeMillis(),
    val phpPort: Int = 8088,
    val phpDocRoot: String = "."
)

@Entity(tableName = "editor_tabs")
data class EditorTabEntity(
    @PrimaryKey val tabId: String,
    val projectId: String,
    val filePath: String,
    val displayName: String,
    val unsavedDraft: String? = null,
    val isDirty: Boolean = false,
    val cursorLine: Int = 1,
    val cursorColumn: Int = 1,
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "database_connections")
data class DatabaseConnectionEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val name: String,
    val engine: String, // SQLITE, MYSQL, MARIADB, POSTGRESQL
    val host: String,
    val port: Int,
    val databaseName: String,
    val username: String,
    val bridgeEndpointUrl: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "query_history")
data class QueryHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val connectionId: String,
    val sql: String,
    val rowCount: Int,
    val durationMs: Long,
    val succeeded: Boolean,
    val errorMessage: String? = null,
    val executedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "terminal_history")
data class TerminalHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: String,
    val command: String,
    val outputPreview: String,
    val exitCode: Int,
    val executedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "build_records")
data class BuildRecordEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val appName: String,
    val packageId: String,
    val buildMode: String, // WEBVIEW, HYBRID, NATIVE_COMPOSE, CUSTOM
    val artifactType: String, // DEBUG_APK, RELEASE_APK, AAB, GRADLE_SOURCE
    val versionCode: Int,
    val versionName: String,
    val status: String, // READY, QUEUED, SUCCEEDED, FAILED
    val outputPath: String = "",
    val logSummary: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "signing_keys")
data class SigningKeyEntity(
    @PrimaryKey val id: String,
    val alias: String,
    val keystorePath: String,
    val storeType: String, // PKCS12 or JKS
    val organization: String,
    val validityYears: Int,
    val sha256Fingerprint: String,
    val createdAt: Long = System.currentTimeMillis()
)
