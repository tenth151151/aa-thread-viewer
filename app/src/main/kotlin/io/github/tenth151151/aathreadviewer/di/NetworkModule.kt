package io.github.tenth151151.aathreadviewer.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    private const val CALL_TIMEOUT_SECONDS = 30L

    // OkHttpClient は、アプリで 1 つにして使い回す。接続のプールとスレッドのプールを、クライアントごとに持つため。
    // https から http への転送を追うと、暗号化されない通信に落ちるため、スキームが変わる転送は追わない (同じスキームの転送は追う)。
    // OkHttp の既定では、呼び出し全体のタイムアウトがなく、接続、書き込み、読み込みのタイムアウト (各 10 秒) だけがある。
    // 本文を少しずつ返すサーバーで、上限の大きさまで終わらないのを防ぐため、呼び出し全体を 30 秒にする。
    @Provides
    @Singleton
    fun providesOkHttpClient(): OkHttpClient =
        OkHttpClient
            .Builder()
            .followSslRedirects(false)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
}
