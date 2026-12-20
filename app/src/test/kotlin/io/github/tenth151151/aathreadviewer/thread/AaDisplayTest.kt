package io.github.tenth151151.aathreadviewer.thread

import org.junit.Assert.assertEquals
import org.junit.Test

class AaDisplayTest {
    @Test
    fun `見分けが AA で切り替えていないときは AA の見せ方にする`() {
        assertEquals(true, showAsAa(detectedAsAa = true, toggled = false))
    }

    @Test
    fun `見分けが文章で切り替えていないときは文章の見せ方にする`() {
        assertEquals(false, showAsAa(detectedAsAa = false, toggled = false))
    }

    @Test
    fun `見分けが AA で切り替えたときは文章の見せ方にする`() {
        assertEquals(false, showAsAa(detectedAsAa = true, toggled = true))
    }

    @Test
    fun `見分けが文章で切り替えたときは AA の見せ方にする`() {
        assertEquals(true, showAsAa(detectedAsAa = false, toggled = true))
    }
}
