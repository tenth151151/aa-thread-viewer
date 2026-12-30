package io.github.tenth151151.aathreadviewer.threadlist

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tenth151151.aathreadviewer.R
import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import io.github.tenth151151.aathreadviewer.data.ThreadListFailure
import io.github.tenth151151.aathreadviewer.ui.theme.AAThreadViewerTheme

@Composable
fun ThreadListScreen(
    viewModel: ThreadListViewModel,
    displayName: String,
    onOpenThread: (threadKey: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    NoticeEffects(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onRefreshFailureShown = viewModel::refreshFailureShown,
        onLoadFailureShown = viewModel::loadFailureShown,
        onSaveFailedShown = viewModel::saveFailedShown,
        onUnknownErrorShown = viewModel::unknownErrorShown,
    )
    ThreadListContent(
        uiState = uiState,
        displayName = displayName,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        onRefresh = viewModel::refresh,
        onOpenThread = onOpenThread,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadListContent(
    uiState: ThreadListUiState,
    displayName: String,
    snackbarHost: @Composable () -> Unit,
    onRefresh: () -> Unit,
    onOpenThread: (threadKey: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        snackbarHost = snackbarHost,
        topBar = {
            TopAppBar(
                title = { Text(text = displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = { OverflowMenu(isRefreshEnabled = uiState.isReadyForRefresh, onRefresh = onRefresh) },
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (uiState) {
                ThreadListUiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                is ThreadListUiState.Loaded -> {
                    RefreshBox(isRefreshing = uiState.isRefreshing, onRefresh = onRefresh) {
                        LoadedBodyView(uiState = uiState, onOpenThread = onOpenThread)
                    }
                }

                is ThreadListUiState.LoadFailed -> {
                    RefreshBox(isRefreshing = uiState.isRefreshing, onRefresh = onRefresh) {
                        MessageList(message = stringResource(failureMessage(uiState.failure)), isError = true)
                    }
                }
            }
        }
    }
}

// 一覧か過去ログがあるときの取り直しの失敗と、最初の取得の失敗 (過去ログだけを出しているとき)、保存できなかったこと、補助の情報を読めなかった不明な問題は、Snackbar で出す。出し終えたら ViewModel に知らせて、UI state から消してもらう。
// 一覧も過去ログもないときの取り直しの失敗は、画面の中に出す (ThreadListUiState.Loaded.body) ので、ここでは出さない。
// 最初の取得の失敗の文は、取り直しの失敗の文と違い、「取り直せませんでした。」を付けない。
// 複数が同時に立っているときは、SnackbarHostState が順に出す。
@Composable
private fun NoticeEffects(
    uiState: ThreadListUiState,
    snackbarHostState: SnackbarHostState,
    onRefreshFailureShown: () -> Unit,
    onLoadFailureShown: () -> Unit,
    onSaveFailedShown: () -> Unit,
    onUnknownErrorShown: () -> Unit,
) {
    val loaded = uiState as? ThreadListUiState.Loaded
    val saveFailed = loaded?.saveFailed == true
    val unknownError = loaded?.unknownError == true
    val refreshFailure = loaded?.snackbarRefreshFailure
    val loadFailure = loaded?.loadFailure
    val saveFailedMessage = stringResource(R.string.thread_list_save_failed)
    val unknownErrorMessage = stringResource(R.string.unknown_error)
    val refreshFailedMessage =
        refreshFailure?.let {
            stringResource(
                R.string.thread_list_refresh_failed,
                stringResource(failureMessage(it)),
            )
        }
    val loadFailedMessage = loadFailure?.let { stringResource(failureMessage(it)) }
    val currentOnRefreshFailureShown by rememberUpdatedState(onRefreshFailureShown)
    val currentOnLoadFailureShown by rememberUpdatedState(onLoadFailureShown)
    val currentOnSaveFailedShown by rememberUpdatedState(onSaveFailedShown)
    val currentOnUnknownErrorShown by rememberUpdatedState(onUnknownErrorShown)
    LaunchedEffect(unknownError) {
        if (unknownError) {
            snackbarHostState.showSnackbar(unknownErrorMessage)
            currentOnUnknownErrorShown()
        }
    }
    LaunchedEffect(saveFailed) {
        if (saveFailed) {
            snackbarHostState.showSnackbar(saveFailedMessage)
            currentOnSaveFailedShown()
        }
    }
    LaunchedEffect(refreshFailure) {
        if (refreshFailedMessage != null) {
            snackbarHostState.showSnackbar(refreshFailedMessage)
            currentOnRefreshFailureShown()
        }
    }
    LaunchedEffect(loadFailure) {
        if (loadFailedMessage != null) {
            snackbarHostState.showSnackbar(loadFailedMessage)
            currentOnLoadFailureShown()
        }
    }
}

// 引っ張る操作の入れ物。onRefresh の呼び出しで、取り直しの途中かどうかが isRefreshing に反映される。
@Composable
private fun RefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    content: @Composable () -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
        content = { content() },
    )
}

@Composable
private fun OverflowMenu(
    isRefreshEnabled: Boolean,
    onRefresh: () -> Unit,
) {
    // 開け閉めは UI 要素の状態なので、Composable に持つ。
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        val menuDescription = stringResource(R.string.thread_list_menu)
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = menuDescription },
        ) {
            Text(text = stringResource(R.string.thread_list_menu_icon))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.thread_list_refresh)) },
                enabled = isRefreshEnabled,
                onClick = {
                    expanded = false
                    onRefresh()
                },
            )
        }
    }
}

