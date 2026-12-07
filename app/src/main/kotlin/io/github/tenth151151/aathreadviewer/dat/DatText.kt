package io.github.tenth151151.aathreadviewer.dat

import org.apache.commons.text.StringEscapeUtils

// dat と subject.txt のタイトルや名前の欄に共通の、タグと文字参照の処理。
internal object DatText {
    private val TAG = Regex("<[^>]*>")

    fun stripTags(raw: String): String = raw.replace(TAG, "")

    // 文字参照は、タグを外したあとに戻す。先に戻すと、&lt;b&gt; が <b> になり、タグとして消える。
    // 範囲を超えた数値の文字参照では例外が出るため、その欄は文字参照を戻さずに残す。
    fun unescape(raw: String): String =
        try {
            StringEscapeUtils.unescapeHtml4(raw)
        } catch (_: IllegalArgumentException) {
            raw
        }

    /** タグを外してから、文字参照を 1 回だけ戻す。 */
    fun plainText(raw: String): String = unescape(stripTags(raw))
}
