package io.github.tenth151151.aathreadviewer.data.source.database

import androidx.room3.Room
import androidx.sqlite.SQLiteException
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import io.github.tenth151151.aathreadviewer.data.BoardType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

/**
 * 読めないファイルのデータベースで、[RoomBoardStore.observeAll] が終わる例外の型を確かめる。
 * [kotlinx.coroutines.CancellationException] は [IllegalStateException] の子なので、型はそのまま比べる。
 */
class RoomBoardStoreReadFailureTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val path by lazy { File(folder.root, "boards.db").path }

    @Test
    fun `ファイル全体がSQLiteの形ではないときは、SQLiteExceptionで終わる`() =
        runTest {
            File(path).writeBytes(ByteArray(8192) { 0x5a })

            assertEquals(SQLiteException::class.java, observeFailure()?.javaClass)
        }

    @Test
    fun `boardsのデータのページだけが壊れているときは、SQLiteExceptionで終わる`() =
        runTest {
            createDatabase()
            val pageSize = readLong("PRAGMA page_size")
            val rootPage = readLong("SELECT rootpage FROM sqlite_master WHERE name = 'boards'")
            RandomAccessFile(path, "rw").use { file ->
                file.seek((rootPage - 1) * pageSize)
                file.write(ByteArray(pageSize.toInt()) { 0x5a })
            }

            assertEquals(SQLiteException::class.java, observeFailure()?.javaClass)
        }

    @Test
    fun `identity hashが違うときは、IllegalStateExceptionで終わる`() =
        runTest {
            createDatabase()
            execute("UPDATE room_master_table SET identity_hash = 'different'")

            assertEquals(IllegalStateException::class.java, observeFailure()?.javaClass)
        }

    @Test
    fun `versionが今より新しいときは、IllegalStateExceptionで終わり、板の行は残る`() =
        runTest {
            createDatabase()
            val currentVersion = readLong("PRAGMA user_version")
            execute("PRAGMA user_version = ${currentVersion + 1}")

            assertEquals(IllegalStateException::class.java, observeFailure()?.javaClass)
            assertEquals(1L, readLong("SELECT COUNT(*) FROM boards"))
        }

    @Test
    fun `ロックのファイルの場所がディレクトリのときは、IllegalStateExceptionで終わる`() =
        runTest {
            createDatabase()
            val lock = File("$path.lck")
            lock.delete()
            check(lock.mkdir())

            assertEquals(IllegalStateException::class.java, observeFailure()?.javaClass)
        }

    private fun openDatabase(): BoardDatabase = Room.databaseBuilder<BoardDatabase>(path).setDriver(BundledSQLiteDriver()).build()

    // 板が 1 つある、今の版のデータベースを作って閉じる。
    private suspend fun createDatabase() {
        val database = openDatabase()
        try {
            database.boardDao().insert(BoardEntity("https://example.com/test/", "テスト板", BoardType.ZeroChannelPlus))
        } finally {
            database.close()
        }
    }

    // 一覧を出せたときは null を返す。
    private suspend fun observeFailure(): Throwable? {
        val database = openDatabase()
        return try {
            runCatching { RoomBoardStore(database.boardDao()).observeAll().first() }.exceptionOrNull()
        } finally {
            database.close()
        }
    }

    private fun execute(sql: String) {
        BundledSQLiteDriver().open(path).use { it.execSQL(sql) }
    }

    private fun readLong(sql: String): Long =
        BundledSQLiteDriver().open(path).use { connection ->
            connection.prepare(sql).use { statement ->
                statement.step()
                statement.getLong(0)
            }
        }
}
