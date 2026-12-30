package io.github.tenth151151.aathreadviewer.boardlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tenth151151.aathreadviewer.R
import io.github.tenth151151.aathreadviewer.data.Board
import io.github.tenth151151.aathreadviewer.data.BoardType
import io.github.tenth151151.aathreadviewer.ui.theme.AAThreadViewerTheme

@Composable
fun BoardListScreen(
    viewModel: BoardListViewModel,
    onOpenDat: () -> Unit,
    onOpenFontLicense: () -> Unit,
    onOpenBoard: (url: String, displayName: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // dat を開く操作と、板を開く画面の切り替えは、ViewModel を通さずにそのまま渡す。
    BoardListContent(
        uiState = uiState,
        onRetry = viewModel::retry,
        onOpenAddDialog = viewModel::openAddDialog,
        onCloseAddDialog = viewModel::closeAddDialog,
        onAddBoard = viewModel::addBoard,
        onOpenRenameDialog = viewModel::openRenameDialog,
        onCloseRenameDialog = viewModel::closeRenameDialog,
        onRenameBoard = viewModel::renameBoard,
        onOpenDeleteDialog = viewModel::openDeleteDialog,
        onCloseDeleteDialog = viewModel::closeDeleteDialog,
        onDeleteBoard = viewModel::deleteBoard,
        onOpenDat = onOpenDat,
        onOpenFontLicense = onOpenFontLicense,
        onOpenBoard = onOpenBoard,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardListContent(
    uiState: BoardListUiState,
    onRetry: () -> Unit,
    onOpenAddDialog: () -> Unit,
    onCloseAddDialog: () -> Unit,
    onAddBoard: (String) -> Unit,
    onOpenRenameDialog: (String, String) -> Unit,
    onCloseRenameDialog: () -> Unit,
    onRenameBoard: (String) -> Unit,
    onOpenDeleteDialog: (String, String) -> Unit,
    onCloseDeleteDialog: () -> Unit,
    onDeleteBoard: (Boolean) -> Unit,
    onOpenDat: () -> Unit,
    onOpenFontLicense: () -> Unit,
    onOpenBoard: (url: String, displayName: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                // material3 1.5.0 の TopAppBar の、ステータスバーの分を除いた高さは、expandedHeight (既定 64dp) とタイトルの高さの大きいほうになる。
                // タイトルのほうが高いと縦の余白が 0 になり、文字を大きくするとステータスバーに寄るので、余白を足す。
                title = { Text(text = stringResource(R.string.app_name), modifier = Modifier.padding(vertical = 8.dp)) },
                actions = { OverflowMenu(onOpenDat = onOpenDat, onOpenFontLicense = onOpenFontLicense) },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onOpenAddDialog) {
                Text(text = stringResource(R.string.board_list_add))
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (val boards = uiState.boards) {
                BoardListState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                is BoardListState.LoadFailed -> {
                    LoadFailedGuide(failure = boards.failure, onRetry = onRetry, modifier = Modifier.align(Alignment.Center))
                }

                is BoardListState.Loaded -> {
                    if (boards.boards.isEmpty()) {
                        EmptyGuide(onOpenAddDialog = onOpenAddDialog, modifier = Modifier.align(Alignment.Center))
                    } else {
                        BoardList(
                            boards = boards.boards,
                            onRename = onOpenRenameDialog,
                            onDelete = onOpenDeleteDialog,
                            onOpen = onOpenBoard,
                        )
                    }
                }
            }
        }
    }

    uiState.addDialog?.let { dialog ->
        AddBoardDialog(state = dialog, onDismiss = onCloseAddDialog, onAddBoard = onAddBoard)
    }

    uiState.renameDialog?.let { dialog ->
        RenameBoardDialog(state = dialog, onDismiss = onCloseRenameDialog, onRename = onRenameBoard)
    }

    uiState.deleteDialog?.let { dialog ->
        DeleteBoardDialog(state = dialog, onDismiss = onCloseDeleteDialog, onDelete = onDeleteBoard)
    }
}

@Composable
private fun OverflowMenu(
    onOpenDat: () -> Unit,
    onOpenFontLicense: () -> Unit,
) {
    // 開け閉めは UI 要素の状態なので、Composable に持つ。
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        val menuDescription = stringResource(R.string.board_list_menu)
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = menuDescription },
        ) {
            Text(text = stringResource(R.string.board_list_menu_icon))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.board_list_open_dat)) },
                onClick = {
                    expanded = false
                    onOpenDat()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.board_list_font_license)) },
                onClick = {
                    expanded = false
                    onOpenFontLicense()
                },
            )
        }
    }
}

@Composable
private fun LoadFailedGuide(
    failure: BoardListFailure,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = stringResource(loadFailureMessage(failure)), textAlign = TextAlign.Center)
        Button(onClick = onRetry) {
            Text(text = stringResource(R.string.board_list_retry))
        }
    }
}

@Composable
private fun EmptyGuide(
    onOpenAddDialog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = stringResource(R.string.board_list_empty), textAlign = TextAlign.Center)
        Button(onClick = onOpenAddDialog) {
            Text(text = stringResource(R.string.board_list_add))
        }
    }
}

