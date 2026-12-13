package io.github.tenth151151.aathreadviewer.thread

/** スレッドを読む元。 */
sealed interface ThreadSource {
    /** 端末の dat。[uri] は、Uri の文字列。 */
    data class LocalDat(
        val uri: String,
    ) : ThreadSource

    /** 板のスレッド。[boardUrl] は板の URL、[threadKey] はスレッドのキー。 */
    data class BoardThread(
        val boardUrl: String,
        val threadKey: String,
    ) : ThreadSource
}
