package io.github.tenth151151.aathreadviewer.thread

import android.util.Log
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tenth151151.aathreadviewer.R
import io.github.tenth151151.aathreadviewer.dat.Post

// 試作: AA の見せ方を見比べるための切り替えと表示。main には入れない。

private const val BASE_SP = 16f
private const val LOG_TAG = "AATV_PROTO"

enum class PrototypeFont(
    val label: String,
) {
    Standard("標準"),
    Saitamaar("Saitamaar"),
    Textar("Textar"),
}

enum class PrototypeFit(
    val label: String,
) {
    A("A"),
    B("B"),
    C("C"),
    Wrap("折返"),
}

enum class PrototypeLineHeightStyle(
    val label: String,
) {
    Off("なし"),
    CenterNone("中央"),
    TopNone("上"),
}

private val lineHeightSteps = listOf(0f, 1.0f, 1.125f, 1.25f, 1.5f)
private val floorSteps = listOf(8, 10, 12)

private val saitamaarFamily = FontFamily(Font(R.font.saitamaar))
private val textarFamily = FontFamily(Font(R.font.textar))

private fun familyOf(font: PrototypeFont): FontFamily =
    when (font) {
        PrototypeFont.Standard -> FontFamily.Default
        PrototypeFont.Saitamaar -> saitamaarFamily
        PrototypeFont.Textar -> textarFamily
    }

class PrototypeAaState(
    val measurer: TextMeasurer,
) {
    var font by mutableStateOf(PrototypeFont.Standard)
    var fit by mutableStateOf(PrototypeFit.A)
    var floorSp by mutableStateOf(8)
    var lineHeight by mutableStateOf(0f)
    var lineHeightStyle by mutableStateOf(PrototypeLineHeightStyle.Off)
    var quantize by mutableStateOf(false)
    var panelOpen by mutableStateOf(false)
    var noticeIndex by mutableStateOf(-1)

    // レス番号から、長押しで入れ替えた AA か文章かの指定。
    val overrides = mutableStateMapOf<Int, Boolean>()

    // レスごとに測った結果を覚える。スクロールで項目が作り直されても、測り直さない。
    private val autoCache = HashMap<Int, Boolean>()
    private val widthCache = HashMap<Pair<Int, PrototypeFont>, Float>()

    fun autoIsAa(post: Post.Readable): Boolean = autoCache.getOrPut(post.number) { prototypeIsAa(post.body) }

    fun isAa(post: Post.Readable): Boolean = overrides[post.number] ?: autoIsAa(post)

    // 基準の大きさで、折り返さずに測った一番長い行の幅 (px)。
    fun baseWidth(
        post: Post.Readable,
        font: PrototypeFont,
    ): Float =
        widthCache.getOrPut(post.number to font) {
            val result =
                measurer.measure(
                    text = AnnotatedString(post.body),
                    style = TextStyle(fontSize = BASE_SP.sp, fontFamily = familyOf(font)),
                    softWrap = false,
                )
            (0 until result.lineCount).maxOfOrNull { result.getLineRight(it) - result.getLineLeft(it) } ?: 0f
        }

    fun toggle(post: Post.Readable) {
        overrides[post.number] = !isAa(post)
    }
}

@Composable
fun rememberPrototypeAaState(): PrototypeAaState {
    val measurer = rememberTextMeasurer(cacheSize = 4)
    return remember { PrototypeAaState(measurer) }
}

@Composable
fun PrototypeAaPostBody(
    post: Post.Readable,
    state: PrototypeAaState,
    modifier: Modifier = Modifier,
) {
    val aa = state.isAa(post)
    val auto = state.autoIsAa(post)
    val tag =
        when {
            state.overrides[post.number] != null -> if (aa) "AA 手動" else "文章 手動"
            else -> if (aa) "AA 自動" else "文章 自動"
        }
    Column(
        modifier =
            modifier.pointerInput(post.number, auto) {
                detectTapGestures(onLongPress = { state.toggle(post) })
            },
    ) {
        if (!aa || state.fit == PrototypeFit.Wrap) {
            Text(text = tag, style = MaterialTheme.typography.labelSmall)
            Text(text = post.body, fontFamily = if (aa) familyOf(state.font) else null)
        } else {
            PrototypeAaBody(post = post, state = state, tag = tag)
        }
    }
}

