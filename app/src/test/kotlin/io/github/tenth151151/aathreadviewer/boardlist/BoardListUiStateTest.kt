package io.github.tenth151151.aathreadviewer.boardlist

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardListUiStateTest {
    // 板を足すダイアログは、空の URL も確定でき、失敗の理由は確定のあとに出す。
    @Test
    fun `板を足すダイアログは入力した URL が空でも確定できる`() {
        assertTrue(AddBoardDialogState().canConfirm)
    }

    @Test
    fun `板を足している途中は確定できない`() {
        assertFalse(AddBoardDialogState(isAdding = true).canConfirm)
    }

    @Test
    fun `表示名が入っていれば確定できる`() {
        assertTrue(renameDialog().canConfirm("新しい名前"))
    }

    @Test
    fun `表示名が空なら確定できない`() {
        assertFalse(renameDialog().canConfirm(""))
    }

    @Test
    fun `表示名が空白だけなら確定できない`() {
        assertFalse(renameDialog().canConfirm(" 　\t"))
    }

    @Test
    fun `表示名を変えている途中は確定できない`() {
        assertFalse(renameDialog(isRenaming = true).canConfirm("新しい名前"))
    }

    private fun renameDialog(isRenaming: Boolean = false): RenameBoardDialogState =
        RenameBoardDialogState("https://example.com/a/", "Sample board A", isRenaming = isRenaming)
}
