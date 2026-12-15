package io.github.tenth151151.aathreadviewer.thread

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class BoardThreadKeyTest {
    @Test
    fun `画面のキーは板のURLとスレッドのキーをシリアライズして戻せる`() {
        val key = BoardThreadKey("https://example.com/board/", "1700000001")

        val json = Json.encodeToString(BoardThreadKey.serializer(), key)

        assertEquals(key, Json.decodeFromString(BoardThreadKey.serializer(), json))
    }
}
