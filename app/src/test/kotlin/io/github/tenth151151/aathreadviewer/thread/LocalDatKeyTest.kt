package io.github.tenth151151.aathreadviewer.thread

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalDatKeyTest {
    @Test
    fun `画面のキーはエスケープを含むUriの文字列をそのまま保ってシリアライズできる`() {
        val key = LocalDatKey("content://com.android.providers.downloads.documents/document/msf%3A1000%E3%81%82")

        val json = Json.encodeToString(LocalDatKey.serializer(), key)

        assertEquals(key, Json.decodeFromString(LocalDatKey.serializer(), json))
    }
}
