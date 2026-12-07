package io.github.tenth151151.aathreadviewer.threadlist

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** [boardUrl] は板の URL (`Board.url`)。[displayName] は、開いたときの板の表示名で、上のバーに出す。 */
@Serializable
data class ThreadListKey(
    val boardUrl: String,
    val displayName: String,
) : NavKey
