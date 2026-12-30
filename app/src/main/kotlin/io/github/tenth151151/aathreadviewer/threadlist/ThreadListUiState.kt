package io.github.tenth151151.aathreadviewer.threadlist

import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import io.github.tenth151151.aathreadviewer.data.ThreadListFailure

sealed interface ThreadListUiState {
    /** [ThreadListViewModel.refresh] がこの状態で取り直しを受けるか。最初の読み込みの途中と、取り直しの途中は受けない。画面のメニューもこれを使う。 */
    val isReadyForRefresh: Boolean
        get() =
            when (this) {
                Loading -> false
                is Loaded -> !isRefreshing
                is LoadFailed -> !isRefreshing
            }

    data object Loading : ThreadListUiState

    data class Loaded(
        val threads: List<SubjectEntry>,
        /** 過去ログ。キーの大きい順。 */
        val pastLogs: List<PastLogItem> = emptyList(),
        val isRefreshing: Boolean = false,
        val refreshFailure: ThreadListFailure? = null,
        /** 最初の取得に失敗して、保存した dat の過去ログだけを出しているときの、失敗の理由。 */
        val loadFailure: ThreadListFailure? = null,
        val saveFailed: Boolean = false,
        /** dat を保存済みのスレッドのキー。 */
        val savedThreadKeys: Set<String> = emptySet(),
        /** 板の記録。キーはスレッドのキー。 */
        val readingPositions: Map<String, ReadingPosition> = emptyMap(),
        /** 一覧の補助の情報を、想定していない例外で読めなかったことの知らせ。出し終えるまで残る。 */
        val unknownError: Boolean = false,
    ) : ThreadListUiState {
        /**
         * 画面の中に出すもの。一覧か過去ログがあるときは、それを出す。どちらもなくて取り直しに失敗しているときは、空の文の代わりに、失敗の文を出す。
         * 空の取得は保存しない決まりなので、一覧が空のときに [saveFailed] が立つことは、今の Repository ではない。
         */
        val body: LoadedBody
            get() =
                when {
                    hasList -> LoadedBody.Threads
                    refreshFailure != null -> LoadedBody.RefreshFailed(refreshFailure)
                    else -> LoadedBody.Empty
                }

        /** Snackbar で出す取り直しの失敗の理由。一覧も過去ログもないときは、画面の中に出す ([body]) ので、null を返す。 */
        val snackbarRefreshFailure: ThreadListFailure?
            get() = refreshFailure.takeIf { hasList }

        /** 現行のスレッド [thread] の行に出す数。 */
        fun countsOf(thread: SubjectEntry): ThreadRowCounts = threadRowCounts(thread.responseCount, readingPositions[thread.key])

        /** 過去ログ [pastLog] の行に出す未読の数。出さないときは null。 */
        fun unreadCountOf(pastLog: PastLogItem): Int? = pastLogUnreadCount(readingPositions[pastLog.key])

        private val hasList: Boolean
            get() = threads.isNotEmpty() || pastLogs.isNotEmpty()
    }

    data class LoadFailed(
        val failure: ThreadListFailure,
        val isRefreshing: Boolean = false,
    ) : ThreadListUiState
}

/** [ThreadListUiState.Loaded] の画面の中に出すもの。 */
sealed interface LoadedBody {
    data object Threads : LoadedBody

    data object Empty : LoadedBody

    data class RefreshFailed(
        val failure: ThreadListFailure,
    ) : LoadedBody
}

/** 一覧の下に出す過去ログの 1 行。[title] は、dat から取れなかったときの `<キー>.dat` を含む、画面に出す文字列。 */
data class PastLogItem(
    val key: String,
    val title: String,
)
