package io.github.tenth151151.aathreadviewer.boardlist

import io.github.tenth151151.aathreadviewer.R
import org.junit.Assert.assertEquals
import org.junit.Test

class BoardListFailureMessageTest {
    @Test
    fun `一覧を読めなかった原因には読み込めないときの文言を返す`() {
        assertEquals(R.string.board_list_load_failed, loadFailureMessage(BoardListFailure.Unreadable))
    }

    @Test
    fun `不明な問題には不明な問題の文言を返す`() {
        assertEquals(R.string.unknown_error, loadFailureMessage(BoardListFailure.Unknown))
    }
}
