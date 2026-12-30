package io.github.tenth151151.aathreadviewer

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import io.github.tenth151151.aathreadviewer.log.isDebuggable
import io.github.tenth151151.aathreadviewer.log.minLogPriority
import logcat.AndroidLogcatLogger
import logcat.LogcatLogger

@HiltAndroidApp
class AatvApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // AndroidLogcatLogger.installOnDebuggableApp は debuggable でないと何も出さないので、使わない。
        LogcatLogger.install()
        LogcatLogger.loggers += AndroidLogcatLogger(minLogPriority(applicationInfo.isDebuggable))
    }
}
