package io.github.tenth151151.aathreadviewer.log

import android.content.pm.ApplicationInfo
import logcat.LogPriority

/** debuggable なビルドのアプリか。BuildConfig はビルドの設定で作っていないので、アプリの情報で判定する。 */
internal val ApplicationInfo.isDebuggable: Boolean
    get() = flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

/** `logcat { }` で出す最小のレベル。[debuggable] なビルドではすべて、そうでないビルドでは WARN 以上を出す。 */
internal fun minLogPriority(debuggable: Boolean): LogPriority = if (debuggable) LogPriority.VERBOSE else LogPriority.WARN
