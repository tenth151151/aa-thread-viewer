package io.github.tenth151151.aathreadviewer.data.source.network

import kotlinx.coroutines.CompletableDeferred
import java.io.InputStream
import kotlin.time.Duration

/**
 * 取る操作を途中で止められるデータ源。
 * 呼ばれた順に数えて、n 回目の呼び出しは、[gates] の n 番目が完了するまで待ってから、[responses] の n 番目に任せる。
 * [responses] の数より多く呼ばれると失敗する。
 * 呼ばれた回数は [calls] に、始まりの位置を渡して取る操作の位置は [requestedFroms] に、待つ前に残す。
 */
class FakeGatedHttpSource(
    private vararg val responses: FakeHttpSource,
) : HttpSource {
    val gates = List(responses.size) { CompletableDeferred<Unit>() }
    val requestedFroms = mutableListOf<Long>()
    var calls = 0
        private set

    override suspend fun <T> read(
        url: String,
        maxBytes: Int,
        timeout: Duration?,
        block: (stream: InputStream) -> T,
    ): T = awaitTurn().read(url, maxBytes, timeout, block)

    override suspend fun <T> readFrom(
        url: String,
        start: Long,
        maxBytes: Int,
        timeout: Duration?,
        block: (body: RangedBody) -> T,
    ): T {
        requestedFroms += start
        return awaitTurn().readFrom(url, start, maxBytes, timeout, block)
    }

    private suspend fun awaitTurn(): FakeHttpSource {
        val index = calls++
        gates[index].await()
        return responses[index]
    }
}
