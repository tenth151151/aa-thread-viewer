package io.github.tenth151151.aathreadviewer.fontlicense

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class FontLicenseKeyTest {
    @Test
    fun `フォントのライセンス画面のキーはシリアライズして元に戻せる`() {
        val json = Json.encodeToString(FontLicenseKey.serializer(), FontLicenseKey)

        assertEquals(FontLicenseKey, Json.decodeFromString(FontLicenseKey.serializer(), json))
    }
}
