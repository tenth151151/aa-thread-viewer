package io.github.tenth151151.aathreadviewer.threadlist

import io.github.tenth151151.aathreadviewer.R
import io.github.tenth151151.aathreadviewer.data.ThreadListFailure
import org.junit.Assert.assertEquals
import org.junit.Test

class ThreadListFailureMessageTest {
    @Test
    fun `取れなかった原因には取れなかったときの文言を返す`() {
        assertEquals(R.string.thread_list_error_fetch_failed, failureMessage(ThreadListFailure.FetchFailed))
    }

    @Test
    fun `大きすぎる原因には大きすぎるときの文言を返す`() {
        assertEquals(R.string.thread_list_error_too_large, failureMessage(ThreadListFailure.TooLarge))
    }

    @Test
    fun `解析できなかった原因には読めなかったときの文言を返す`() {
        assertEquals(R.string.thread_list_error_unreadable, failureMessage(ThreadListFailure.Unreadable))
    }

    @Test
    fun `空の応答だった原因には空だったときの文言を返す`() {
        assertEquals(R.string.thread_list_error_empty_response, failureMessage(ThreadListFailure.EmptyResponse))
    }

    @Test
    fun `不明な問題には不明な問題の文言を返す`() {
        assertEquals(R.string.unknown_error, failureMessage(ThreadListFailure.Unknown))
    }
}
