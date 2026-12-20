package io.github.tenth151151.aathreadviewer.thread

import kotlin.math.ceil
import kotlin.math.floor

/**
 * AA の本文の文字の大きさ (px) を決める。
 *
 * 上限 [maxSizePx] に、[availableWidthPx] ÷ [longestLineWidthPx] (1 を上限とする) を掛けて、整数の px に切り下げる。
 * ただし、下限 [minSizePx] を整数の px に切り上げた値を下回らない。
 * 引数はすべて px で受け取る。sp から px への変換 (端末の文字の大きさの設定を含む) は、呼び出し側の Density に任せるためである。
 *
 * - [longestLineWidthPx] は、上限の大きさで折り返さずに測った、最も長い行の幅。0 以下 (本文が空など) のときは縮めない。
 * - [availableWidthPx] が 0 以下のときは、比が 0 以下になり、下限を切り上げた値になる。
 * - 両方が 0 以下のときは、縮めない。縮める対象の行がないためである。
 * - 下限を切り上げた値が、上限を切り下げた値より大きいときは、下限を切り上げた値にする。下限を下回らないことを、上限を守ることより優先する。
 *
 * 横スクロールが要るかどうかは決めない。決めた大きさで実際に測った幅で、画面が決める。
 */
internal fun aaTextSizePx(
    availableWidthPx: Float,
    longestLineWidthPx: Float,
    maxSizePx: Float,
    minSizePx: Float,
): Int {
    val ratio = if (longestLineWidthPx <= 0f) 1f else minOf(1f, availableWidthPx / longestLineWidthPx)
    val shrunk = floor(maxSizePx * ratio).toInt()
    return maxOf(shrunk, ceil(minSizePx).toInt())
}
