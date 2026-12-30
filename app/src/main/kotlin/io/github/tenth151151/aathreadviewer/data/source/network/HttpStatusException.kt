package io.github.tenth151151.aathreadviewer.data.source.network

import java.io.IOException

/** ステータスが 2xx ではなかった HTTP の応答。[IOException] なので、データ源の失敗として扱われる。 */
class HttpStatusException(
    val code: Int,
) : IOException("HTTP のステータスが $code でした。")