// 一覧の下端に足す余白。ボタン (Material 3 の FAB) が一覧の上に重なる高さに、行との間の余白を足した値である。
// 重なる高さは、拡張 FAB の高さ 56dp と、Scaffold が FAB の下に空ける余白 16dp の合計の 72dp。
// 行との間の余白は 16dp とし、合計を 88dp にする。
private val BoardListBottomPadding = 88.dp

@Composable
private fun BoardList(
    boards: List<Board>,
    onRename: (String, String) -> Unit,
    onDelete: (String, String) -> Unit,
    onOpen: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = BoardListBottomPadding),
    ) {
        items(boards, key = { it.url }) { board ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 押せるのは、文字の部分だけにする。右のメニューのボタンは、押せる範囲が重ならない。
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .clickable { onOpen(board.url, board.displayName) }
                            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    Text(
                        text = board.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(text = board.url, style = MaterialTheme.typography.bodySmall)
                }
                BoardRowMenu(
                    board = board,
                    onRename = { onRename(board.url, board.displayName) },
                    onDelete = { onDelete(board.url, board.displayName) },
                )
            }
        }
    }
}

@Composable
private fun AddBoardDialog(
    state: AddBoardDialogState,
    onDismiss: () -> Unit,
    onAddBoard: (String) -> Unit,
) {
    // 入れている URL の文字は、UI 要素の状態なので、Composable に持つ。
    var input by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.board_list_add)) },
        text = {
            // 中身がダイアログに入りきらないと見切れるおそれがあるので、スクロールできるようにする。
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text(text = stringResource(R.string.add_board_url_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions =
                        KeyboardActions(
                            onDone = {
                                if (state.canConfirm) onAddBoard(input)
                                // 確定できないときもキーボードは閉じる。閉じるのは、完了キーの既定の動きに任せる。
                                defaultKeyboardAction(ImeAction.Done)
                            },
                        ),
                    isError = state.failure != null,
                )
                state.failure?.let {
                    Text(
                        text = stringResource(failureMessage(it)),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (state.isAdding) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAddBoard(input) }, enabled = state.canConfirm) {
                Text(text = stringResource(R.string.add_board_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.isAdding) {
                Text(text = stringResource(R.string.add_board_cancel))
            }
        },
    )
}

@Composable
private fun BoardRowMenu(
    board: Board,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    // 開け閉めは UI 要素の状態なので、Composable に持つ。
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        val menuDescription = stringResource(R.string.board_list_row_menu, board.displayName)
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = menuDescription },
        ) {
            Text(text = stringResource(R.string.board_list_row_menu_icon))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.board_list_rename)) },
                onClick = {
                    expanded = false
                    onRename()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.board_list_delete)) },
                onClick = {
                    expanded = false
                    onDelete()
                },
            )
        }
    }
}

@Composable
private fun RenameBoardDialog(
    state: RenameBoardDialogState,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
) {
    // 入れている表示名の文字は、UI 要素の状態なので、Composable に持つ。初期値は、開いたときの表示名。
    var input by rememberSaveable { mutableStateOf(state.displayName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.rename_board_title)) },
        text = {
            // 中身がダイアログに入りきらないと見切れるおそれがあるので、スクロールできるようにする。
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = state.url, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text(text = stringResource(R.string.rename_board_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions =
                        KeyboardActions(
                            onDone = {
                                if (state.canConfirm(input)) onRename(input)
                                // 確定できないときもキーボードは閉じる。閉じるのは、完了キーの既定の動きに任せる。
                                defaultKeyboardAction(ImeAction.Done)
                            },
                        ),
                    isError = state.failure != null,
                )
                state.failure?.let {
                    Text(
                        text = stringResource(renameFailureMessage(it)),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (state.isRenaming) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onRename(input) }, enabled = state.canConfirm(input)) {
                Text(text = stringResource(R.string.rename_board_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.isRenaming) {
                Text(text = stringResource(R.string.rename_board_cancel))
            }
        },
    )
}

@Composable
private fun DeleteBoardDialog(
    state: DeleteBoardDialogState,
    onDismiss: () -> Unit,
    onDelete: (Boolean) -> Unit,
) {
    if (state.failure == DeleteBoardFailure.DataNotDeleted) {
        // 板はもう消えている。そのことを知らせて閉じるだけにする。
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(text = stringResource(R.string.delete_board_title)) },
            text = { Text(text = stringResource(deleteFailureMessage(DeleteBoardFailure.DataNotDeleted))) },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.delete_board_close))
                }
            },
        )
        return
    }
    // チェックは UI 要素の状態なので、Composable に持つ。最初は外しておく。
    var deleteData by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.delete_board_title)) },
        text = {
            // 中身がダイアログに入りきらないと見切れるおそれがあるので、スクロールできるようにする。
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = stringResource(R.string.delete_board_message, state.displayName))
                Text(text = state.url, style = MaterialTheme.typography.bodySmall)
                Row(
                    modifier =
                        Modifier.toggleable(
                            value = deleteData,
                            enabled = !state.isDeleting,
                            role = Role.Checkbox,
                            onValueChange = { deleteData = it },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = deleteData, onCheckedChange = null, enabled = !state.isDeleting)
                    Text(text = stringResource(R.string.delete_board_with_data), modifier = Modifier.padding(start = 8.dp))
                }
                state.failure?.let {
                    Text(
                        text = stringResource(deleteFailureMessage(it)),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (state.isDeleting) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDelete(deleteData) }, enabled = !state.isDeleting) {
                Text(text = stringResource(R.string.delete_board_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.isDeleting) {
                Text(text = stringResource(R.string.delete_board_cancel))
            }
        },
    )
}

