package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 呼ばれるたびに、[ThreadListResult] を待つ [CompletableDeferred] を作って、[loads] か [refreshes] に足す Repository。
 * 呼び出しは、テストが [CompletableDeferred] を完了するまで待つ。
 * 保存済みのキーの Flow は、[setSavedThreadKeys] で決めた集合を出す (決めていない板は空の集合)。
 */
class FakeThreadListRepository : ThreadListRepository {
    class Call(
        val boardUrl: String,
    ) {
        val result = CompletableDeferred<ThreadListResult>()
    }

    val loads = mutableListOf<Call>()
    val refreshes = mutableListOf<Call>()

    /** 保存済みのキーの Flow を求められた板の URL。求められた順。 */
    val requestedSavedKeys = mutableListOf<String>()

    private val savedKeys = mutableMapOf<String, MutableStateFlow<Set<String>>>()

    /** [boardUrl] の保存済みのキーの Flow が出す集合を、[keys] にする。 */
    fun setSavedThreadKeys(
        boardUrl: String,
        keys: Set<String>,
    ) {
        savedKeys.getOrPut(boardUrl) { MutableStateFlow(emptySet()) }.value = keys
    }

    override fun savedThreadKeys(boardUrl: String): Flow<Set<String>> {
        requestedSavedKeys += boardUrl
        return savedKeys.getOrPut(boardUrl) { MutableStateFlow(emptySet()) }
    }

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
