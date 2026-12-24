package io.github.tenth151151.aathreadviewer.di

import javax.inject.Qualifier

/** 画面より長く続ける処理を起こす、アプリで 1 つの `CoroutineScope` を選ぶ qualifier。 */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class ApplicationScope
