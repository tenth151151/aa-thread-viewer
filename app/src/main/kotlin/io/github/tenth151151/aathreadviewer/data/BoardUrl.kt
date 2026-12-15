package io.github.tenth151151.aathreadviewer.data

import java.net.URI
import java.net.URISyntaxException

/**
 * 利用者が入れた板のトップの URL を、そろえたもの。取得や保存はしない。板は [value] で見分ける。
 * [parse] が、https の URL だけを受け付け、ホストとパスを検査する。
 * パスのセグメントに `read.cgi` を含む URL は、スレッドの URL なので、板として受け付けない。
 */
class BoardUrl private constructor(
    val value: String,
    private val authority: String,
    private val directories: List<String>,
) {
    /** `SETTING.TXT` の URL。 */
    val settingUrl: String get() = value + "SETTING.TXT"

    /** `subject.txt` の URL。 */
    val subjectUrl: String get() = value + "subject.txt"

    /** スレッドのキー [threadKey] の dat の URL (`<板の URL>dat/<キー>.dat`)。キーは検査しない。 */
    fun datUrl(threadKey: String): String = value + "dat/$threadKey.dat"

    /** 表示名が取れないときに使う、URL の最後のディレクトリ名。 */
    val lastDirectoryName: String get() = directories.last()

    /**
     * 板ごとのデータを置く、`filesDir` の下のディレクトリの名前 (1 つの名前で、`/` を含まない)。
     * ホスト (443 以外のポートがあるときは、`_` とポート) と、パスのセグメントを `~` でつなぐ。
     * ホストとセグメントに使える文字に `~` はなく、ホストに `_` はないので、別の板の名前はぶつからない。
     * 名前の長さは 255 文字 (ASCII だけなので 255 バイト。Linux のファイル名の上限) までで、超える URL は [parse] が読めないものにする。
     */
    val directoryName: String get() = (listOf(authority) + directories).joinToString("~")

    companion object {
        private const val MAX_PORT = 65535
        private const val DEFAULT_PORT = 443
        private const val MAX_DIRECTORY_NAME_LENGTH = 255
        private const val THREAD_SEGMENT = "read.cgi"
        private val HOST = Regex("[a-z0-9.-]+")
        private val SEGMENT = Regex("[A-Za-z0-9_-][A-Za-z0-9_.-]*")

        fun parse(input: String): BoardUrlResult {
            val uri =
                try {
                    URI(input.trim())
                } catch (_: URISyntaxException) {
                    return BoardUrlResult.Unreadable
                }
            val scheme = uri.scheme ?: return BoardUrlResult.Unreadable
            if (!scheme.equals("https", ignoreCase = true)) return BoardUrlResult.NotHttps
            val host = uri.host?.lowercase() ?: return BoardUrlResult.Unreadable
            if (!HOST.matches(host) || host.split(".").any { it.isEmpty() }) return BoardUrlResult.Unreadable
            if (uri.rawUserInfo != null || uri.port == 0 || uri.port > MAX_PORT) return BoardUrlResult.Unreadable
            val segments = uri.rawPath.removePrefix("/").split("/")
            val directories = if (segments.last() == "index.html" || segments.last().isEmpty()) segments.dropLast(1) else segments
            if (directories.isEmpty() || !directories.all { SEGMENT.matches(it) }) return BoardUrlResult.Unreadable
            if (directories.contains(THREAD_SEGMENT)) return BoardUrlResult.Unreadable
            val explicitPort = uri.port.takeIf { it != -1 && it != DEFAULT_PORT }
            val portSuffix = explicitPort?.let { ":$it" }.orEmpty()
            val portName = explicitPort?.let { "_$it" }.orEmpty()
            val board =
                BoardUrl(
                    value = "https://$host$portSuffix/${directories.joinToString("/")}/",
                    authority = host + portName,
                    directories = directories,
                )
            if (board.directoryName.length > MAX_DIRECTORY_NAME_LENGTH) return BoardUrlResult.Unreadable
            return BoardUrlResult.Valid(board)
        }
    }
}

sealed interface BoardUrlResult {
    data object Unreadable : BoardUrlResult

    data object NotHttps : BoardUrlResult

    data class Valid(
        val board: BoardUrl,
    ) : BoardUrlResult
}
