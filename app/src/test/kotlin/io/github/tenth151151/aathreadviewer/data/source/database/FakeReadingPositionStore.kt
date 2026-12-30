package io.github.tenth151151.aathreadviewer.data.source.database

import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * 記録をメモリに持つ記録の保存。
 * [findError] を渡すと、読み出しがその例外を投げる。[saveErrors] の例外は、保存のたびに先頭から 1 つずつ投げ、そのときは保存しない。
 * [firstSaveGate] を渡すと、最初の保存は、完了させるまで書かない。
 * [observeErrors] の例外は、板の記録の Flow を集めるたびに先頭から 1 つずつ使い、その集め方では、今の記録を 1 回出してから投げる。
 */
class FakeReadingPositionStore(
    private val findError: Throwable? = null,
    saveErrors: List<Throwable> = emptyList(),
    private var firstSaveGate: CompletableDeferred<Unit>? = null,
    observeErrors: List<Throwable> = emptyList(),
) : ReadingPositionStore {
    private val positions = MutableStateFlow(emptyMap<Pair<String, String>, ReadingPosition>())
    private val saveErrors = ArrayDeque(saveErrors)
    private val observeErrors = ArrayDeque(observeErrors)

    override suspend fun find(
        boardUrl: String,
        threadKey: String,
    ): ReadingPosition? {
        findError?.let { throw it }
        return positions.value[boardUrl to threadKey]
    }

    override fun observeByBoard(boardUrl: String): Flow<Map<String, ReadingPosition>> =
        flow {
            val error = observeErrors.removeFirstOrNull()
            if (error != null) {
                emit(positionsOf(boardUrl, positions.value))
                throw error
            }
            positions.map { positionsOf(boardUrl, it) }.collect { emit(it) }
        }

    override suspend fun save(
        boardUrl: String,
        threadKey: String,
        position: ReadingPosition,
    ) {
        val gate = firstSaveGate
        firstSaveGate = null
        gate?.await()
        saveErrors.removeFirstOrNull()?.let { throw it }
        positions.update { it + ((boardUrl to threadKey) to position) }
    }

    private fun positionsOf(
        boardUrl: String,
        all: Map<Pair<String, String>, ReadingPosition>,
    ): Map<String, ReadingPosition> = all.filterKeys { it.first == boardUrl }.mapKeys { it.key.second }
}
