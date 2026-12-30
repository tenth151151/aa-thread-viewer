package io.github.tenth151151.aathreadviewer.data.source.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface BoardDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(board: BoardEntity): Long

    @Query("SELECT * FROM boards ORDER BY id")
    fun observeAll(): Flow<List<BoardEntity>>

    @Query("UPDATE boards SET displayName = :displayName WHERE url = :url")
    suspend fun rename(
        url: String,
        displayName: String,
    )

    @Query("DELETE FROM boards WHERE url = :url")
    suspend fun delete(url: String)

    @Query("DELETE FROM reading_positions WHERE boardUrl = :boardUrl")
    suspend fun deleteReadingPositions(boardUrl: String)

    /** URL が [url] の板の行と、その板のスレッドの記録を、1 つのトランザクションで消す。 */
    @Transaction
    suspend fun deleteWithReadingPositions(url: String) {
        delete(url)
        deleteReadingPositions(url)
    }
}
