package com.example.data.cloud

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.coroutines.cancellation.CancellationException

class FirebaseSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Google Sign-In required before accessing cloud sync.")

    fun observeCloudProjects(userId: String): Flow<List<CloudProjectSnapshot>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/projects"
        emitAll(
            db.collection("users").document(userId).collection("projects")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudProjectSnapshot::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudBuilds(userId: String): Flow<List<CloudBuildSnapshot>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/builds"
        emitAll(
            db.collection("users").document(userId).collection("builds")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudBuildSnapshot::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertUserProfile(
        displayName: String,
        email: String?,
        preferredTheme: String,
        phpRemoteUrl: String?,
        cloudBuildUrl: String?
    ): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            val safeName = displayName.trim().ifBlank { "Developer" }.take(80)
            val theme = if (preferredTheme == "LIGHT") "LIGHT" else "OBSIDIAN"
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "displayName" to safeName,
                    "preferredTheme" to theme,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                email?.take(120)?.let { updates["email"] = it }
                phpRemoteUrl?.take(300)?.let { updates["phpRemoteUrl"] = it }
                cloudBuildUrl?.take(300)?.let { updates["cloudBuildUrl"] = it }
                docRef.update(updates).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "email" to email?.take(120),
                    "preferredTheme" to theme,
                    "phpRemoteUrl" to phpRemoteUrl?.take(300),
                    "cloudBuildUrl" to cloudBuildUrl?.take(300),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncProjectSnapshot(
        projectId: String,
        name: String,
        frameworkType: String,
        entryFile: String,
        description: String?,
        fileCount: Int,
        sizeBytes: Long,
        favorite: Boolean,
        manifestJson: String?
    ): Result<Unit> {
        var docPath = "users/unknown/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
                "Project ID contains unsupported characters for cloud sync."
            }
            val safeFramework = when (frameworkType) {
                "STATIC_WEB", "PHP_APP", "HYBRID", "TS_SPA" -> frameworkType
                else -> "STATIC_WEB"
            }
            val docRef = db.collection("users").document(uid)
                .collection("projects").document(projectId)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "name" to name.trim().ifBlank { "Untitled" }.take(80),
                    "frameworkType" to safeFramework,
                    "entryFile" to entryFile.ifBlank { "index.html" }.take(120),
                    "fileCount" to fileCount.coerceIn(0, 5000).toLong(),
                    "sizeBytes" to sizeBytes.coerceAtLeast(0L),
                    "favorite" to favorite,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                description?.take(400)?.let { updates["description"] = it }
                manifestJson?.take(200_000)?.let { updates["manifestJson"] = it }
                docRef.update(updates).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "projectId" to projectId,
                    "name" to name.trim().ifBlank { "Untitled" }.take(80),
                    "frameworkType" to safeFramework,
                    "entryFile" to entryFile.ifBlank { "index.html" }.take(120),
                    "description" to description?.take(400),
                    "fileCount" to fileCount.coerceIn(0, 5000).toLong(),
                    "sizeBytes" to sizeBytes.coerceAtLeast(0L),
                    "favorite" to favorite,
                    "manifestJson" to manifestJson?.take(200_000),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudProject(projectId: String): Result<Unit> {
        var docPath = "users/unknown/projects/$projectId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("projects").document(projectId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordCloudBuild(
        buildId: String,
        projectId: String,
        appName: String,
        packageId: String,
        buildMode: String,
        artifactType: String,
        versionCode: Int,
        versionName: String,
        status: String
    ): Result<Unit> {
        var docPath = "users/unknown/builds/$buildId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("builds").document(buildId)
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "projectId" to projectId.take(128),
                "appName" to appName.take(40).ifBlank { "Nexa App" },
                "packageId" to packageId.take(120).ifBlank { "com.nexa.app" },
                "buildMode" to buildMode,
                "artifactType" to artifactType,
                "versionCode" to versionCode.coerceAtLeast(1).toLong(),
                "versionName" to versionName.take(30).ifBlank { "1.0.0" },
                "status" to status,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }
}
