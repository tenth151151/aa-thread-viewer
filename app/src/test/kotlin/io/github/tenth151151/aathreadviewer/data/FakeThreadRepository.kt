package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.CompletableDeferred

/**
 * [result] が完了するまで待ってから、その結果を返す Repository。呼ばれた Uri は [requestedUris] に残す。
 * 板のスレッドを読む操作は、[boardThreadResult] が完了するまで待ってから、その結果を返す。呼ばれた (板の URL, スレッドのキー) は [requestedBoardThreads] に残す。
 */
class FakeThreadRepository(
    val result: CompletableDeferred<Result<LoadedThread>> = CompletableDeferred(),
    val boardThreadResult: CompletableDeferred<Result<LoadedThread>> = CompletableDeferred(),
) : ThreadRepository {
    val requestedUris = mutableListOf<String>()
    val requestedBoardThreads = mutableListOf<Pair<String, String>>()

    override suspend fun loadThread(uri: String): Result<LoadedThread> {
        requestedUris += uri
        return result.await()
    }

    override suspend fun loadBoardThread(
        boardUrl: String,
        threadKey: String,
    ): Result<LoadedThread> {
        requestedBoardThreads += boardUrl to threadKey
        return boardThreadResult.await()
    }
}
