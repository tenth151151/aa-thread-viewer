package io.github.tenth151151.aathreadviewer.boardlist

import io.github.tenth151151.aathreadviewer.R
import org.junit.Assert.assertEquals
import org.junit.Test

class AddBoardFailureMessageTest {
    @Test
    fun `足してある板には足してあるときの文言を返す`() {
        assertEquals(R.string.add_board_error_already_added, failureMessage(AddBoardFailure.AlreadyAdded))
    }

    @Test
    fun `httpsではないURLにはhttpsだけのときの文言を返す`() {
        assertEquals(R.string.add_board_error_not_https, failureMessage(AddBoardFailure.NotHttps))
    }

    @Test
    fun `読めないURLには読めないときの文言を返す`() {
        assertEquals(R.string.add_board_error_unreadable, failureMessage(AddBoardFailure.Unreadable))
    }

    @Test
    fun `保存できなかった原因には保存できないときの文言を返す`() {
        assertEquals(R.string.add_board_error_save_failed, failureMessage(AddBoardFailure.SaveFailed))
    }

    @Test
    fun `不明な問題には不明な問題の文言を返す`() {
        assertEquals(R.string.unknown_error, failureMessage(AddBoardFailure.Unknown))
    }
}
