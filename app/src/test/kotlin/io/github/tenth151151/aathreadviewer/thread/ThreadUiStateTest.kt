package io.github.tenth151151.aathreadviewer.thread

import io.github.tenth151151.aathreadviewer.data.ThreadLoadFailure
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadUiStateTest {
    private val success = ThreadUiState.Success(heading = ThreadHeading.None, posts = emptyList())

    @Test
    fun `最初の読み込みの途中は、更新を受けない`() {
        assertFalse(ThreadUiState.Loading.isReadyForUpdate)
    }

    @Test
    fun `レスを読めたあとは、更新を受ける`() {
        assertTrue(success.isReadyForUpdate)
    }

    @Test
    fun `レスを出して更新している途中は、更新を受けない`() {
        assertFalse(success.copy(isUpdating = true).isReadyForUpdate)
    }

    @Test
    fun `読めなかった画面では、更新を受ける`() {
        assertTrue(ThreadUiState.Error(ThreadLoadFailure.FetchFailed).isReadyForUpdate)
    }

    @Test
    fun `読めなかった画面で更新している途中は、更新を受けない`() {
        assertFalse(ThreadUiState.Error(ThreadLoadFailure.FetchFailed, isUpdating = true).isReadyForUpdate)
    }
}
