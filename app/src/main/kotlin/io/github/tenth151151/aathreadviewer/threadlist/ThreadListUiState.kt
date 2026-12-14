package io.github.tenth151151.aathreadviewer.threadlist

import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import io.github.tenth151151.aathreadviewer.data.ThreadListFailure

sealed interface ThreadListUiState {
    data object Loading : ThreadListUiState

    data class Loaded(
        val threads: List<SubjectEntry>,
        val isRefreshing: Boolean = false,
        val refreshFailure: ThreadListFailure? = null,
        val saveFailed: Boolean = false,
        /** dat を保存済みのスレッドのキー。 */
        val savedThreadKeys: Set<String> = emptySet(),
    ) : ThreadListUiState {
        /**
         * 画面の中に出すもの。一覧が空で取り直しに失敗しているときは、空の文の代わりに、失敗の文を出す。
         * 空の取得は保存しない決まりなので、一覧が空のときに [saveFailed] が立つことは、今の Repository ではない。
         */
        val body: LoadedBody
            get() =
                when {
                    threads.isNotEmpty() -> LoadedBody.Threads
                    refreshFailure != null -> LoadedBody.RefreshFailed(refreshFailure)
                    else -> LoadedBody.Empty
                }

        /** Snackbar で出す取り直しの失敗の理由。一覧が空のときは、画面の中に出す ([body]) ので、null を返す。 */
        val snackbarRefreshFailure: ThreadListFailure?
            get() = refreshFailure.takeIf { threads.isNotEmpty() }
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
