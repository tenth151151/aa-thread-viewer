package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.CompletableDeferred

/**
 * 呼ばれるたびに、[ThreadListResult] を待つ [CompletableDeferred] を作って、[loads] か [refreshes] に足す Repository。
 * 呼び出しは、テストが [CompletableDeferred] を完了するまで待つ。
 */
class FakeThreadListRepository : ThreadListRepository {
    class Call(
        val boardUrl: String,
    ) {
        val result = CompletableDeferred<ThreadListResult>()
    }

    val loads = mutableListOf<Call>()
    val refreshes = mutableListOf<Call>()

    override suspend fun load(boardUrl: String): ThreadListResult {
        val call = Call(boardUrl)
        loads += call
        return call.result.await()
    }

    override suspend fun refresh(boardUrl: String): ThreadListResult {
        val call = Call(boardUrl)
        refreshes += call
        return call.result.await()
    }
}
