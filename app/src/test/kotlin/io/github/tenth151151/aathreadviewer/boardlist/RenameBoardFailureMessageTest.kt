package io.github.tenth151151.aathreadviewer.boardlist

import io.github.tenth151151.aathreadviewer.R
import org.junit.Assert.assertEquals
import org.junit.Test

class RenameBoardFailureMessageTest {
    @Test
    fun `空の表示名には表示名を入れるときの文言を返す`() {
        assertEquals(R.string.rename_board_error_empty_name, renameFailureMessage(RenameBoardFailure.EmptyName))
    }

    @Test
    fun `保存できなかった原因には保存できないときの文言を返す`() {
        assertEquals(R.string.rename_board_error_save_failed, renameFailureMessage(RenameBoardFailure.SaveFailed))
    }

    @Test
    fun `不明な問題には不明な問題の文言を返す`() {
        assertEquals(R.string.unknown_error, renameFailureMessage(RenameBoardFailure.Unknown))
    }
}
