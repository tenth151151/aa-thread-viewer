package io.github.tenth151151.aathreadviewer.data

import java.net.URI
import java.net.URISyntaxException

/**
 * 利用者が入れた URL から、板のトップの URL をそろえたもの。取得や保存はしない。板は [value] で見分ける。
 * [parse] と [parseForAdding] が、https の URL だけを受け付け、ホストとパスを検査する。
 * パスのセグメントに `read.cgi` を含む URL は、スレッドの URL なので、板として受け付けない。
 * スレッドの URL から板の URL を補うのは、板を足すときの入力に使う [parseForAdding] だけ。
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
     * 名前の長さは 255 文字 (ASCII だけなので 255 バイト。Linux のファイル名の上限) までで、超える URL は [parse] と [parseForAdding] が読めないものにする。
     */
    val directoryName: String get() = (listOf(authority) + directories).joinToString("~")

    companion object {
        private const val MAX_PORT = 65535
        private const val DEFAULT_PORT = 443
        private const val MAX_DIRECTORY_NAME_LENGTH = 255
        private const val THREAD_SEGMENT = "read.cgi"
        private val THREAD_CGI_NAMES = setOf(THREAD_SEGMENT, "r.cgi")
        private val HOST = Regex("[a-z0-9.-]+")
        private val SEGMENT = Regex("[A-Za-z0-9_-][A-Za-z0-9_.-]*")

        // ぜろちゃんねるプラスの `test/bbs.cgi` は、新しいスレッドのキーを `int(time)` (UNIX 時間の秒) で決める。9 桁になるのは 1973 年から 2001 年で、それより後は 10 桁。
        // 下限を置くのは、したらばのスレッドのリンク (`/bbs/read.cgi/<カテゴリ>/<板の番号>/<キー>/l50`) の板の番号を、キーと取り違えないため。見た板の番号は 5 桁だった。すべての板の番号が 9 桁より短いかは、確かめていない。
        private val THREAD_KEY = Regex("[0-9]{9,}")

        fun parse(input: String): BoardUrlResult = readUrl(input, ::topDirectories)

        /**
         * 板を足すときの入力だけに使う。パスのセグメントに `read.cgi` か `r.cgi` があればスレッドの URL とし、板の URL を補う。なければ [parse] と同じ結果を返す。
         * 保存済みの板の URL は [parse] で読む。ここの解析で読むと、保存済みの `…/r.cgi/<板>/<キー>/` の板が、`<板>` の板のディレクトリを指す。
         */
        fun parseForAdding(input: String): BoardUrlResult =
            readUrl(input) { segments ->
                if (segments.any { it in THREAD_CGI_NAMES }) threadBoardDirectories(segments) else topDirectories(segments)
            }

        /** URL を読み、パスのセグメントから [toDirectories] で決めた板のディレクトリを検査して、そろえる。 */
        private fun readUrl(
            input: String,
            toDirectories: (List<String>) -> List<String>?,
        ): BoardUrlResult {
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
            val directories = toDirectories(segments) ?: return BoardUrlResult.Unreadable
            if (directories.isEmpty() || !directories.all { SEGMENT.matches(it) }) return BoardUrlResult.Unreadable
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

        /** 板のトップの URL のパスの、板のディレクトリ。 */
        private fun topDirectories(segments: List<String>): List<String>? {
            val directories = if (segments.last() == "index.html" || segments.last().isEmpty()) segments.dropLast(1) else segments
            return directories.takeUnless { THREAD_SEGMENT in it }
        }

        /**
         * スレッドの URL (`<前の部分>/<CGI のディレクトリ>/read.cgi/<板>/<キー>`。`r.cgi` も同じ) のパスから、板のディレクトリ (`<前の部分>/<板>`) を補う。形に合わないときは null。
         * ぜろちゃんねるプラスのソースの `BBSPATH` の既定値が `..` なので、板は CGI のディレクトリの隣にあるとみなす。設定の値なので、変えられていることもあると考えられ、補った URL が正しいとは限らない。
         * キーより後ろのセグメントは、検査せずに捨てる。
         */
        private fun threadBoardDirectories(segments: List<String>): List<String>? {
            val cgi = segments.indexOfFirst { it in THREAD_CGI_NAMES }
            // CGI のディレクトリは、補った URL に残らないので、ここで検査する。
            val cgiDirectory = segments.getOrNull(cgi - 1) ?: return null
            val board = segments.getOrNull(cgi + 1) ?: return null
            val key = segments.getOrNull(cgi + 2) ?: return null
            if (!SEGMENT.matches(cgiDirectory) || !THREAD_KEY.matches(key) || board in THREAD_CGI_NAMES) return null
            return segments.take(cgi - 1) + board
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