// 引っ張る操作は、スクロールできる入れ物の中でしか受けられないので、メッセージも LazyColumn の 1 つの項目として出す。
@Composable
private fun MessageList(
    message: String,
    isError: Boolean,
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item(key = MESSAGE_ITEM_KEY) {
            Box(modifier = Modifier.fillParentMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = message,
                    textAlign = TextAlign.Center,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun LoadedBodyView(
    uiState: ThreadListUiState.Loaded,
    onOpenThread: (threadKey: String) -> Unit,
) {
    when (val body = uiState.body) {
        LoadedBody.Threads -> {
            ThreadList(uiState = uiState, onOpenThread = onOpenThread)
        }

        LoadedBody.Empty -> {
            MessageList(message = stringResource(R.string.thread_list_empty), isError = false)
        }

        is LoadedBody.RefreshFailed -> {
            MessageList(
                message =
                    stringResource(
                        R.string.thread_list_refresh_failed,
                        stringResource(failureMessage(body.failure)),
                    ),
                isError = true,
            )
        }
    }
}

@Composable
private fun ThreadList(
    uiState: ThreadListUiState.Loaded,
    onOpenThread: (threadKey: String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        val keys = threadItemKeys(uiState.threads)
        itemsIndexed(uiState.threads, key = { index, _ -> keys[index] }) { _, thread ->
            val counts = uiState.countsOf(thread)
            ThreadRow(
                title = thread.title,
                trailing = stringResource(R.string.thread_list_response_count, counts.responseCount),
                unreadCount = counts.unreadCount,
                unreadWidthSample = 0,
                isSaved = thread.key in uiState.savedThreadKeys,
                onClick = { onOpenThread(thread.key) },
            )
        }
        // 過去ログは保存した dat なので、保存済みの印はいつも付ける。
        items(uiState.pastLogs, key = { pastLogItemKey(it.key) }) { pastLog ->
            ThreadRow(
                title = pastLog.title,
                trailing = stringResource(R.string.thread_list_past_log),
                unreadCount = uiState.unreadCountOf(pastLog),
                unreadWidthSample = PAST_LOG_UNREAD_WIDTH_SAMPLE,
                isSaved = true,
                onClick = { onOpenThread(pastLog.key) },
            )
        }
    }
}

// 過去ログの行が未読の数の幅を取るのに使う数。4 桁分の幅にする。5 桁以上は対象にしない。
private const val PAST_LOG_UNREAD_WIDTH_SAMPLE = 9999

@Composable
private fun ThreadRow(
    title: String,
    trailing: String,
    unreadCount: Int?,
    unreadWidthSample: Int,
    isSaved: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 保存していない行も記号を置いて見えなくし、題名の位置を行ごとにそろえる。
        // 保存済みの行は、記号の意味を「保存済み」の文字に置き換える。保存していない行は、意味を空にする。
        val savedDescription = stringResource(R.string.thread_list_saved)
        Text(
            text = stringResource(R.string.thread_list_saved_mark),
            style = MaterialTheme.typography.bodyLarge,
            modifier =
                if (isSaved) {
                    Modifier.clearAndSetSemantics { text = AnnotatedString(savedDescription) }
                } else {
                    Modifier.alpha(0f).clearAndSetSemantics {}
                },
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Column(horizontalAlignment = Alignment.End) {
            Text(text = trailing, style = MaterialTheme.typography.bodySmall)
            // 未読の数の場所は、同じ書式の見えない文字で取り、未読の有無で行の高さが変わらないようにする。見えない文字は、読み上げに出さない。
            // 過去ログの行は 4 桁分の幅をいつも取る。未読の数が出ても題名の幅が変わらず、題名の折り返しと行の高さが変わらないようにするため。
            Box(contentAlignment = Alignment.TopEnd) {
                Text(
                    text = stringResource(R.string.thread_list_unread_count, unreadWidthSample),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.alpha(0f).clearAndSetSemantics {},
                )
                if (unreadCount != null) {
                    Text(
                        text = stringResource(R.string.thread_list_unread_count, unreadCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

private val previewThreads =
    listOf(
        SubjectEntry("1700000001", "Sample thread 1", 120),
        SubjectEntry("1700000002", "Sample thread 2 with a very long title that does not fit in a single line of the screen", 3),
        SubjectEntry("1700000003", "Sample thread 3", 45),
    )

@Composable
private fun PreviewContent(uiState: ThreadListUiState) {
    AAThreadViewerTheme {
        ThreadListContent(
            uiState = uiState,
            displayName = "Sample board",
            snackbarHost = { SnackbarHost(remember { SnackbarHostState() }) },
            onRefresh = {},
            onOpenThread = {},
        )
    }
}

// 1 行目は未読がある行、2 行目は記録がない行、3 行目は未読がない行。
private val previewPositions =
    mapOf(
        "1700000001" to ReadingPosition(lastViewed = 100, readUpTo = 108, datPostCount = 120),
        "1700000003" to ReadingPosition(lastViewed = 45, readUpTo = 45, datPostCount = 45),
        "1600000002" to ReadingPosition(lastViewed = 1, readUpTo = 0, datPostCount = 1000),
    )

@Preview(showBackground = true)
@Composable
private fun ThreadListContentPreview() {
    PreviewContent(
        ThreadListUiState.Loaded(
            previewThreads,
            savedThreadKeys = setOf("1700000001", "1700000003"),
            readingPositions = previewPositions,
        ),
    )
}

private val previewPastLogs =
    listOf(
        PastLogItem("1600000002", "Sample past log 2"),
        PastLogItem("1600000001", "1600000001.dat"),
    )

@Preview(showBackground = true)
@Composable
private fun ThreadListContentPastLogsPreview() {
    PreviewContent(ThreadListUiState.Loaded(previewThreads, pastLogs = previewPastLogs, readingPositions = previewPositions))
}

@Preview(showBackground = true)
@Composable
private fun ThreadListContentPastLogsOnlyPreview() {
    PreviewContent(
        ThreadListUiState.Loaded(emptyList(), pastLogs = previewPastLogs, loadFailure = ThreadListFailure.FetchFailed),
    )
}

@Preview(showBackground = true)
@Composable
private fun ThreadListContentRefreshFailedPreview() {
    PreviewContent(ThreadListUiState.Loaded(previewThreads, refreshFailure = ThreadListFailure.FetchFailed))
}

@Preview(showBackground = true)
@Composable
private fun ThreadListContentEmptyPreview() {
    PreviewContent(ThreadListUiState.Loaded(emptyList()))
}

@Preview(showBackground = true)
@Composable
private fun ThreadListContentEmptyRefreshFailedPreview() {
    PreviewContent(ThreadListUiState.Loaded(emptyList(), refreshFailure = ThreadListFailure.FetchFailed))
}

@Preview(showBackground = true)
@Composable
private fun ThreadListContentLoadingPreview() {
    PreviewContent(ThreadListUiState.Loading)
}

@Preview(showBackground = true)
@Composable
private fun ThreadListContentLoadFailedPreview() {
    PreviewContent(ThreadListUiState.LoadFailed(ThreadListFailure.TooLarge))
}
