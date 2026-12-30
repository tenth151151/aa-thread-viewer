package io.github.tenth151151.aathreadviewer.log

import java.util.Collections
import java.util.IdentityHashMap

/**
 * ログに渡す例外を返す。[includeMessage] のときは [error] をそのまま返す。
 * そうでないときは、板の URL やファイルのパスが入ることがあるメッセージを除いた写しを返す。写しは、元の型の名前、スタックトレース、原因の連なり、suppressed を持つ。
 */
internal fun loggedThrowable(
    error: Throwable,
    includeMessage: Boolean,
): Throwable = if (includeMessage) error else copyWithoutMessage(error, Collections.newSetFromMap(IdentityHashMap()))

// [copied] は、写し始めた例外。同じ例外は 2 回写さない。原因が輪になっていても終わり、写しが輪にならないようにするため。
private fun copyWithoutMessage(
    error: Throwable,
    copied: MutableSet<Throwable>,
): Throwable {
    copied.add(error)
    val copy = ThrowableWithoutMessage(error.javaClass.name)
    copy.stackTrace = error.stackTrace
    error.cause?.takeUnless { it in copied }?.let { copy.initCause(copyWithoutMessage(it, copied)) }
    error.suppressed.forEach { if (it !in copied) copy.addSuppressed(copyWithoutMessage(it, copied)) }
    return copy
}

// スタックトレースの見出しの行は toString() なので、元の型の名前を返す。
private class ThrowableWithoutMessage(
    private val originalType: String,
) : Throwable() {
    override fun toString(): String = originalType
}
