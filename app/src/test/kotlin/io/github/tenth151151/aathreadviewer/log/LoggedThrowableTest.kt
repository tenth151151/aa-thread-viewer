package io.github.tenth151151.aathreadviewer.log

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class LoggedThrowableTest {
    private val secret = "https://example.com/secret/"

    @Test
    fun `メッセージを残すときは、例外をそのまま渡す`() {
        val error = IllegalStateException(secret)

        assertSame(error, loggedThrowable(error, includeMessage = true))
    }

    @Test
    fun `メッセージを残さないときは、原因と suppressed を含めて、型の名前とスタックトレースを残し、メッセージはどこにも出さない`() {
        val cause = IOException("cause $secret")
        val suppressed = IllegalArgumentException("suppressed $secret")
        val error = IllegalStateException(secret, cause)
        error.addSuppressed(suppressed)

        val logged = loggedThrowable(error, includeMessage = false)
        val text = logged.stackTraceToString()

        assertFalse(text, secret in text)
        assertTrue(text, "java.lang.IllegalStateException" in text)
        assertTrue(text, "Caused by: java.io.IOException" in text)
        assertTrue(text, "Suppressed: java.lang.IllegalArgumentException" in text)
        assertNull(logged.message)
        assertArrayEquals(error.stackTrace, logged.stackTrace)
        assertArrayEquals(cause.stackTrace, logged.cause?.stackTrace)
        assertArrayEquals(suppressed.stackTrace, logged.suppressed.single().stackTrace)
    }

    @Test(timeout = 5_000)
    fun `原因が輪になっていても終わり、写しの原因は輪にしない`() {
        val first = IllegalStateException(secret)
        val second = IOException(secret, first)
        first.initCause(second)

        val logged = loggedThrowable(first, includeMessage = false)

        assertNull(logged.cause?.cause)
        assertFalse(secret in logged.stackTraceToString())
    }
}
