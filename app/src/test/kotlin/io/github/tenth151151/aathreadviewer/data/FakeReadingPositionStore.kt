package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.CompletableDeferred

/**
 * 記録をメモリに持つ記録の保存。
 * [findError] を渡すと、読み出しがその例外を投げる。[saveErrors] の例外は、保存のたびに先頭から 1 つずつ投げ、そのときは保存しない。
 * [firstSaveGate] を渡すと、最初の保存は、完了させるまで書かない。
 */
class FakeReadingPositionStore(
    private val findError: Throwable? = null,
    saveErrors: List<Throwable> = emptyList(),
    private var firstSaveGate: CompletableDeferred<Unit>? = null,
) : ReadingPositionStore {
    private val positions = mutableMapOf<Pair<String, String>, ReadingPosition>()
    private val saveErrors = ArrayDeque(saveErrors)

    override suspend fun find(
        boardUrl: String,
        threadKey: String,
    ): ReadingPosition? {
        findError?.let { throw it }
        return positions[boardUrl to threadKey]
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
        positions[boardUrl to threadKey] = position
    }
}
