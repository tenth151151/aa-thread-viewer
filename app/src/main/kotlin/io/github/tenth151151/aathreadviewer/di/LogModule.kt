package io.github.tenth151151.aathreadviewer.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.tenth151151.aathreadviewer.log.AndroidUnknownErrorLog
import io.github.tenth151151.aathreadviewer.log.UnknownErrorLog
import io.github.tenth151151.aathreadviewer.log.isDebuggable

@Module
@InstallIn(SingletonComponent::class)
object LogModule {
    @Provides
    fun providesUnknownErrorLog(
        @ApplicationContext context: Context,
    ): UnknownErrorLog = AndroidUnknownErrorLog(debuggable = context.applicationInfo.isDebuggable)
}
