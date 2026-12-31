package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.map

/**
 * [emitBoards] で出した一覧を、そのまま出す Repository。出すまでは何も出さない。
 * [failBoards] を呼ぶと、一覧の Flow が、渡した例外で終わる。
 * [resetBoards] を呼ぶと、次に集め始めた側には、次に出すまで何も出さない。
 * [addBoard]、[renameBoard]、[deleteBoard] は、[addResult]、[renameResult]、[deleteResult] が完了するまで待ってから、その結果を返す。
 * 呼ばれた引数は、[addedInputs]、[renamed]、[deleted] に残す。
 */
class FakeBoardRepository(
    val addResult: CompletableDeferred<AddBoardResult> = CompletableDeferred(),
    val renameResult: CompletableDeferred<RenameBoardResult> = CompletableDeferred(),
    val deleteResult: CompletableDeferred<DeleteBoardResult> = CompletableDeferred(),
) : BoardRepository {
    private val boards = MutableSharedFlow<Result<List<Board>>>(replay = 1)
    val addedInputs = mutableListOf<String>()

    /** [renameBoard] に渡された URL と表示名の組。 */
    val renamed = mutableListOf<Pair<String, String>>()

    /** [deleteBoard] に渡された URL とデータも消すかの組。 */
    val deleted = mutableListOf<Pair<String, Boolean>>()

    fun emitBoards(value: List<Board>) {
        check(boards.tryEmit(Result.success(value)))
    }

    /** 一覧の Flow を今集めている数。 */
    val collectorCount: Int get() = boards.subscriptionCount.value

    fun failBoards(cause: Throwable) {
        check(boards.tryEmit(Result.failure(cause)))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun resetBoards() {
        boards.resetReplayCache()
    }

    override fun observeBoards(): Flow<List<Board>> = boards.map { it.getOrThrow() }

    override suspend fun addBoard(input: String): AddBoardResult {
        addedInputs += input
        return addResult.await()
    }

    override suspend fun renameBoard(
        url: String,
        displayName: String,
    ): RenameBoardResult {
        renamed += url to displayName
        return renameResult.await()
    }

    override suspend fun deleteBoard(
        url: String,
        deleteData: Boolean,
    ): DeleteBoardResult {
        deleted += url to deleteData
        return deleteResult.await()
    }
}