private val previewBoards =
    listOf(
        Board("https://example.com/a/", "Sample board A", BoardType.ZeroChannelPlus),
        Board("https://example.com/b/", "Sample board B", BoardType.ZeroChannelPlus),
        Board(
            "https://example.com/c/",
            "A very long board display name that does not fit on a single line of the board list row",
            BoardType.ZeroChannelPlus,
        ),
    )

@Preview(showBackground = true)
@Composable
private fun BoardListContentPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState = BoardListUiState(boards = BoardListState.Loaded(previewBoards)),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentEmptyPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState = BoardListUiState(boards = BoardListState.Loaded(emptyList())),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentLoadingPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState = BoardListUiState(),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentLoadFailedPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState = BoardListUiState(boards = BoardListState.LoadFailed(BoardListFailure.Unreadable)),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentLoadUnknownFailedPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState = BoardListUiState(boards = BoardListState.LoadFailed(BoardListFailure.Unknown)),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentAddingPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState =
                BoardListUiState(
                    boards = BoardListState.Loaded(previewBoards),
                    addDialog = AddBoardDialogState(isAdding = true),
                ),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentAddFailedPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState =
                BoardListUiState(
                    boards = BoardListState.Loaded(previewBoards),
                    addDialog = AddBoardDialogState(failure = AddBoardFailure.NotHttps),
                ),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentRenamingPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState =
                BoardListUiState(
                    boards = BoardListState.Loaded(previewBoards),
                    renameDialog = RenameBoardDialogState("https://example.com/a/", "Sample board A"),
                ),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentRenameFailedPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState =
                BoardListUiState(
                    boards = BoardListState.Loaded(previewBoards),
                    renameDialog =
                        RenameBoardDialogState(
                            "https://example.com/a/",
                            "Sample board A",
                            failure = RenameBoardFailure.SaveFailed,
                        ),
                ),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentRenameSavingPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState =
                BoardListUiState(
                    boards = BoardListState.Loaded(previewBoards),
                    renameDialog = RenameBoardDialogState("https://example.com/a/", "Sample board A", isRenaming = true),
                ),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentDeletingPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState =
                BoardListUiState(
                    boards = BoardListState.Loaded(previewBoards),
                    deleteDialog = DeleteBoardDialogState("https://example.com/a/", "Sample board A"),
                ),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentDeleteInProgressPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState =
                BoardListUiState(
                    boards = BoardListState.Loaded(previewBoards),
                    deleteDialog = DeleteBoardDialogState("https://example.com/a/", "Sample board A", isDeleting = true),
                ),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentDeleteFailedPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState =
                BoardListUiState(
                    boards = BoardListState.Loaded(previewBoards),
                    deleteDialog = DeleteBoardDialogState("https://example.com/a/", "Sample board A", failure = DeleteBoardFailure.Failed),
                ),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentDataNotDeletedPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState =
                BoardListUiState(
                    boards = BoardListState.Loaded(previewBoards),
                    deleteDialog =
                        DeleteBoardDialogState(
                            "https://example.com/a/",
                            "Sample board A",
                            failure = DeleteBoardFailure.DataNotDeleted,
                        ),
                ),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

private const val PREVIEW_LONG_URL =
    "https://very-long-subdomain-name.example.com/a-very-long-board-directory-name-for-preview/"

private const val PREVIEW_LONG_DISPLAY_NAME =
    "A very long board display name that does not fit on a single line of the dialog"

@Preview(showBackground = true)
@Composable
private fun BoardListContentRenamingLongTextPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState =
                BoardListUiState(
                    boards = BoardListState.Loaded(previewBoards),
                    renameDialog = RenameBoardDialogState(PREVIEW_LONG_URL, PREVIEW_LONG_DISPLAY_NAME),
                ),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentDeletingLongTextPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState =
                BoardListUiState(
                    boards = BoardListState.Loaded(previewBoards),
                    deleteDialog = DeleteBoardDialogState(PREVIEW_LONG_URL, PREVIEW_LONG_DISPLAY_NAME),
                ),
            onRetry = {},
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenRenameDialog = { _, _ -> },
            onCloseRenameDialog = {},
            onRenameBoard = {},
            onOpenDeleteDialog = { _, _ -> },
            onCloseDeleteDialog = {},
            onDeleteBoard = {},
            onOpenDat = {},
            onOpenFontLicense = {},
            onOpenBoard = { _, _ -> },
        )
    }
}
