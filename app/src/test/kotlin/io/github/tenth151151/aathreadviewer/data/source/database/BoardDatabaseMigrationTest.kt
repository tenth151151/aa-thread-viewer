package io.github.tenth151151.aathreadviewer.data.source.database

import androidx.room3.Room
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import io.github.tenth151151.aathreadviewer.data.BoardType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 古い版のスキーマ (`app/schemas/`) で作ったファイルのデータベースを、今の [BoardDatabase] で開いて確かめる。 */
class BoardDatabaseMigrationTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `version 1のデータベースを開くと、板一覧を残したままversion 3になり、記録のテーブルが足される`() =
        runTest {
            val path = File(folder.root, "boards.db").path
            createDatabase(path, version = 1) { connection ->
                connection.execSQL(
                    "INSERT INTO boards (url, displayName, type) VALUES ('https://example.com/test/', 'テスト板', 'ZeroChannelPlus')",
                )
            }

            val database = Room.databaseBuilder<BoardDatabase>(path).setDriver(BundledSQLiteDriver()).build()
            val boards =
                try {
                    database.boardDao().observeAll().first()
                } finally {
                    database.close()
                }

            assertEquals(listOf(BoardEntity("https://example.com/test/", "テスト板", BoardType.ZeroChannelPlus, id = 1)), boards)
            assertEquals(3L, readLong(path, "PRAGMA user_version"))
            assertEquals(0L, readLong(path, "SELECT COUNT(*) FROM reading_positions"))
        }

    @Test
    fun `version 2のデータベースを開くと、板一覧と記録を残したままversion 3になり、記録のdatのレス数はnullになる`() =
        runTest {
            val path = File(folder.root, "boards.db").path
            createDatabase(path, version = 2) { connection ->
                connection.execSQL(
                    "INSERT INTO boards (url, displayName, type) VALUES ('https://example.com/test/', 'テスト板', 'ZeroChannelPlus')",
                )
                connection.execSQL(
                    "INSERT INTO reading_positions (boardUrl, threadKey, lastViewedNumber, readUpToNumber) " +
                        "VALUES ('https://example.com/test/', '100', 3, 10)",
                )
            }

            val database = Room.databaseBuilder<BoardDatabase>(path).setDriver(BundledSQLiteDriver()).build()
            val boards: List<BoardEntity>
            val position: ReadingPositionEntity?
            try {
                boards = database.boardDao().observeAll().first()
                position = database.readingPositionDao().find("https://example.com/test/", "100")
            } finally {
                database.close()
            }

            assertEquals(3L, readLong(path, "PRAGMA user_version"))
            assertEquals(listOf(BoardEntity("https://example.com/test/", "テスト板", BoardType.ZeroChannelPlus, id = 1)), boards)
            assertEquals(3, position?.lastViewedNumber)
            assertEquals(10, position?.readUpToNumber)
            assertEquals(1L, readLong(path, "SELECT COUNT(*) FROM reading_positions WHERE datPostCount IS NULL"))
        }

    // 単体テストの作業ディレクトリは、モジュールのディレクトリ (app/) である。
    private fun createDatabase(
        path: String,
        version: Int,
        insert: (SQLiteConnection) -> Unit,
    ) {
        val schema = File("schemas/${BoardDatabase::class.java.name}/$version.json").readText()
        val database =
            Json
                .parseToJsonElement(schema)
                .jsonObject
                .getValue("database")
                .jsonObject
        BundledSQLiteDriver().open(path).use { connection ->
            database.getValue("entities").jsonArray.map { it.jsonObject }.forEach { entity ->
                val tableName = entity.getValue("tableName").jsonPrimitive.content
                val indices = entity["indices"]?.jsonArray.orEmpty().map { it.jsonObject }
                (listOf(entity) + indices).forEach {
                    connection.execSQL(
                        it
                            .getValue("createSql")
                            .jsonPrimitive.content
                            .replace("\${TABLE_NAME}", tableName),
                    )
                }
            }
            database.getValue("setupQueries").jsonArray.forEach { connection.execSQL(it.jsonPrimitive.content) }
            connection.execSQL("PRAGMA user_version = $version")
            insert(connection)
        }
    }

    private fun readLong(
        path: String,
        sql: String,
    ): Long =
        BundledSQLiteDriver().open(path).use { connection ->
            connection.prepare(sql).use { statement ->
                statement.step()
                statement.getLong(0)
            }
        }
}
