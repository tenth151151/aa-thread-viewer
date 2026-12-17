package io.github.tenth151151.aathreadviewer.thread

import io.github.tenth151151.aathreadviewer.data.ThreadLoadFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThreadBarHeadingTest {
    @Test
    fun `一覧を出しているときは見出しを出す`() {
        val heading = ThreadHeading.Title("題")

        assertEquals(heading, barHeading(ThreadUiState.Success(heading = heading, posts = emptyList())))
    }

    @Test
    fun `題名がないときも一覧を出していれば見出しの種類をそのまま渡す`() {
        assertEquals(ThreadHeading.None, barHeading(ThreadUiState.Success(heading = ThreadHeading.None, posts = emptyList())))
    }

    @Test
    fun `読み込み中はバーの題名を空にする`() {
        assertNull(barHeading(ThreadUiState.Loading))
    }

    @Test
    fun `読めなかった画面ではバーの題名を空にする`() {
        assertNull(barHeading(ThreadUiState.Error(ThreadLoadFailure.FetchFailed)))
    }
}
