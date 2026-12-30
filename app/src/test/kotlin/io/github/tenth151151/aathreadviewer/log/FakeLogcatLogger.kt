package io.github.tenth151151.aathreadviewer.log

import logcat.LogPriority
import logcat.LogcatLogger
import java.util.concurrent.CopyOnWriteArrayList

/** `logcat { }` に渡った内容のうち、[minPriority] 以上のものを覚える [LogcatLogger]。別のスレッドから呼ばれても、覚えられる。 */
class FakeLogcatLogger(
    private val minPriority: LogPriority = LogPriority.VERBOSE,
) : LogcatLogger {
    data class Entry(
        val priority: LogPriority,
        val tag: String,
        val message: String,
    )

    val entries = CopyOnWriteArrayList<Entry>()

    override fun isLoggable(
        priority: LogPriority,
        tag: String,
    ): Boolean = priority.priorityInt >= minPriority.priorityInt

    override fun log(
        priority: LogPriority,
        tag: String,
        message: String,
    ) {
        entries.add(Entry(priority, tag, message))
    }
}
