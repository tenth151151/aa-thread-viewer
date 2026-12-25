package io.github.tenth151151.aathreadviewer.thread

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.tenth151151.aathreadviewer.dat.Post
import io.github.tenth151151.aathreadviewer.data.ReadingPosition

/** 一覧の項目の場所。[index] は一覧の中の順番、[offset] は一覧の見える範囲の上の端から項目の上の端までの長さ、[size] は項目の高さ。 */
internal data class ListItemBounds(
    val index: Int,
    val offset: Int,
    val size: Int,
)

/** 一覧を最初に出す位置。添字 [index] の項目を、[offset] だけ上にずらして出す。 */
internal data class ListStart(
    val index: Int,
    val offset: Int,
)

/**
 * スレッドの一覧の見えている項目 [items] から、画面に出ている位置を返す。一覧の添字 0 は見出しで、添字 n は [posts] の n 番目のレスである。
 * [bottomLimit] は、ナビゲーションバーなどの余白を除いた見える範囲の下の端である。
 *
 * [ReadingPosition.lastViewed] は、いちばん上に見えているレスの番号 (見出しが見えているときは 1) である。
 * [ReadingPosition.readUpTo] は、下端まで出たレスのうち、いちばん大きい番号である。
 * 下端まで出たレスがないとき (画面より長いレスの途中など) は、いちばん上のレスの 1 つ前の番号にする。
 *
 * 配置が決まっていないとき (見えている項目がないときや、見える範囲がないとき) は null を返す。
 */
internal fun shownPosition(
    items: List<ListItemBounds>,
    posts: List<Post>,
    bottomLimit: Int,
): ReadingPosition? {
    if (bottomLimit <= 0) return null
    val visible = items.filter { it.offset + it.size > 0 }
    val top = visible.firstOrNull() ?: return null
    val topNumber = if (top.index == 0) 1 else posts.getOrNull(top.index - 1)?.number ?: return null
    val lastShownToBottom =
        visible
            .filter { it.offset + it.size <= bottomLimit }
            .mapNotNull { posts.getOrNull(it.index - 1)?.number }
            .maxOrNull()
    return ReadingPosition(lastViewed = topNumber, readUpTo = maxOf(topNumber - 1, lastShownToBottom ?: 0))
}

/**
 * [posts] の一覧を最初に出す位置を返す。添字 0 は見出しである。
 * [initialPosition] のレスの先頭を上にそろえる。レスの項目は、上に区切り線の分の余白 [gap] を持つので、その分をずらす。
 * すぐ前に区切り線がある ([unreadFrom] が同じ番号の) ときは、線が見えるようにずらさない。[initialPosition] が 1 のときは、見出しから出す。
 */
internal fun listStart(
    posts: List<Post>,
    initialPosition: Int,
    unreadFrom: Int?,
    gap: Int,
): ListStart {
    if (initialPosition <= 1) return ListStart(index = 0, offset = 0)
    val index = posts.indexOfFirst { it.number == initialPosition } + 1
    return ListStart(index = index, offset = if (initialPosition == unreadFrom) 0 else gap)
}

/**
 * レスの項目の上に取る余白の高さを返す。区切り線を出すことがあるスレッド ([hasSeparator]) では、線の文字の高さ [labelHeight] が入る高さにする。
 * 出すことがないスレッド (端末の dat) では、文字の大きさによらず 16dp にする。
 */
internal fun separatorSpace(
    hasSeparator: Boolean,
    labelHeight: Dp,
): Dp = if (hasSeparator) maxOf(16.dp, labelHeight) else 16.dp
