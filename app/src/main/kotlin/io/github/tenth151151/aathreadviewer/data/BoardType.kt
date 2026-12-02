package io.github.tenth151151.aathreadviewer.data

import java.nio.charset.Charset

/**
 * 掲示板の種類。dat の文字コードは、種類で決まる。
 * Room には定数の名前の文字列 (TEXT) で保存されるので、定数の名前を変えると保存済みの行を読めなくなる。
 */
enum class BoardType(
    val charset: Charset,
) {
    ZeroChannelPlus(Charset.forName("windows-31j")),
}
