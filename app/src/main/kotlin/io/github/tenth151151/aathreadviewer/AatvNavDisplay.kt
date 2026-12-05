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
import io.github.tenth151151.aathreadviewer.thread.ThreadKey
import io.github.tenth151151.aathreadviewer.thread.ThreadScreen
import io.github.tenth151151.aathreadviewer.thread.ThreadViewModel

@Composable
fun AatvNavDisplay(modifier: Modifier = Modifier) {
    val backStack = rememberNavBackStack(BoardListKey)
    val openDat =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            // 選ぶのをやめたときは null で、板一覧のままにする。
            if (uri != null) {
                backStack.add(ThreadKey(uri.toString()))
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
                    )
                }
                entry<ThreadKey> { key ->
                    ThreadScreen(
                        viewModel =
                            hiltViewModel<ThreadViewModel, ThreadViewModel.Factory>(
                                creationCallback = { it.create(key.uri) },
                            ),
                    )
                }
            },
    )
}
