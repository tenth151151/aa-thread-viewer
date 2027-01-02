package io.github.tenth151151.aathreadviewer.data.source.database

import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * [ReadingPositionDao] で記録を保存するデータ源。
 * Room の問い合わせを動かすディスパッチャーは、データベースを作るときに渡すので (`DatabaseModule`)、ここでは切り替えない。
 * 同じディスパッチャーの scope で `CoroutineStart.UNDISPATCHED` のコルーチンから呼ぶと、最初に中断するまでは、呼び出し元のスレッドで動くことがある。
 */
class RoomReadingPositionStore
    @Inject
    constructor(
        private val dao: ReadingPositionDao,
    ) : ReadingPositionStore {
        override suspend fun find(
            boardUrl: String,
            threadKey: String,
        ): ReadingPosition? = dao.find(boardUrl, threadKey)?.toPosition()

        override fun observeByBoard(boardUrl: String): Flow<Map<String, ReadingPosition>> =
            dao
                .observeByBoard(boardUrl)
                .map { entities -> entities.associate { it.threadKey to it.toPosition() } }

        override suspend fun save(
            boardUrl: String,
            threadKey: String,
            position: ReadingPosition,
        ) {
            dao.upsert(ReadingPositionEntity(boardUrl, threadKey, position.lastViewed, position.readUpTo, position.datPostCount))
        }

        private fun ReadingPositionEntity.toPosition() = ReadingPosition(lastViewedNumber, readUpToNumber, datPostCount)
    }
