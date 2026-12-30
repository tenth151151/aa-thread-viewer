package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

/**
 * 呼ばれるたびに、[ThreadListResult] を待つ [CompletableDeferred] を作って、[loads] か [refreshes] に足す Repository。
 * 呼び出しは、テストが [CompletableDeferred] を完了するまで待つ。
 * 過去ログは、[setPastLogs] で決めた一覧から、求められた現行のキーのものを除いて返す (決めていない板は空)。[holdPastLogs] で待たせることもできる。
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

    /** 過去ログを求められた (板の URL, 現行のキーの集合)。求められた順。 */
    val pastLogRequests = mutableListOf<Pair<String, Set<String>>>()

    private val pastLogResults = mutableMapOf<String, List<PastLog>>()
    private var pastLogGate = CompletableDeferred<Unit>().apply { complete(Unit) }

    /** [boardUrl] の、保存済みで過去ログになりうる dat を [logs] にする。返すときは、求められた現行のキーのものを除く。 */
    fun setPastLogs(
        boardUrl: String,
        logs: List<PastLog>,
    ) {
        pastLogResults[boardUrl] = logs
    }

    private var pastLogUncancellable = false

    /**
     * 過去ログを求める呼び出しを、返された [CompletableDeferred] を完了するまで待たせる。呼ぶ前から待っている呼び出しは、変わらない。
     * [uncancellable] が true のときは、待つ間に取り消されても、完了するまで待って結果を返す (取り消しに気づかず、古い結果を返す呼び出しの代わり)。
     */
    fun holdPastLogs(uncancellable: Boolean = false): CompletableDeferred<Unit> =
        CompletableDeferred<Unit>().also {
            pastLogGate = it
            pastLogUncancellable = uncancellable
        }

    private var savedKeysGate = CompletableDeferred<Unit>().apply { complete(Unit) }

    /**
     * このあと最初に集める保存済みのキーの Flow を、返された [CompletableDeferred] を完了するまで何も出さないようにする。
     * 2 回目以降に集めるときは、待たせない。
     */
    fun holdSavedKeys(): CompletableDeferred<Unit> = CompletableDeferred<Unit>().also { savedKeysGate = it }

    /** null でなければ、[savedThreadKeys] を呼んだときに投げる。 */
    var savedKeysCallError: Throwable? = null

    /** null でなければ、保存済みのキーの Flow を集めたときに投げる。 */
    var savedKeysError: Throwable? = null

    /** null でなければ、[pastLogs] が投げる。 */
    var pastLogsError: Throwable? = null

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
        savedKeysCallError?.let { throw it }
        val keys = savedKeys.getOrPut(boardUrl) { MutableStateFlow(emptySet()) }
        return flow {
            val gate = savedKeysGate
            savedKeysGate = CompletableDeferred<Unit>().apply { complete(Unit) }
            gate.await()
            savedKeysError?.let { throw it }
            emitAll(keys)
        }
    }

    override suspend fun pastLogs(
        boardUrl: String,
        currentKeys: Set<String>,
    ): List<PastLog> {
        pastLogRequests += boardUrl to currentKeys
        pastLogsError?.let { throw it }
        val gate = pastLogGate
        if (pastLogUncancellable) withContext(NonCancellable) { gate.await() } else gate.await()
        return pastLogResults[boardUrl].orEmpty().filter { it.key !in currentKeys }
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
