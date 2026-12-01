package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProjectEntity::class,
        EditorTabEntity::class,
        DatabaseConnectionEntity::class,
        QueryHistoryEntity::class,
        TerminalHistoryEntity::class,
        BuildRecordEntity::class,
        SigningKeyEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class NexaDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun editorTabDao(): EditorTabDao
    abstract fun databaseConnectionDao(): DatabaseConnectionDao
    abstract fun terminalHistoryDao(): TerminalHistoryDao
    abstract fun appBuilderDao(): AppBuilderDao

    companion object {
        @Volatile
        private var INSTANCE: NexaDatabase? = null

        fun getInstance(context: Context): NexaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NexaDatabase::class.java,
                    "nexa_code_studio.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
