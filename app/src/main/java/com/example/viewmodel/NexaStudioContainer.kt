package com.example.viewmodel

import android.content.Context
import com.example.R
import com.example.builder.GradleProjectGenerator
import com.example.builder.ProjectAnalyzer
import com.example.builder.SigningKeyManager
import com.example.data.cloud.FirebaseSyncRepository
import com.example.data.local.NexaDatabase
import com.example.data.local.SettingsPreferencesStore
import com.example.data.workspace.ProjectWorkspaceManager
import com.example.runtime.HybridPhpRuntimeEngine
import com.example.runtime.LocalStaticHttpServer
import com.example.security.EncryptedVault
import com.example.tools.AiAssistantRepository
import com.example.tools.DeploymentEngine
import com.example.tools.GitEngine
import com.example.tools.SqliteManager
import com.google.firebase.firestore.FirebaseFirestore

class NexaStudioContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val database: NexaDatabase = NexaDatabase.getInstance(appContext)
    val workspaceManager: ProjectWorkspaceManager = ProjectWorkspaceManager(appContext)
    val settingsStore: SettingsPreferencesStore = SettingsPreferencesStore(appContext)
    val vault: EncryptedVault = EncryptedVault(appContext)
    val staticHttpServer: LocalStaticHttpServer = LocalStaticHttpServer()
    val phpEngine: HybridPhpRuntimeEngine = HybridPhpRuntimeEngine(appContext)
    val sqliteManager: SqliteManager = SqliteManager()
    val gitEngine: GitEngine = GitEngine()
    val deploymentEngine: DeploymentEngine = DeploymentEngine()
    val aiRepository: AiAssistantRepository = AiAssistantRepository()
    val projectAnalyzer: ProjectAnalyzer = ProjectAnalyzer()
    val signingKeyManager: SigningKeyManager = SigningKeyManager(appContext)
    val gradleGenerator: GradleProjectGenerator = GradleProjectGenerator()

    val firestore: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
    }
    val firebaseSyncRepository: FirebaseSyncRepository by lazy {
        FirebaseSyncRepository(firestore)
    }

    companion object {
        @Volatile
        private var instance: NexaStudioContainer? = null

        fun get(context: Context): NexaStudioContainer =
            instance ?: synchronized(this) {
                instance ?: NexaStudioContainer(context).also { instance = it }
            }
    }
}
