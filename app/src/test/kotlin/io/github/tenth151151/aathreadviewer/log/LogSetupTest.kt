package io.github.tenth151151.aathreadviewer.log

import android.content.pm.ApplicationInfo
import logcat.LogPriority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogSetupTest {
    private fun applicationInfo(flags: Int) = ApplicationInfo().also { it.flags = flags }

    @Test
    fun `FLAG_DEBUGGABLE が立っているアプリは、debuggable である`() {
        assertTrue(applicationInfo(ApplicationInfo.FLAG_DEBUGGABLE or ApplicationInfo.FLAG_HAS_CODE).isDebuggable)
    }

    @Test
    fun `FLAG_DEBUGGABLE が立っていないアプリは、debuggable ではない`() {
        assertFalse(applicationInfo(ApplicationInfo.FLAG_HAS_CODE).isDebuggable)
    }

    @Test
    fun `debuggable なビルドでは、VERBOSE 以上を出す`() {
        assertEquals(LogPriority.VERBOSE, minLogPriority(debuggable = true))
    }

    @Test
    fun `debuggable でないビルドでは、WARN 以上だけを出す`() {
        assertEquals(LogPriority.WARN, minLogPriority(debuggable = false))
    }
}
