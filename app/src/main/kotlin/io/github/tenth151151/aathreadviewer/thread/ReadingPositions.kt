package io.github.tenth151151.aathreadviewer.thread

/**
 * 区切り線を前に出すレス番号を、読んだところ [readUpTo] とレスの数 [postCount] から返す。
 * 未読がないときと、読んだところが 0 (どのレスも下端まで出ていない) のときは null。
 */
internal fun unreadFrom(
    readUpTo: Int,
    postCount: Int,
): Int? = if (readUpTo in 1 until postCount) readUpTo + 1 else null
