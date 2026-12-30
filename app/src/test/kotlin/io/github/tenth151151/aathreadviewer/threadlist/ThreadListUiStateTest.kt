package io.github.tenth151151.aathreadviewer.threadlist

import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import io.github.tenth151151.aathreadviewer.data.ThreadListFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    private fun countsOf(
        subjectCount: Int,
        position: ReadingPosition?,
    ): ThreadRowCounts {
        val thread = SubjectEntry("1700000001", "title", subjectCount)
        val positions = position?.let { mapOf(thread.key to it) }.orEmpty()
        return ThreadListUiState.Loaded(listOf(thread), readingPositions = positions).countsOf(thread)
    }

    private fun pastLogUnread(position: ReadingPosition?): Int? {
        val pastLog = pastLogs.single()
        val positions = position?.let { mapOf(pastLog.key to it) }.orEmpty()
        return ThreadListUiState.Loaded(emptyList(), pastLogs = pastLogs, readingPositions = positions).unreadCountOf(pastLog)
    }

    private fun position(
        readUpTo: Int,
        datPostCount: Int?,
    ) = ReadingPosition(lastViewed = 1, readUpTo = readUpTo, datPostCount = datPostCount)

    @Test
    fun `記録した dat のレス数が subject_txt より多いときは、dat のレス数を出し、読んだところを引いた数を未読にする`() {
        assertEquals(ThreadRowCounts(120, 10), countsOf(100, position(readUpTo = 110, datPostCount = 120)))
    }

    @Test
    fun `subject_txt のレス数が dat より多いときは、まだ取っていないレスも未読の数に入れる`() {
        assertEquals(ThreadRowCounts(130, 20), countsOf(130, position(readUpTo = 110, datPostCount = 120)))
    }

    @Test
    fun `記録がないときは、subject_txt のレス数を出し、未読の数は出さない`() {
        assertEquals(ThreadRowCounts(100, null), countsOf(100, null))
    }

    @Test
    fun `未読がないときと、読んだところがレス数より大きいときは、未読の数を出さない`() {
        assertEquals(ThreadRowCounts(100, null), countsOf(100, position(readUpTo = 100, datPostCount = 100)))
        assertEquals(ThreadRowCounts(100, null), countsOf(100, position(readUpTo = 101, datPostCount = 100)))
    }

    @Test
    fun `読んだところが 0 の記録があるときは、全部のレスを未読にする`() {
        assertEquals(ThreadRowCounts(100, 100), countsOf(100, position(readUpTo = 0, datPostCount = 90)))
    }

    @Test
    fun `dat のレス数がない記録の現行のスレッドは、subject_txt のレス数で数える`() {
        assertEquals(ThreadRowCounts(100, 40), countsOf(100, position(readUpTo = 60, datPostCount = null)))
    }

    @Test
    fun `過去ログは、記録した dat のレス数だけから未読の数を出す`() {
        assertEquals(20, pastLogUnread(position(readUpTo = 30, datPostCount = 50)))
        assertEquals(50, pastLogUnread(position(readUpTo = 0, datPostCount = 50)))
    }

    @Test
    fun `過去ログは、記録がないとき、dat のレス数がないとき、未読がないときに、未読の数を出さない`() {
        assertNull(pastLogUnread(null))
        assertNull(pastLogUnread(position(readUpTo = 30, datPostCount = null)))
        assertNull(pastLogUnread(position(readUpTo = 50, datPostCount = 50)))
        assertNull(pastLogUnread(position(readUpTo = 51, datPostCount = 50)))
    }

    @Test
    fun `最初の読み込みの途中は、取り直しを受けない`() {
        assertFalse(ThreadListUiState.Loading.isReadyForRefresh)
    }

    @Test
    fun `一覧を読めたあとは、取り直しを受ける`() {
        assertTrue(ThreadListUiState.Loaded(threads).isReadyForRefresh)
    }

    @Test
    fun `一覧を出して取り直している途中は、取り直しを受けない`() {
        assertFalse(ThreadListUiState.Loaded(threads, isRefreshing = true).isReadyForRefresh)
    }

    @Test
    fun `読めなかった画面では、取り直しを受ける`() {
        assertTrue(ThreadListUiState.LoadFailed(ThreadListFailure.FetchFailed).isReadyForRefresh)
    }

    @Test
    fun `読めなかった画面で取り直している途中は、取り直しを受けない`() {
        assertFalse(ThreadListUiState.LoadFailed(ThreadListFailure.FetchFailed, isRefreshing = true).isReadyForRefresh)
    }
}
