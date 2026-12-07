package io.github.tenth151151.aathreadviewer.dat

/**
 * `subject.txt` の 1 行。[key] はスレッドのキー (dat のファイル名の `.dat` の前。数字の文字列のまま持つ)。
 * [title] はタグを外して文字参照を戻したタイトル、[responseCount] はレス数。
 */
data class SubjectEntry(
    val key: String,
    val title: String,
    val responseCount: Int,
)
