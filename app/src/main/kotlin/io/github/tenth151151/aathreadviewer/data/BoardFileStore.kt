package io.github.tenth151151.aathreadviewer.data

import java.io.IOException

/**
 * 板ごとのファイル (`SETTING.TXT` など) を保存するデータ源。
 * スレッドを塞ぐ実装は、関数を main-safe にする (受け取ったディスパッチャーで切り替える)。
 */
interface BoardFileStore {
    /**
     * [bytes] を、板のディレクトリ [directoryName] (`BoardUrl.directoryName`) の `SETTING.TXT` として保存する。
     * ディレクトリがなければ作り、あれば使う。`SETTING.TXT` がすでにあれば置き換える。
     * 保存できないときは [IOException] を投げる。このとき、前の `SETTING.TXT` は変えない。
     */
    suspend fun saveSetting(
        directoryName: String,
        bytes: ByteArray,
    )
}
