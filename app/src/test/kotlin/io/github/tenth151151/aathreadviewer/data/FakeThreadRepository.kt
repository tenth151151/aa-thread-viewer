package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.CompletableDeferred

/**
 * [result] が完了するまで待ってから、その結果を返す Repository。呼ばれた Uri は [requestedUris] に残す。
 * 板のスレッドを読む操作は、[boardThreadResult] が完了するまで待ってから、その結果を返す。呼ばれた (板の URL, スレッドのキー) は [requestedBoardThreads] に残す。
 * 板のスレッドを更新する操作は、[updateResult] が完了するまで待ってから、その結果を返す。呼ばれた (板の URL, スレッドのキー) は [requestedUpdates] に残す。[updateResult] は、続けて呼ぶ更新ごとに結果を変えられるよう、差し替えられる。
 */
class FakeThreadRepository(
    val result: CompletableDeferred<Result<LoadedThread>> = CompletableDeferred(),
    val boardThreadResult: CompletableDeferred<Result<LoadedThread>> = CompletableDeferred(),
    var updateResult: CompletableDeferred<Result<LoadedThread>> = CompletableDeferred(),
) : ThreadRepository {
    val requestedUris = mutableListOf<String>()
    val requestedBoardThreads = mutableListOf<Pair<String, String>>()
    val requestedUpdates = mutableListOf<Pair<String, String>>()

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

    override suspend fun updateBoardThread(
        boardUrl: String,
        threadKey: String,
    ): Result<LoadedThread> {
        requestedUpdates += boardUrl to threadKey
        return updateResult.await()
    }
}
