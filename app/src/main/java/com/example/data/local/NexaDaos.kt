package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY lastOpenedAt DESC")
    fun observeAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(project: ProjectEntity)

    @Query("UPDATE projects SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("UPDATE projects SET lastOpenedAt = :timestamp WHERE id = :id")
    suspend fun touchLastOpened(id: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE projects SET sizeBytes = :sizeBytes, fileCount = :fileCount WHERE id = :id")
    suspend fun updateStats(id: String, sizeBytes: Long, fileCount: Int)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface EditorTabDao {
    @Query("SELECT * FROM editor_tabs WHERE projectId = :projectId ORDER BY sortOrder ASC")
    fun observeTabsForProject(projectId: String): Flow<List<EditorTabEntity>>

    @Query("SELECT * FROM editor_tabs WHERE projectId = :projectId ORDER BY sortOrder ASC")
    suspend fun getTabsForProject(projectId: String): List<EditorTabEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tab: EditorTabEntity)

    @Query("DELETE FROM editor_tabs WHERE tabId = :tabId")
    suspend fun deleteTab(tabId: String)

    @Query("DELETE FROM editor_tabs WHERE projectId = :projectId")
    suspend fun clearProjectTabs(projectId: String)
}

@Dao
interface DatabaseConnectionDao {
    @Query("SELECT * FROM database_connections ORDER BY createdAt DESC")
    fun observeConnections(): Flow<List<DatabaseConnectionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(connection: DatabaseConnectionEntity)

    @Query("DELETE FROM database_connections WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM query_history WHERE connectionId = :connectionId ORDER BY executedAt DESC LIMIT 50")
    fun observeHistory(connectionId: String): Flow<List<QueryHistoryEntity>>

    @Insert
    suspend fun insertHistory(entry: QueryHistoryEntity)
}

@Dao
interface TerminalHistoryDao {
    @Query("SELECT * FROM terminal_history WHERE sessionId = :sessionId ORDER BY executedAt ASC LIMIT 200")
    fun observeSessionHistory(sessionId: String): Flow<List<TerminalHistoryEntity>>

    @Insert
    suspend fun insert(entry: TerminalHistoryEntity)

    @Query("DELETE FROM terminal_history WHERE sessionId = :sessionId")
    suspend fun clearSession(sessionId: String)
}

@Dao
interface AppBuilderDao {
    @Query("SELECT * FROM build_records WHERE projectId = :projectId ORDER BY createdAt DESC")
    fun observeBuildsForProject(projectId: String): Flow<List<BuildRecordEntity>>

    @Query("SELECT * FROM build_records ORDER BY createdAt DESC LIMIT 50")
    fun observeAllBuilds(): Flow<List<BuildRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBuild(record: BuildRecordEntity)

    @Query("SELECT * FROM signing_keys ORDER BY createdAt DESC")
    fun observeSigningKeys(): Flow<List<SigningKeyEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSigningKey(key: SigningKeyEntity)

    @Query("DELETE FROM signing_keys WHERE id = :id")
    suspend fun deleteSigningKey(id: String)
}
