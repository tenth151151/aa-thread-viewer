package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.CompletableDeferred

/**
 * [result] が完了するまで待ってから、その結果を返す Repository。[result] は、はじめは記録がないで完了している。
 * 呼ばれた (板の URL, スレッドのキー) は [requestedLoads] に残し、保存を受けた値は [saved] に残す。保存した値は、[result] に反映しない。
 */
class FakeReadingPositionRepository(
    val result: CompletableDeferred<ReadingPositionResult> = CompletableDeferred(ReadingPositionResult.NotRecorded),
) : ReadingPositionRepository {
    val requestedLoads = mutableListOf<Pair<String, String>>()
    val saved = mutableListOf<Triple<String, String, ReadingPosition>>()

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
