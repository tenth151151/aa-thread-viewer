package io.github.tenth151151.aathreadviewer.di

import android.content.ContentResolver
import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.tenth151151.aathreadviewer.data.BoardRepository
import io.github.tenth151151.aathreadviewer.data.BoardType
import io.github.tenth151151.aathreadviewer.data.DefaultBoardRepository
import io.github.tenth151151.aathreadviewer.data.DefaultReadingPositionRepository
import io.github.tenth151151.aathreadviewer.data.DefaultThreadListRepository
import io.github.tenth151151.aathreadviewer.data.DefaultThreadRepository
import io.github.tenth151151.aathreadviewer.data.ReadingPositionRepository
import io.github.tenth151151.aathreadviewer.data.ThreadListRepository
import io.github.tenth151151.aathreadviewer.data.ThreadRepository
import io.github.tenth151151.aathreadviewer.data.source.database.BoardStore
import io.github.tenth151151.aathreadviewer.data.source.database.ReadingPositionStore
import io.github.tenth151151.aathreadviewer.data.source.database.RoomBoardStore
import io.github.tenth151151.aathreadviewer.data.source.database.RoomReadingPositionStore
import io.github.tenth151151.aathreadviewer.data.source.file.BoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.file.ContentResolverDatSource
import io.github.tenth151151.aathreadviewer.data.source.file.DatSource
import io.github.tenth151151.aathreadviewer.data.source.file.FileBoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.network.HttpSource
import io.github.tenth151151.aathreadviewer.data.source.network.OkHttpSource
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    // 同じスレッドの dat の取得と更新の順番を Repository のインスタンスの中の鍵で保つので、アプリで 1 つにする。
    @Binds
    @Singleton
    abstract fun bindsThreadRepository(repository: DefaultThreadRepository): ThreadRepository

    @Binds
    abstract fun bindsDatSource(datSource: ContentResolverDatSource): DatSource

    @Binds
    abstract fun bindsHttpSource(httpSource: OkHttpSource): HttpSource

    @Binds
    abstract fun bindsBoardRepository(repository: DefaultBoardRepository): BoardRepository

    @Binds
    abstract fun bindsBoardStore(boardStore: RoomBoardStore): BoardStore

    @Binds
    abstract fun bindsBoardFileStore(boardFileStore: FileBoardFileStore): BoardFileStore

    @Binds
    abstract fun bindsThreadListRepository(repository: DefaultThreadListRepository): ThreadListRepository

    @Binds
    abstract fun bindsReadingPositionStore(store: RoomReadingPositionStore): ReadingPositionStore

    // 保存と読み出しの順番を Repository のインスタンスの中で保つので、アプリで 1 つにする。
    @Binds
    @Singleton
    abstract fun bindsReadingPositionRepository(repository: DefaultReadingPositionRepository): ReadingPositionRepository

    companion object {
        @Provides
        fun providesContentResolver(
            @ApplicationContext context: Context,
        ): ContentResolver = context.contentResolver

        @Provides
        @BoardsDirectory
        fun providesBoardsDirectory(
            @ApplicationContext context: Context,
        ): File = File(context.filesDir, "boards")

        // 今の掲示板の種類は、ぜろちゃんねるプラス系だけ。
        @Provides
        fun providesBoardType(): BoardType = BoardType.ZeroChannelPlus
    }
}
