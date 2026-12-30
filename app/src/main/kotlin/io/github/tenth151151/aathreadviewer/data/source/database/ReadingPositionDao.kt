package io.github.tenth151151.aathreadviewer.data.source.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingPositionDao {
    @Query("SELECT * FROM reading_positions WHERE boardUrl = :boardUrl AND threadKey = :threadKey")
    suspend fun find(
        boardUrl: String,
        threadKey: String,
    ): ReadingPositionEntity?

    @Query("SELECT * FROM reading_positions WHERE boardUrl = :boardUrl")
    fun observeByBoard(boardUrl: String): Flow<List<ReadingPositionEntity>>

    // `@Upsert` は使わない。JVM の単体テストでは、主キーが重なる 2 回目の書き込みが失敗するためである。
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(position: ReadingPositionEntity)
}
