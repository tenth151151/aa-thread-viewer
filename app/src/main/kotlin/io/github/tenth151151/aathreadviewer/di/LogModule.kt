package io.github.tenth151151.aathreadviewer.di

import android.content.Context
import android.content.pm.ApplicationInfo
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.tenth151151.aathreadviewer.log.AndroidUnknownErrorLog
import io.github.tenth151151.aathreadviewer.log.UnknownErrorLog

@Module
@InstallIn(SingletonComponent::class)
object LogModule {
    // BuildConfig はビルドの設定で作っていないので、debug ビルドかどうかはアプリの情報で判定する。
    @Provides
    fun providesUnknownErrorLog(
        @ApplicationContext context: Context,
    ): UnknownErrorLog = AndroidUnknownErrorLog(debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
}
