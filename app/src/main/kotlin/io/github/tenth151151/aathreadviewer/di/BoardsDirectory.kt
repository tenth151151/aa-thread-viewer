package io.github.tenth151151.aathreadviewer.di

import javax.inject.Qualifier

/** 板ごとのファイルを置くディレクトリ (`filesDir/boards`) を選ぶ qualifier。 */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class BoardsDirectory
