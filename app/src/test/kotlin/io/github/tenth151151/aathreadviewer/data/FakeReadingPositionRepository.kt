package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull

/**
 * [result] が完了するまで待ってから、その結果を返す Repository。[result] は、はじめは記録がないで完了している。
 * 呼ばれた (板の URL, スレッドのキー) は [requestedLoads] に残し、保存を受けた値は [saved] に残す。保存した値は、[result] に反映しない。
 * 板の記録の Flow は、[setBoardRecords] で決めた Map を出す (決めていない板は空の Map)。[endingBoardRecords] を決めた板は、その Flow を返す。
 */
class FakeReadingPositionRepository(
    val result: CompletableDeferred<ReadingPositionResult> = CompletableDeferred(ReadingPositionResult.NotRecorded),
) : ReadingPositionRepository {
    val requestedLoads = mutableListOf<Pair<String, String>>()
    val saved = mutableListOf<Triple<String, String, ReadingPosition>>()

    /** 板の URL ごとの、[setBoardRecords] の代わりに返す Flow (出し終わる Flow の代わり)。 */
    val endingBoardRecords = mutableMapOf<String, Flow<Map<String, ReadingPosition>>>()

    private val boardRecords = mutableMapOf<String, MutableStateFlow<Map<String, ReadingPosition>?>>()

    /** [boardUrl] の板の記録の Flow が出す Map を、[records] にする。null の間は、何も出さない (記録がまだ届かない)。 */
    fun setBoardRecords(
        boardUrl: String,
        records: Map<String, ReadingPosition>?,
    ) {
        recordsOf(boardUrl).value = records
    }

    override fun observeByBoard(boardUrl: String): Flow<Map<String, ReadingPosition>> =
        endingBoardRecords[boardUrl] ?: recordsOf(boardUrl).filterNotNull()

    private fun recordsOf(boardUrl: String) = boardRecords.getOrPut(boardUrl) { MutableStateFlow(emptyMap()) }

    override suspend fun load(
        boardUrl: String,
        threadKey: String,
    ): ReadingPositionResult {
        requestedLoads += boardUrl to threadKey
        return result.await()
    }

    override fun save(
        boardUrl: String,
        threadKey: String,
        position: ReadingPosition,
    ) {
        saved += Triple(boardUrl, threadKey, position)
    }
}
