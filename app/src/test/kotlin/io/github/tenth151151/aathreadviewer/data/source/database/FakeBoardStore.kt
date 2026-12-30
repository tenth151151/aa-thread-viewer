package io.github.tenth151151.aathreadviewer.data.source.database

import androidx.sqlite.SQLiteException
import io.github.tenth151151.aathreadviewer.data.Board
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 板をメモリに持つ板の保存。同じ URL の板を足そうとすると、本物と同じく足さずに false を返す。
 * [renameError] と [deleteError] を渡すと、それぞれの操作が、板を変えずにその例外を投げる。
 * 記録も消すように頼まれた板の URL は、[deletedReadingPositions] に残す。
 */
class FakeBoardStore(
    initial: List<Board> = emptyList(),
    private val renameError: SQLiteException? = null,
    private val deleteError: SQLiteException? = null,
) : BoardStore {
    private val boards = MutableStateFlow(initial)

    val deletedReadingPositions = mutableListOf<String>()

    override fun observeAll(): Flow<List<Board>> = boards

    override suspend fun insert(board: Board): Boolean {
        if (boards.value.any { it.url == board.url }) return false
        boards.value += board
        return true
    }

    override suspend fun rename(
        url: String,
        displayName: String,
    ) {
        renameError?.let { throw it }
        boards.value = boards.value.map { if (it.url == url) it.copy(displayName = displayName) else it }
    }

    override suspend fun delete(
        url: String,
        deleteReadingPositions: Boolean,
    ) {
        deleteError?.let { throw it }
        if (deleteReadingPositions) deletedReadingPositions += url
        boards.value = boards.value.filter { it.url != url }
    }
}
