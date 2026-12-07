package io.github.tenth151151.aathreadviewer.di

import android.content.ContentResolver
import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.tenth151151.aathreadviewer.data.BoardFileStore
import io.github.tenth151151.aathreadviewer.data.BoardRepository
import io.github.tenth151151.aathreadviewer.data.BoardStore
import io.github.tenth151151.aathreadviewer.data.BoardType
import io.github.tenth151151.aathreadviewer.data.ContentResolverDatSource
import io.github.tenth151151.aathreadviewer.data.DatSource
import io.github.tenth151151.aathreadviewer.data.DefaultBoardRepository
import io.github.tenth151151.aathreadviewer.data.DefaultThreadListRepository
import io.github.tenth151151.aathreadviewer.data.DefaultThreadRepository
import io.github.tenth151151.aathreadviewer.data.FileBoardFileStore
import io.github.tenth151151.aathreadviewer.data.HttpSource
import io.github.tenth151151.aathreadviewer.data.OkHttpSource
import io.github.tenth151151.aathreadviewer.data.RoomBoardStore
import io.github.tenth151151.aathreadviewer.data.ThreadListRepository
import io.github.tenth151151.aathreadviewer.data.ThreadRepository
import java.io.File

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds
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
