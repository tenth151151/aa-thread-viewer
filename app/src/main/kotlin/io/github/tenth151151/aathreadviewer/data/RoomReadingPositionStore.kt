package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.di.AatvDispatchers
import io.github.tenth151151.aathreadviewer.di.Dispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** [ReadingPositionDao] で記録を保存するデータ源。読み書きは [dispatcher] に切り替えて行う。 */
class RoomReadingPositionStore
    @Inject
    constructor(
        private val dao: ReadingPositionDao,
        @Dispatcher(AatvDispatchers.IO) private val dispatcher: CoroutineDispatcher,
    ) : ReadingPositionStore {
        override suspend fun find(
            boardUrl: String,
            threadKey: String,
        ): ReadingPosition? =
            withContext(dispatcher) {
                dao.find(boardUrl, threadKey)?.let { ReadingPosition(it.lastViewedNumber, it.readUpToNumber) }
            }

        override suspend fun save(
            boardUrl: String,
            threadKey: String,
            position: ReadingPosition,
        ) {
            withContext(dispatcher) {
                dao.upsert(ReadingPositionEntity(boardUrl, threadKey, position.lastViewed, position.readUpTo))
            }
        }
    }
