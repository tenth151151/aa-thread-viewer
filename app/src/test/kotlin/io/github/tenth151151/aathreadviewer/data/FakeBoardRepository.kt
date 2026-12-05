package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.map

/**
 * [emitBoards] で出した一覧を、そのまま出す Repository。出すまでは何も出さない。
 * [failBoards] を呼ぶと、一覧の Flow が、渡した例外で終わる。
 * [addBoard] は [addResult] が完了するまで待ってから、その結果を返す。呼ばれた入力は [addedInputs] に残す。
 */
class FakeBoardRepository(
    val addResult: CompletableDeferred<AddBoardResult> = CompletableDeferred(),
) : BoardRepository {
    private val boards = MutableSharedFlow<Result<List<Board>>>(replay = 1)
    val addedInputs = mutableListOf<String>()

    fun emitBoards(value: List<Board>) {
        check(boards.tryEmit(Result.success(value)))
    }

    fun failBoards(cause: Throwable) {
        check(boards.tryEmit(Result.failure(cause)))
    }

    override fun observeBoards(): Flow<List<Board>> = boards.map { it.getOrThrow() }

    override suspend fun addBoard(input: String): AddBoardResult {
        addedInputs += input
        return addResult.await()
    }
}
