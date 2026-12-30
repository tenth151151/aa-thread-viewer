package io.github.tenth151151.aathreadviewer.thread

import io.github.tenth151151.aathreadviewer.R
import io.github.tenth151151.aathreadviewer.data.ThreadLoadFailure
import org.junit.Assert.assertEquals
import org.junit.Test

class ThreadErrorMessageTest {
    @Test
    fun `開けない原因には開けないときの文言を返す`() {
        assertEquals(R.string.thread_error_cannot_open, errorMessage(ThreadLoadFailure.CannotOpen))
    }

    @Test
    fun `datとして読めない原因にはdatではないときの文言を返す`() {
        assertEquals(R.string.thread_error_not_dat, errorMessage(ThreadLoadFailure.NotDat))
    }

    @Test
    fun `大きすぎる原因には大きすぎるときの文言を返す`() {
        assertEquals(R.string.thread_error_too_large, errorMessage(ThreadLoadFailure.TooLarge))
    }

    @Test
    fun `取れなかった原因には取れなかったときの文言を返す`() {
        assertEquals(R.string.thread_error_fetch_failed, errorMessage(ThreadLoadFailure.FetchFailed))
    }

    @Test
    fun `レスが減っていた原因にはレスが減っていたときの文言を返す`() {
        assertEquals(R.string.thread_error_posts_decreased, errorMessage(ThreadLoadFailure.PostsDecreased))
    }

    @Test
    fun `更新できなかった原因ごとに更新用の文言を返す`() {
        assertEquals(R.string.thread_error_cannot_open, updateFailureMessage(ThreadLoadFailure.CannotOpen))
        assertEquals(R.string.thread_update_error_not_dat, updateFailureMessage(ThreadLoadFailure.NotDat))
        assertEquals(R.string.thread_update_error_too_large, updateFailureMessage(ThreadLoadFailure.TooLarge))
        assertEquals(R.string.thread_error_fetch_failed, updateFailureMessage(ThreadLoadFailure.FetchFailed))
        assertEquals(R.string.thread_error_posts_decreased, updateFailureMessage(ThreadLoadFailure.PostsDecreased))
    }

    @Test
    fun `不明な問題には、読み込みでも更新でも不明な問題の文言を返す`() {
        assertEquals(R.string.unknown_error, errorMessage(ThreadLoadFailure.Unknown))
        assertEquals(R.string.unknown_error, updateFailureMessage(ThreadLoadFailure.Unknown))
    }
}
