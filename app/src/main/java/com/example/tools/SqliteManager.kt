package com.example.tools

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class SqlColumnInfo(
    val cid: Int,
    val name: String,
    val type: String,
    val notNull: Boolean,
    val defaultValue: String?,
    val isPrimaryKey: Boolean
)

data class SqlTableSchema(
    val name: String,
    val columns: List<SqlColumnInfo>,
    val indexes: List<String>,
    val foreignKeys: List<String>,
    val rowCount: Int
)

data class SqlExecutionResult(
    val columns: List<String>,
    val rows: List<List<String>>,
    val affectedRows: Int,
    val durationMs: Long,
    val message: String
)

class SqliteManager(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    suspend fun inspectSchema(dbFile: File): Result<List<SqlTableSchema>> = withContext(Dispatchers.IO) {
        try {
            dbFile.parentFile?.mkdirs()
            val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            db.use { sqlite ->
                val tables = mutableListOf<String>()
                sqlite.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata' ORDER BY name",
                    null
                ).use { c ->
                    while (c.moveToNext()) tables.add(c.getString(0))
                }

                val schemas = tables.map { tableName ->
                    val cols = mutableListOf<SqlColumnInfo>()
                    sqlite.rawQuery("PRAGMA table_info(\"$tableName\")", null).use { c ->
                        while (c.moveToNext()) {
                            cols.add(
                                SqlColumnInfo(
                                    cid = c.getInt(0),
                                    name = c.getString(1),
                                    type = c.getString(2).ifBlank { "TEXT" },
                                    notNull = c.getInt(3) == 1,
                                    defaultValue = if (c.isNull(4)) null else c.getString(4),
                                    isPrimaryKey = c.getInt(5) > 0
                                )
                            )
                        }
                    }

                    val indexes = mutableListOf<String>()
                    sqlite.rawQuery("PRAGMA index_list(\"$tableName\")", null).use { c ->
                        while (c.moveToNext()) indexes.add(c.getString(1))
                    }

                    val fks = mutableListOf<String>()
                    sqlite.rawQuery("PRAGMA foreign_key_list(\"$tableName\")", null).use { c ->
                        while (c.moveToNext()) {
                            fks.add("${c.getString(3)} -> ${c.getString(2)}(${c.getString(4)})")
                        }
                    }

                    var count = 0
                    sqlite.rawQuery("SELECT COUNT(*) FROM \"$tableName\"", null).use { c ->
                        if (c.moveToFirst()) count = c.getInt(0)
                    }

                    SqlTableSchema(tableName, cols, indexes, fks, count)
                }
                Result.success(schemas)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun executeQuery(dbFile: File, sql: String): Result<SqlExecutionResult> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            dbFile.parentFile?.mkdirs()
            val trimmed = sql.trim()
            require(trimmed.isNotEmpty()) { "SQL query cannot be empty" }
            val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            db.use { sqlite ->
                val isSelect = trimmed.uppercase().let {
                    it.startsWith("SELECT") || it.startsWith("PRAGMA") || it.startsWith("WITH") || it.startsWith("EXPLAIN")
                }
                if (isSelect) {
                    sqlite.rawQuery(trimmed, null).use { cursor ->
                        val cols = cursor.columnNames.toList()
                        val rows = mutableListOf<List<String>>()
                        while (cursor.moveToNext() && rows.size < 500) {
                            rows.add(readRow(cursor, cols.size))
                        }
                        Result.success(
                            SqlExecutionResult(
                                columns = cols,
                                rows = rows,
                                affectedRows = rows.size,
                                durationMs = System.currentTimeMillis() - start,
                                message = "Returned ${rows.size} row(s)"
                            )
                        )
                    }
                } else {
                    val statements = trimmed.split(";").map { it.trim() }.filter { it.isNotEmpty() }
                    sqlite.beginTransaction()
                    try {
                        statements.forEach { stmt -> sqlite.execSQL(stmt) }
                        sqlite.setTransactionSuccessful()
                    } finally {
                        sqlite.endTransaction()
                    }
                    Result.success(
                        SqlExecutionResult(
                            columns = emptyList(),
                            rows = emptyList(),
                            affectedRows = statements.size,
                            durationMs = System.currentTimeMillis() - start,
                            message = "Executed ${statements.size} statement(s) successfully"
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportSqlDump(dbFile: File): Result<String> = withContext(Dispatchers.IO) {
        try {
            val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            val sb = StringBuilder("-- NEXA CODE STUDIO SQLite Export\n\n")
            db.use { sqlite ->
                val createStmts = mutableListOf<Pair<String, String>>()
                sqlite.rawQuery(
                    "SELECT name, sql FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata' AND sql IS NOT NULL",
                    null
                ).use { c ->
                    while (c.moveToNext()) createStmts.add(c.getString(0) to c.getString(1))
                }
                for ((tableName, ddl) in createStmts) {
                    sb.append(ddl).append(";\n")
                    sqlite.rawQuery("SELECT * FROM \"$tableName\"", null).use { rows ->
                        val cols = rows.columnNames
                        while (rows.moveToNext()) {
                            val vals = cols.indices.joinToString(", ") { i ->
                                when (rows.getType(i)) {
                                    Cursor.FIELD_TYPE_NULL -> "NULL"
                                    Cursor.FIELD_TYPE_INTEGER -> rows.getLong(i).toString()
                                    Cursor.FIELD_TYPE_FLOAT -> rows.getDouble(i).toString()
                                    else -> "'" + rows.getString(i).replace("'", "''") + "'"
                                }
                            }
                            sb.append("INSERT INTO \"$tableName\" (${cols.joinToString(", ") { "\"$it\"" }}) VALUES ($vals);\n")
                        }
                    }
                    sb.append("\n")
                }
            }
            Result.success(sb.toString())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun executeRemoteBridgeQuery(
        bridgeUrl: String,
        engine: String,
        host: String,
        port: Int,
        databaseName: String,
        username: String,
        password: String,
        sql: String
    ): Result<SqlExecutionResult> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (bridgeUrl.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Remote $engine requires a configured SQL Bridge HTTPS URL on the connection.")
            )
        }
        try {
            val bodyJson = JSONObject().apply {
                put("engine", engine)
                put("host", host)
                put("port", port)
                put("database", databaseName)
                put("username", username)
                put("password", password) // Never logged
                put("sql", sql)
            }.toString()
            val req = Request.Builder()
                .url(bridgeUrl.trimEnd('/') + "/query")
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("SQL Bridge HTTP ${resp.code}"))
                }
                val json = JSONObject(raw)
                val colsJson = json.optJSONArray("columns")
                val rowsJson = json.optJSONArray("rows")
                val cols = buildList {
                    if (colsJson != null) for (i in 0 until colsJson.length()) add(colsJson.getString(i))
                }
                val rows = buildList {
                    if (rowsJson != null) {
                        for (i in 0 until rowsJson.length()) {
                            val r = rowsJson.getJSONArray(i)
                            add((0 until r.length()).map { j -> r.optString(j, "NULL") })
                        }
                    }
                }
                Result.success(
                    SqlExecutionResult(
                        columns = cols,
                        rows = rows,
                        affectedRows = json.optInt("affectedRows", rows.size),
                        durationMs = System.currentTimeMillis() - start,
                        message = json.optString("message", "Query executed on $engine")
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun readRow(cursor: Cursor, colCount: Int): List<String> =
        (0 until colCount).map { idx ->
            when (cursor.getType(idx)) {
                Cursor.FIELD_TYPE_NULL -> "NULL"
                Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(idx).toString()
                Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(idx).toString()
                Cursor.FIELD_TYPE_BLOB -> "<BLOB ${cursor.getBlob(idx).size}B>"
                else -> cursor.getString(idx) ?: ""
            }
        }
}
