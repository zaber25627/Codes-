package com.example.data.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserWorkspaceProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val preferredTheme: String = "OBSIDIAN",
    val phpRemoteUrl: String? = null,
    val cloudBuildUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudProjectSnapshot(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val name: String = "",
    val frameworkType: String = "STATIC_WEB",
    val entryFile: String = "index.html",
    val description: String? = null,
    val fileCount: Long = 0L,
    val sizeBytes: Long = 0L,
    val favorite: Boolean = false,
    val manifestJson: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudBuildSnapshot(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val appName: String = "",
    val packageId: String = "",
    val buildMode: String = "WEBVIEW",
    val artifactType: String = "GRADLE_SOURCE",
    val versionCode: Long = 1L,
    val versionName: String = "1.0.0",
    val status: String = "READY",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