@Composable
private fun PrototypeAaBody(
    post: Post.Readable,
    state: PrototypeAaState,
    tag: String,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val availablePx = constraints.maxWidth.toFloat()
        val basePx = state.baseWidth(post, state.font)
        val fitSp = if (basePx <= 0f) BASE_SP else BASE_SP * minOf(1f, availablePx / basePx)
        val floor = state.floorSp.toFloat()
        val density = LocalDensity.current
        val pxPerSp = density.density * density.fontScale
        val (rawSp, scroll) =
            when (state.fit) {
                PrototypeFit.A -> if (fitSp < floor) floor to true else fitSp to false
                PrototypeFit.B -> fitSp to false
                PrototypeFit.C -> floor to true
                PrototypeFit.Wrap -> BASE_SP to false
            }
        val sizeSp = if (state.quantize) kotlin.math.floor(rawSp * pxPerSp) / pxPerSp else rawSp
        var actualPx by remember(post.number, state.font, state.fit, state.floorSp) { mutableStateOf(0f) }
        var lineHPx by remember(post.number, state.font, state.fit, state.floorSp) { mutableStateOf(0f) }
        val lineHeight: TextUnit = if (state.lineHeight > 0f) (sizeSp * state.lineHeight).sp else TextUnit.Unspecified
        Column {
            Text(
                text =
                    "$tag ${"%.2f".format(sizeSp)}sp 基準幅=${basePx.toInt()}px 予想=${(basePx * sizeSp / BASE_SP).toInt()}px " +
                        "実測=${actualPx.toInt()}px 枠=${availablePx.toInt()}px 行=${"%.2f".format(lineHPx)}px",
                style = MaterialTheme.typography.labelSmall,
            )
            Text(
                text = post.body,
                softWrap = false,
                style =
                    TextStyle(
                        fontFamily = familyOf(state.font),
                        fontSize = sizeSp.sp,
                        lineHeight = lineHeight,
                        lineHeightStyle =
                            when (state.lineHeightStyle) {
                                PrototypeLineHeightStyle.Off -> {
                                    null
                                }

                                PrototypeLineHeightStyle.CenterNone -> {
                                    LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                                }

                                PrototypeLineHeightStyle.TopNone -> {
                                    LineHeightStyle(LineHeightStyle.Alignment.Top, LineHeightStyle.Trim.None)
                                }
                            },
                    ),
                onTextLayout = { result ->
                    val w = (0 until result.lineCount).maxOfOrNull { result.getLineRight(it) - result.getLineLeft(it) } ?: 0f
                    if (result.lineCount > 1) lineHPx = result.getLineBottom(1) - result.getLineTop(1)
                    if (w != actualPx) {
                        actualPx = w
                        Log.d(
                            LOG_TAG,
                            "post=${post.number} font=${state.font} fit=${state.fit} sp=$sizeSp base=$basePx " +
                                "predicted=${basePx * sizeSp / BASE_SP} actual=$w density=${density.density}",
                        )
                    }
                },
                modifier = if (scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrototypeAaPanel(
    state: PrototypeAaState,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        FlowRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            PanelButton(
                "フォント:${state.font.label}",
            ) { state.font = PrototypeFont.entries[(state.font.ordinal + 1) % PrototypeFont.entries.size] }
            PanelButton("見せ方:${state.fit.label}") { state.fit = PrototypeFit.entries[(state.fit.ordinal + 1) % PrototypeFit.entries.size] }
            PanelButton("下限:${state.floorSp}") { state.floorSp = floorSteps[(floorSteps.indexOf(state.floorSp) + 1) % floorSteps.size] }
            PanelButton("文書:${if (state.noticeIndex < 0) "なし" else (state.noticeIndex + 1).toString()}") {
                state.noticeIndex = if (state.noticeIndex + 1 >= noticeFiles.size) -1 else state.noticeIndex + 1
            }
            PanelButton("刻み:${if (state.quantize) "px" else "連続"}") { state.quantize = !state.quantize }
            PanelButton("行高:${if (state.lineHeight == 0f) "自然" else state.lineHeight.toString()}") {
                state.lineHeight = lineHeightSteps[(lineHeightSteps.indexOf(state.lineHeight) + 1) % lineHeightSteps.size]
            }
            PanelButton("配置:${state.lineHeightStyle.label}") {
                state.lineHeightStyle =
                    PrototypeLineHeightStyle.entries[(state.lineHeightStyle.ordinal + 1) % PrototypeLineHeightStyle.entries.size]
            }
        }
        if (state.noticeIndex >= 0) NoticeViewer(state.noticeIndex)
    }
}

@Composable
private fun PanelButton(
    label: String,
    onClick: () -> Unit,
) {
    OutlinedButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
}

// フォントのライセンスと作者の文。`res/raw/` に置いたものを、パネルから読めるようにする。
private val noticeFiles =
    listOf(
        "prototype_fonts_notice" to R.raw.prototype_fonts_notice,
        "prototype_saitamaar_ofl" to R.raw.prototype_saitamaar_ofl,
        "prototype_saitamaar_authors" to R.raw.prototype_saitamaar_authors,
        "prototype_saitamaar_contributors" to R.raw.prototype_saitamaar_contributors,
        "prototype_saitamaar_readme_ja" to R.raw.prototype_saitamaar_readme_ja,
        "prototype_textar_ipa_license_v1_0" to R.raw.prototype_textar_ipa_license_v1_0,
        "prototype_textar_readme" to R.raw.prototype_textar_readme,
        "prototype_textar_readme_2" to R.raw.prototype_textar_readme_2,
        "prototype_textar_readme_ja" to R.raw.prototype_textar_readme_ja,
    )

@Composable
private fun NoticeViewer(index: Int) {
    val resources = LocalResources.current
    val (name, id) = noticeFiles[index]
    val text =
        remember(id) {
            resources
                .openRawResource(id)
                .bufferedReader()
                .use { it.readText() }
        }
    Text(text = name, style = MaterialTheme.typography.labelSmall)
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
    )
}
