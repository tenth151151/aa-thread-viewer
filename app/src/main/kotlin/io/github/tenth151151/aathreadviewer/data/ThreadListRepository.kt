package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import kotlinx.coroutines.flow.Flow

/**
 * スレッド一覧 (`subject.txt`) を、板ごとに読み込む Repository。板は、板一覧の板の URL (`Board.url`) で渡す。
 * 取れなかった、上限を超えた、解析できなかった (読めないバイトを含むときも)、保存した一覧がある (解析できる) のに取れた中身が空だったときは、[ThreadListResult.Failed] で返し、保存した `subject.txt` は変えない。
 * 取れて解析できたのに保存できなかったときは、失敗にせず、取れた一覧を [ThreadListResult.Loaded] の `saveFailed` つきで返す。保存した `subject.txt` は前のまま。
 * 取れた中身が空で、保存した一覧がない (読めない、空のファイル、解析できないときを含む) ときは、空の一覧を返し、保存しない。
 * これ以外の例外 (板の URL として読めないときの [IllegalArgumentException] を含む) は、捕まえずに投げる。
 */
interface ThreadListRepository {
    /** 保存した `subject.txt` を読んで解析できればそれを返し、取りに行かない。保存していないか、読めないか、解析できないときは、取りに行く。 */
    suspend fun load(boardUrl: String): ThreadListResult

    /** いつも取りに行く。取って解析できたときだけ、保存した `subject.txt` を置き換える。 */
    suspend fun refresh(boardUrl: String): ThreadListResult

    /**
     * 板 [boardUrl] の、保存済みの dat のスレッドのキーの集合を出す。集め始めたときに、今の集合を 1 回出す。そのあと、集合が変わったときに、新しい集合を出す (同じキーを保存し直して集合が変わらないときは出さない)。
     * [boardUrl] が板の URL として読めないときは、Flow を返す前に [IllegalArgumentException] を投げる。
     */
    fun savedThreadKeys(boardUrl: String): Flow<Set<String>>

    /**
     * 板 [boardUrl] の過去ログ (保存済みの dat のうち、キーが [currentKeys] にないもの) を返す。[currentKeys] は、最後に読めた `subject.txt` のスレッドのキーで、文字列として同じものだけを除く。
     * 並びは、キーを数として (桁数に上限はない) 大きい順にする。数として同じキー (先頭の 0 の違い) は、文字列の大きい順にする。
     * タイトルは dat の 1 行目だけから取り、2 行目より後ろは読まない。取れない (欄がない、空白だけ、1 行目が長すぎる、読めない) ときは、[PastLog.title] を null にして返す。
     * 一覧を作る間にファイルがなくなっていたときは、その行を返さない。
     * [boardUrl] が板の URL として読めないときは [IllegalArgumentException] を投げる。
     */
    suspend fun pastLogs(
        boardUrl: String,
        currentKeys: Set<String>,
    ): List<PastLog>
}

sealed interface ThreadListResult {
    /** 取れて解析できた一覧。[saveFailed] は、取れて解析できたのに保存できなかったとき true で、保存した `subject.txt` は前のまま。 */
    data class Loaded(
        val threads: List<SubjectEntry>,
        val saveFailed: Boolean = false,
    ) : ThreadListResult

    data class Failed(
        val failure: ThreadListFailure,
    ) : ThreadListResult
}

/** スレッド一覧を読めなかった理由。 */
enum class ThreadListFailure {
    /** 取れなかった。2xx 以外の応答とつながらないときを含む。 */
    FetchFailed,

    /** 取った大きさが上限を超えた。 */
    TooLarge,

    /** 取ったものを `subject.txt` として解析できなかった。 */
    Unreadable,

    /** 取れた中身が空 (0 バイト) だった。保存した一覧を解析できるときだけの理由で、保存した一覧は変えない。 */
    EmptyResponse,

    /** 不明な問題。Repository は返さない。ViewModel が、想定していない例外を受けたときに使う。 */
    Unknown,
}

/**
 * 保存した dat のうち、現行のスレッド (最後に読めた `subject.txt` にあるもの) にないスレッド。[title] は dat の 1 行目から取れたタイトルで、取れなかったときは null。
 */
data class PastLog(
    val key: String,
    val title: String?,
)
