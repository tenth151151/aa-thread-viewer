package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** 板をメモリに持つ板の保存。同じ URL の板を足そうとすると、本物と同じく足さずに false を返す。 */
class FakeBoardStore(
    initial: List<Board> = emptyList(),
) : BoardStore {
    private val boards = MutableStateFlow(initial)

    override fun observeAll(): Flow<List<Board>> = boards

    override suspend fun insert(board: Board): Boolean {
        if (boards.value.any { it.url == board.url }) return false
        boards.value += board
        return true
    }
}
