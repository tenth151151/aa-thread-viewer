package io.github.tenth151151.aathreadviewer.threadlist

import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import io.github.tenth151151.aathreadviewer.data.ThreadListFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThreadListUiStateTest {
    private val threads = listOf(SubjectEntry("1700000001", "title", 1))

    @Test
    fun `一覧があるときは、一覧を出す`() {
        val loaded = ThreadListUiState.Loaded(threads)

        assertEquals(LoadedBody.Threads, loaded.body)
    }

    @Test
    fun `一覧があって取り直しに失敗したときも、一覧を出す`() {
        val loaded = ThreadListUiState.Loaded(threads, refreshFailure = ThreadListFailure.FetchFailed)

        assertEquals(LoadedBody.Threads, loaded.body)
    }

    @Test
    fun `一覧が空で失敗の理由がないときは、空の文を出す`() {
        val loaded = ThreadListUiState.Loaded(emptyList())

        assertEquals(LoadedBody.Empty, loaded.body)
    }

    @Test
    fun `一覧が空で取り直しに失敗したときは、空の文の代わりに失敗の文を出す`() {
        val loaded = ThreadListUiState.Loaded(emptyList(), refreshFailure = ThreadListFailure.TooLarge)

        assertEquals(LoadedBody.RefreshFailed(ThreadListFailure.TooLarge), loaded.body)
    }

    @Test
    fun `一覧があるときの取り直しの失敗は、Snackbar で出す`() {
        val loaded = ThreadListUiState.Loaded(threads, refreshFailure = ThreadListFailure.FetchFailed)

        assertEquals(ThreadListFailure.FetchFailed, loaded.snackbarRefreshFailure)
    }

    @Test
    fun `一覧が空のときの取り直しの失敗は、Snackbar で出さない`() {
        val loaded = ThreadListUiState.Loaded(emptyList(), refreshFailure = ThreadListFailure.FetchFailed)

        assertNull(loaded.snackbarRefreshFailure)
    }

    @Test
    fun `失敗の理由がないときは、Snackbar で出す失敗もない`() {
        assertNull(ThreadListUiState.Loaded(threads).snackbarRefreshFailure)
    }

    @Test
    fun `保存できなかったことは、一覧があるときの出すものの選び方に影響しない`() {
        val failure = ThreadListFailure.FetchFailed
        val saved = ThreadListUiState.Loaded(threads, refreshFailure = failure)
        val notSaved = ThreadListUiState.Loaded(threads, refreshFailure = failure, saveFailed = true)

        assertEquals(saved.body, notSaved.body)
        assertEquals(saved.snackbarRefreshFailure, notSaved.snackbarRefreshFailure)
        assertEquals(LoadedBody.Threads, notSaved.body)
        assertEquals(failure, notSaved.snackbarRefreshFailure)
    }

    @Test
    fun `保存できなかったことは、一覧が空のときの出すものの選び方に影響しない`() {
        val failure = ThreadListFailure.FetchFailed
        val saved = ThreadListUiState.Loaded(emptyList(), refreshFailure = failure)
        val notSaved = ThreadListUiState.Loaded(emptyList(), refreshFailure = failure, saveFailed = true)

        assertEquals(saved.body, notSaved.body)
        assertEquals(saved.snackbarRefreshFailure, notSaved.snackbarRefreshFailure)
        assertEquals(LoadedBody.RefreshFailed(failure), notSaved.body)
        assertNull(notSaved.snackbarRefreshFailure)
    }

    @Test
    fun `保存できなかったことは、失敗の理由がないときの出すものの選び方に影響しない`() {
        assertEquals(LoadedBody.Threads, ThreadListUiState.Loaded(threads, saveFailed = true).body)
        assertEquals(LoadedBody.Empty, ThreadListUiState.Loaded(emptyList(), saveFailed = true).body)
        assertNull(ThreadListUiState.Loaded(threads, saveFailed = true).snackbarRefreshFailure)
    }

    private val pastLogs = listOf(PastLogItem("1600000001", "過去"))

    @Test
    fun `一覧が空でも、過去ログがあるときは、一覧を出す`() {
        assertEquals(LoadedBody.Threads, ThreadListUiState.Loaded(emptyList(), pastLogs = pastLogs).body)
    }

    @Test
    fun `一覧が空で過去ログがあるときの取り直しの失敗は、画面の中ではなく Snackbar で出す`() {
        val loaded = ThreadListUiState.Loaded(emptyList(), pastLogs = pastLogs, refreshFailure = ThreadListFailure.FetchFailed)

        assertEquals(LoadedBody.Threads, loaded.body)
        assertEquals(ThreadListFailure.FetchFailed, loaded.snackbarRefreshFailure)
    }

    @Test
    fun `一覧と過去ログのどちらもないときは、これまでどおり空の文と失敗の文を出す`() {
        assertEquals(LoadedBody.Empty, ThreadListUiState.Loaded(emptyList(), pastLogs = emptyList()).body)
        assertEquals(
            LoadedBody.RefreshFailed(ThreadListFailure.TooLarge),
            ThreadListUiState.Loaded(emptyList(), refreshFailure = ThreadListFailure.TooLarge).body,
        )
    }

    @Test
    fun `最初の取得の失敗は、取り直しの失敗とは別に持ち、Snackbar の取り直しの失敗には入らない`() {
        val loaded = ThreadListUiState.Loaded(emptyList(), pastLogs = pastLogs, loadFailure = ThreadListFailure.FetchFailed)

        assertEquals(LoadedBody.Threads, loaded.body)
        assertNull(loaded.snackbarRefreshFailure)
    }
}
