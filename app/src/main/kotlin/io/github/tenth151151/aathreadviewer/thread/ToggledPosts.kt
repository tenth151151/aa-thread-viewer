package io.github.tenth151151.aathreadviewer.thread

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver

/**
 * 切り替えたレスの番号の集まり [numbers] に、[number] を足したり外したりした新しい集まりを返す。
 */
internal fun toggleNumber(
    numbers: Set<Int>,
    number: Int,
): Set<Int> = if (number in numbers) numbers - number else numbers + number

/** 切り替えたレスの番号の集まりを、整数のリストにして保存する。 */
internal val toggledPostsSaver: Saver<Set<Int>, Any> =
    listSaver(
        save = { numbers -> numbers.sorted() },
        restore = { saved -> saved.toSet() },
    )
