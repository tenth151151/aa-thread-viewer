package io.github.tenth151151.aathreadviewer.thread

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** [boardUrl] は板の URL、[threadKey] はスレッドのキー (数字の文字列)。 */
@Serializable
data class BoardThreadKey(
    val boardUrl: String,
    val threadKey: String,
) : NavKey
