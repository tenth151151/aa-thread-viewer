package io.github.tenth151151.aathreadviewer.data.source.database

import io.github.tenth151151.aathreadviewer.data.Board
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * [BoardDao] で板を保存するデータ源。
 * Room の問い合わせは、データベースを作るときに渡したディスパッチャーで動くので (`DatabaseModule`)、ここでは切り替えない。
 */
class RoomBoardStore
    @Inject
    constructor(
        private val dao: BoardDao,
    ) : BoardStore {
        override fun observeAll(): Flow<List<Board>> =
            dao.observeAll().map { boards ->
                boards.map { Board(it.url, it.displayName, it.type) }
            }

        override suspend fun insert(board: Board): Boolean =
            dao.insert(BoardEntity(board.url, board.displayName, board.type)) != INSERT_IGNORED

        override suspend fun rename(
            url: String,
            displayName: String,
        ) {
            dao.rename(url, displayName)
        }

        override suspend fun delete(
            url: String,
            deleteReadingPositions: Boolean,
        ) {
            if (deleteReadingPositions) dao.deleteWithReadingPositions(url) else dao.delete(url)
        }

        private companion object {
            // 同じ URL があって足さなかった挿入が返す値 (BoardDao.insert の IGNORE)。
            const val INSERT_IGNORED = -1L
        }
    }
