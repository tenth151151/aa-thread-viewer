package io.github.tenth151151.aathreadviewer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.tenth151151.aathreadviewer.boardlist.BoardListKey
import io.github.tenth151151.aathreadviewer.boardlist.BoardListScreen
import io.github.tenth151151.aathreadviewer.boardlist.BoardListViewModel
import io.github.tenth151151.aathreadviewer.fontlicense.FontLicenseKey
import io.github.tenth151151.aathreadviewer.fontlicense.FontLicenseScreen
import io.github.tenth151151.aathreadviewer.thread.BoardThreadKey
import io.github.tenth151151.aathreadviewer.thread.LocalDatKey
import io.github.tenth151151.aathreadviewer.thread.ThreadScreen
import io.github.tenth151151.aathreadviewer.thread.ThreadSource
import io.github.tenth151151.aathreadviewer.thread.ThreadViewModel
import io.github.tenth151151.aathreadviewer.threadlist.ThreadListKey
import io.github.tenth151151.aathreadviewer.threadlist.ThreadListScreen
import io.github.tenth151151.aathreadviewer.threadlist.ThreadListViewModel

@Composable
fun AatvNavDisplay(modifier: Modifier = Modifier) {
    val backStack = rememberNavBackStack(BoardListKey)
    val openDat =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            // 選ぶのをやめたときは null で、板一覧のままにする。
            if (uri != null) {
                backStack.add(LocalDatKey(uri.toString()))
            }
        }

    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        // 既定のリストが置き換わるので、rememberSaveableStateHolderNavEntryDecorator() も並べる。
        // ViewModel は、この順で並べたデコレーターによって、画面のエントリーにスコープする。
        entryDecorators =
            listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
        modifier = modifier,
        entryProvider =
            entryProvider {
                entry<BoardListKey> {
                    BoardListScreen(
                        viewModel = hiltViewModel<BoardListViewModel>(),
                        onOpenDat = {
                            // dat には決まった MIME タイプがなく、ファイルを渡すアプリによって値が変わるので、すべてのファイルを選べるようにする。
                            openDat.launch(arrayOf("*/*"))
                        },
                        onOpenFontLicense = {
                            // 画面の切り替えの途中もメニューの項目を押せるので、続けて押されても、フォントのライセンスを重ねて積まない。板の行との続けた押しも同じ。
                            backStack.pushFontLicense()
                        },
                        onOpenBoard = { url, displayName ->
                            // 画面の切り替えの途中も板の行を押せるので、続けて押されても、スレッド一覧を重ねて積まない。メニューの項目との続けた押しも同じ。
                            backStack.pushThreadList(ThreadListKey(url, displayName))
                        },
                    )
                }
                entry<FontLicenseKey> {
                    FontLicenseScreen()
                }
                entry<ThreadListKey> { key ->
                    ThreadListScreen(
                        viewModel =
                            hiltViewModel<ThreadListViewModel, ThreadListViewModel.Factory>(
                                creationCallback = { it.create(key.boardUrl) },
                            ),
                        displayName = key.displayName,
                        onOpenThread = { threadKey ->
                            // 画面の切り替えの途中も行を押せるので、続けて押されても、スレッドの画面を重ねて積まない。
                            backStack.pushThread(BoardThreadKey(key.boardUrl, threadKey))
                        },
                    )
                }
                entry<LocalDatKey> { key ->
                    ThreadScreen(
                        viewModel =
                            hiltViewModel<ThreadViewModel, ThreadViewModel.Factory>(
                                creationCallback = { it.create(ThreadSource.LocalDat(key.uri)) },
                            ),
                    )
                }
                entry<BoardThreadKey> { key ->
                    ThreadScreen(
                        viewModel =
                            hiltViewModel<ThreadViewModel, ThreadViewModel.Factory>(
                                creationCallback = { it.create(ThreadSource.BoardThread(key.boardUrl, key.threadKey)) },
                            ),
                    )
                }
            },
    )
}
