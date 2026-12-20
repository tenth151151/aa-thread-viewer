package io.github.tenth151151.aathreadviewer.thread

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.tenth151151.aathreadviewer.R

private val AA_MAX_TEXT_SIZE = 16.sp
private val AA_MIN_TEXT_SIZE = 8.sp

/**
 * AA のレスの本文を、Textar で、折り返さずに出す。
 *
 * 文字の大きさは、上限 (16sp) で測った最も長い行の幅から [aaTextSizePx] で決め、1 つの本文の中でそろえる。
 * 字間は 0 に、行の高さは文字の大きさの 1.0 倍にする。字間を sp の固定値のままにすると、文字を縮めても字間が縮まず、
 * 上限で測った幅から決めた大きさで、実際の幅が計算より広くなるため。
 * 決めた大きさで実際に出した幅が使える幅を超えたときだけ、横スクロールできるようにする。
 * 横スクロールできるかは、計算上の幅ではなく、レイアウトの結果 ([androidx.compose.foundation.ScrollState.maxValue]) で決める。
 * 計算と実際の幅がずれても、端まで動かせるようにするため。
 *
 * とても長い行は、`softWrap = false` でも途中で折り返されることがある。全角の記号を並べた 10 万、25 万、50 万文字の行は、
 * 8sp まで縮めたうえで折り返された。アプリは落ちなかった。同じ記号の 1 万文字の行は折り返されず、横スクロールで端まで動かせた
 * (Compose foundation 1.13.1、Android 17 のエミュレータ、密度 160 で確かめた)。
 * 折り返しの原因は、Compose の `Constraints` で表せる幅の上限と考えられるが、確かめていない。
 * このような長い行のための特別な扱いはしない。
 *
 * 決めた大きさは、本文、使える幅、密度、文字の大きさの設定が同じ間は、組み直しても測り直さない。
 *
 * 文字の向きは、端末の言語によらず、左から右に固定する。`LocalLayoutDirection` を `Ltr` にした中で測って出すだけで、
 * アプリの言語をアラビア語にしても、左にそろい、横スクロールも左端から始まり右端まで動いた (`textDirection` は指定していない。
 * Compose foundation 1.13.1、Android 17 のエミュレータ、密度 160 で確かめた)。
 */
@Composable
internal fun AaBody(
    body: String,
    modifier: Modifier = Modifier,
) {
    // AA は、端末の言語の向きによらず、いつも左から右に出す。
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val baseStyle = LocalTextStyle.current
        val fontFamily = remember { FontFamily(Font(R.font.textar)) }
        val aaStyle =
            remember(baseStyle, fontFamily) {
                baseStyle.copy(fontFamily = fontFamily, letterSpacing = 0.sp, lineHeight = 1.em)
            }
        BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
            val availableWidthPx = constraints.maxWidth
            val textSizePx =
                remember(body, availableWidthPx, density.density, density.fontScale, aaStyle) {
                    val longestLineWidthPx =
                        measurer
                            .measure(
                                text = body,
                                style = aaStyle.copy(fontSize = AA_MAX_TEXT_SIZE),
                                softWrap = false,
                                constraints = Constraints(),
                            ).size.width
                    with(density) {
                        aaTextSizePx(
                            availableWidthPx = availableWidthPx.toFloat(),
                            longestLineWidthPx = longestLineWidthPx.toFloat(),
                            maxSizePx = AA_MAX_TEXT_SIZE.toPx(),
                            minSizePx = AA_MIN_TEXT_SIZE.toPx(),
                        )
                    }
                }
            val scrollState = rememberScrollState()
            Text(
                text = body,
                style = aaStyle.copy(fontSize = with(density) { textSizePx.toSp() }),
                softWrap = false,
                modifier = Modifier.horizontalScroll(scrollState, enabled = scrollState.maxValue > 0),
            )
        }
    }
}
