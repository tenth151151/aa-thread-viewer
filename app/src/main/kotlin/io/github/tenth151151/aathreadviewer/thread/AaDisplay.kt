package io.github.tenth151151.aathreadviewer.thread

/**
 * レスを AA の見せ方で出すかを返す。
 *
 * 自動の見分け [detectedAsAa] を、利用者の長押しの切り替え [toggled] が反転する。
 * 切り替えは、見分けが AA でも文章でも、反対の見せ方にする。
 */
internal fun showAsAa(
    detectedAsAa: Boolean,
    toggled: Boolean,
): Boolean = detectedAsAa != toggled
