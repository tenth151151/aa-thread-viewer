package io.github.tenth151151.aathreadviewer.threadlist

import io.github.tenth151151.aathreadviewer.data.ReadingPosition

/** 一覧の行に出すレス数 [responseCount] と未読の数 [unreadCount]。[unreadCount] は、出さないとき (記録がないときと、未読がないとき) は null。 */
data class ThreadRowCounts(
    val responseCount: Int,
    val unreadCount: Int?,
)

/**
 * 現行のスレッドの行に出す数を返す。レス数は、`subject.txt` のレス数 [subjectCount] と、記録した dat のレス数の、大きいほうである。
 * 未読の数は、そのレス数から読んだところを引いた数なので、まだ取っていないレスも含む。
 */
internal fun threadRowCounts(
    subjectCount: Int,
    position: ReadingPosition?,
): ThreadRowCounts {
    val responseCount = maxOf(subjectCount, position?.datPostCount ?: 0)
    return ThreadRowCounts(responseCount, position?.let { unreadCount(responseCount, it.readUpTo) })
}

/** 過去ログの行に出す未読の数を返す。記録した dat のレス数だけから数える。出さないときと、dat のレス数がない記録のときは null。 */
internal fun pastLogUnreadCount(position: ReadingPosition?): Int? {
    val datPostCount = position?.datPostCount ?: return null
    return unreadCount(datPostCount, position.readUpTo)
}

// どちらも負でないので、引き算は桁あふれしない。0 以下は、出さないので null にする。
private fun unreadCount(
    responseCount: Int,
    readUpTo: Int,
): Int? = (responseCount - readUpTo).takeIf { it > 0 }
