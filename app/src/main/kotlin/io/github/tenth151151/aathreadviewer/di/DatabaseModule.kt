package io.github.tenth151151.aathreadviewer.di

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.tenth151151.aathreadviewer.data.source.database.BoardDao
import io.github.tenth151151.aathreadviewer.data.source.database.BoardDatabase
import io.github.tenth151151.aathreadviewer.data.source.database.ReadingPositionDao
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    // データベースは、アプリで 1 つにする。
    @Provides
    @Singleton
    fun providesBoardDatabase(
        @ApplicationContext context: Context,
        @Dispatcher(AatvDispatchers.IO) ioDispatcher: CoroutineDispatcher,
    ): BoardDatabase =
        Room
            .databaseBuilder<BoardDatabase>(context, "boards.db")
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(ioDispatcher)
            .build()

    @Provides
    fun providesBoardDao(database: BoardDatabase): BoardDao = database.boardDao()

    @Provides
    fun providesReadingPositionDao(database: BoardDatabase): ReadingPositionDao = database.readingPositionDao()
}
