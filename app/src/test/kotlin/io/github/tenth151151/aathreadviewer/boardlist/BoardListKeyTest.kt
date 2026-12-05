package io.github.tenth151151.aathreadviewer.boardlist

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class BoardListKeyTest {
    @Test
    fun `板一覧画面のキーはシリアライズして元に戻せる`() {
        val json = Json.encodeToString(BoardListKey.serializer(), BoardListKey)

        assertEquals(BoardListKey, Json.decodeFromString(BoardListKey.serializer(), json))
    }
}
