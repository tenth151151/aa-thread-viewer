package io.github.tenth151151.aathreadviewer.boardlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // dat を開く操作は、Activity の仕組みを開くので、ViewModel を通さずにそのまま渡す。
    BoardListContent(
        uiState = uiState,
        onOpenAddDialog = viewModel::openAddDialog,
        onCloseAddDialog = viewModel::closeAddDialog,
        onAddBoard = viewModel::addBoard,
        onOpenDat = onOpenDat,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardListContent(
    uiState: BoardListUiState,
    onOpenAddDialog: () -> Unit,
    onCloseAddDialog: () -> Unit,
    onAddBoard: (String) -> Unit,
    onOpenDat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.app_name)) },
                actions = { OverflowMenu(onOpenDat = onOpenDat) },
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

                BoardListState.LoadFailed -> {
                    Text(
                        text = stringResource(R.string.board_list_load_failed),
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp),
                        textAlign = TextAlign.Center,
                    )
                }

                is BoardListState.Loaded -> {
                    if (boards.boards.isEmpty()) {
                        EmptyGuide(onOpenAddDialog = onOpenAddDialog, modifier = Modifier.align(Alignment.Center))
                    } else {
                        BoardList(boards.boards)
                    }
                }
            }
        }
    }

    uiState.addDialog?.let { dialog ->
        AddBoardDialog(state = dialog, onDismiss = onCloseAddDialog, onAddBoard = onAddBoard)
    }
}

@Composable
private fun OverflowMenu(onOpenDat: () -> Unit) {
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
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = BoardListBottomPadding),
    ) {
        items(boards, key = { it.url }) { board ->
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(text = board.displayName, style = MaterialTheme.typography.titleMedium)
                Text(text = board.url, style = MaterialTheme.typography.bodySmall)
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text(text = stringResource(R.string.add_board_url_label)) },
                    singleLine = true,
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
            TextButton(onClick = { onAddBoard(input) }, enabled = !state.isAdding) {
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

private val previewBoards =
    listOf(
        Board("https://example.com/a/", "Sample board A", BoardType.ZeroChannelPlus),
        Board("https://example.com/b/", "Sample board B", BoardType.ZeroChannelPlus),
    )

@Preview(showBackground = true)
@Composable
private fun BoardListContentPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState = BoardListUiState(boards = BoardListState.Loaded(previewBoards)),
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenDat = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentEmptyPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState = BoardListUiState(boards = BoardListState.Loaded(emptyList())),
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenDat = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentLoadingPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState = BoardListUiState(),
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenDat = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BoardListContentLoadFailedPreview() {
    AAThreadViewerTheme {
        BoardListContent(
            uiState = BoardListUiState(boards = BoardListState.LoadFailed),
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenDat = {},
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
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenDat = {},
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
            onOpenAddDialog = {},
            onCloseAddDialog = {},
            onAddBoard = {},
            onOpenDat = {},
        )
    }
}
