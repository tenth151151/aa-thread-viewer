package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.flow.Flow

/**
 * 板のスレッドごとの記録 (最後に見ていた位置、読んだところ、dat のレス数) を扱う Repository。
 * 各関数に書いた失敗のほかの例外は、[load] と [observeByBoard] では捕まえずに呼び出し側に投げる。[save] は呼び出し側に投げず、ログに残すだけにする。
 */
interface ReadingPositionRepository {
    /**
     * 板 [boardUrl] (`Board.url`) のスレッド [threadKey] の記録を返す。
     * 記録がなければ [ReadingPositionResult.NotRecorded] を返し、データベースの失敗 ([androidx.sqlite.SQLiteException]) で読めなかったときは
     * [ReadingPositionResult.Unreadable] を返す。
     * 先に [save] で受けた保存があるときは、それを書き終えた後の値を返す。
     */
    suspend fun load(
        boardUrl: String,
        threadKey: String,
    ): ReadingPositionResult

    /**
     * 板 [boardUrl] の記録を、スレッドのキーごとの Map で出す。記録が変わるたびに、新しい Map を出す。
     * データベースの失敗 ([androidx.sqlite.SQLiteException]) で読めなかったときは、空の Map を 1 回出して終わる。集め直すと読み直す。
     */
    fun observeByBoard(boardUrl: String): Flow<Map<String, ReadingPosition>>

    /**
     * 板 [boardUrl] のスレッド [threadKey] の記録を [position] で上書きする保存を受けて、書き終えるのを待たずに戻る。[position] の値は、比べずにそのまま書く。
     * 受けた保存は、呼び出し側のコルーチンが取り消されても書き終える。何度も呼んだときは、最後に渡した値が残る。
     * データベースの失敗 ([androidx.sqlite.SQLiteException]) で保存できなかったことは、知らせない。ほかの例外で保存できなかったことも、知らせず、ログに残す。
     */
    fun save(
        boardUrl: String,
        threadKey: String,
        position: ReadingPosition,
    )
}

/** [ReadingPositionRepository.load] の結果。 */
sealed interface ReadingPositionResult {
    /** 記録があった。 */
    data class Found(
        val position: ReadingPosition,
    ) : ReadingPositionResult

    /** 記録がない。 */
    data object NotRecorded : ReadingPositionResult

    /**
     * データベースの失敗で読めなかった。記録があるかは分からない。
     * このときに [ReadingPositionRepository.save] で保存すると、前の記録があれば上書きするおそれがあるので、呼び出し側はその画面で保存しない。
     * Repository は保存を断らない。
     */
    data object Unreadable : ReadingPositionResult
}
