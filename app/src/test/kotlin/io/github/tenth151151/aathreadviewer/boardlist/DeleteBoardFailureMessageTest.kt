package io.github.tenth151151.aathreadviewer.boardlist

import io.github.tenth151151.aathreadviewer.R
import org.junit.Assert.assertEquals
import org.junit.Test

class DeleteBoardFailureMessageTest {
    @Test
    fun `板を消せなかった原因には消せないときの文言を返す`() {
        assertEquals(R.string.delete_board_error_failed, deleteFailureMessage(DeleteBoardFailure.Failed))
    }

    @Test
    fun `データを消せなかった原因には板は消したときの文言を返す`() {
        assertEquals(R.string.delete_board_error_data_not_deleted, deleteFailureMessage(DeleteBoardFailure.DataNotDeleted))
    }

    @Test
    fun `不明な問題には不明な問題の文言を返す`() {
        assertEquals(R.string.unknown_error, deleteFailureMessage(DeleteBoardFailure.Unknown))
    }
}
