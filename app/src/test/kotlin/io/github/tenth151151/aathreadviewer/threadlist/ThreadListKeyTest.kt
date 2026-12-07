package io.github.tenth151151.aathreadviewer.threadlist

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ThreadListKeyTest {
    @Test
    fun `画面のキーは板のURLと表示名をそのまま保ってシリアライズできる`() {
        val key = ThreadListKey(boardUrl = "https://example.com:8443/a/test/", displayName = "テスト板 \"1\"")

        val json = Json.encodeToString(ThreadListKey.serializer(), key)

        assertEquals(key, Json.decodeFromString(ThreadListKey.serializer(), json))
    }
}
