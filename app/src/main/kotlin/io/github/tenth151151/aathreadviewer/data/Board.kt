package io.github.tenth151151.aathreadviewer.data

/** 一覧に出す板。[url] は、そろえた板のトップの URL (`BoardUrl.value`) で、板を見分けるのに使う。 */
data class Board(
    val url: String,
    val displayName: String,
    val type: BoardType,
)
