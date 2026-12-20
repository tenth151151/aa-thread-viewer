package io.github.tenth151151.aathreadviewer.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tenth151151.aathreadviewer.R
import io.github.tenth151151.aathreadviewer.dat.Post
import io.github.tenth151151.aathreadviewer.data.ThreadLoadFailure
import io.github.tenth151151.aathreadviewer.ui.theme.AAThreadViewerTheme

@Composable
fun ThreadScreen(
    viewModel: ThreadViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    NoticeEffects(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onUpdateNoticeShown = viewModel::updateNoticeShown,
        onSaveFailedShown = viewModel::saveFailedShown,
    )
    ThreadContent(
        uiState = uiState,
        canUpdate = viewModel.canUpdate,
        onUpdate = viewModel::update,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        modifier = modifier,
    )
}

// 更新の知らせと、保存できなかったことを Snackbar で知らせ、出し終えたら ViewModel に伝える。
// 2 つが同時に立っているときは、更新の知らせを先に出す。保存できなかったことは、更新の知らせが消えてから出す。
@Composable
private fun NoticeEffects(
    uiState: ThreadUiState,
    snackbarHostState: SnackbarHostState,
    onUpdateNoticeShown: () -> Unit,
    onSaveFailedShown: () -> Unit,
) {
    val success = uiState as? ThreadUiState.Success
    val updateNotice = success?.updateNotice
    val saveFailed = success?.saveFailed == true
    val updateNoticeMessage =
        when (updateNotice) {
            is UpdateNotice.NewPosts -> {
                stringResource(R.string.thread_update_added, updateNotice.count)
            }

            UpdateNotice.NoNewPosts -> {
                stringResource(R.string.thread_update_not_added)
            }

            is UpdateNotice.Failed -> {
                stringResource(R.string.thread_update_failed, stringResource(updateFailureMessage(updateNotice.failure)))
            }

            null -> {
                null
            }
        }
    val saveFailedMessage = stringResource(R.string.thread_save_failed)
    val currentOnUpdateNoticeShown by rememberUpdatedState(onUpdateNoticeShown)
    val currentOnSaveFailedShown by rememberUpdatedState(onSaveFailedShown)
    LaunchedEffect(updateNotice) {
        if (updateNoticeMessage != null) {
            snackbarHostState.showSnackbar(updateNoticeMessage)
            currentOnUpdateNoticeShown()
        }
    }
    LaunchedEffect(saveFailed, updateNotice == null) {
        if (saveFailed && updateNotice == null) {
            snackbarHostState.showSnackbar(saveFailedMessage)
            currentOnSaveFailedShown()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadContent(
    uiState: ThreadUiState,
    canUpdate: Boolean,
    onUpdate: () -> Unit,
    snackbarHost: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val aaState = rememberPrototypeAaState()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = snackbarHost,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { barHeading(uiState)?.let { Text(text = headingText(it), maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                actions = {
                    TextButton(onClick = { aaState.panelOpen = !aaState.panelOpen }) { Text(text = "試") }
                    if (canUpdate) OverflowMenu(onUpdate = onUpdate)
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        // 下の余白は、一覧がナビゲーションバーの裏まで描かれるよう、Box ではなく一覧の contentPadding に渡す。
        val layoutDirection = LocalLayoutDirection.current
        val bottomInset = innerPadding.calculateBottomPadding()
        Box(
            modifier =
                Modifier.fillMaxSize().padding(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    top = innerPadding.calculateTopPadding(),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                ),
        ) {
            when (uiState) {
                ThreadUiState.Loading -> {
                    CenteredMessage(stringResource(R.string.thread_loading), modifier = Modifier.padding(bottom = bottomInset))
                }

                is ThreadUiState.Error -> {
                    val message = stringResource(errorMessage(uiState.failure))
                    UpdateBox(canUpdate = canUpdate, isUpdating = uiState.isUpdating, onUpdate = onUpdate) {
                        MessageList(message = message, bottomInset = bottomInset)
                    }
                }

                is ThreadUiState.Success -> {
                    Column {
                        if (aaState.panelOpen) PrototypeAaPanel(aaState)
                        Box(modifier = Modifier.weight(1f)) {
                            UpdateBox(canUpdate = canUpdate, isUpdating = uiState.isUpdating, onUpdate = onUpdate) {
                                PostList(uiState, aaState, bottomInset = bottomInset)
                            }
                        }
                    }
                }
            }
        }
    }
}

// 引っ張る操作の入れ物。更新できないとき (端末の dat) は、入れ物を作らず、そのまま出す。
// onUpdate の呼び出しで、更新の途中かどうかが isUpdating に反映される。
@Composable
private fun UpdateBox(
    canUpdate: Boolean,
    isUpdating: Boolean,
    onUpdate: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (canUpdate) {
        PullToRefreshBox(
            isRefreshing = isUpdating,
            onRefresh = onUpdate,
            modifier = Modifier.fillMaxSize(),
            content = { content() },
        )
    } else {
        content()
    }
}

@Composable
private fun OverflowMenu(onUpdate: () -> Unit) {
    // 開け閉めは UI 要素の状態なので、Composable に持つ。
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        val menuDescription = stringResource(R.string.thread_menu)
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = menuDescription },
        ) {
            Text(text = stringResource(R.string.thread_menu_icon))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.thread_update)) },
                onClick = {
                    expanded = false
                    onUpdate()
                },
            )
        }
    }
}

@Composable
private fun CenteredMessage(
    message: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = message, textAlign = TextAlign.Center)
    }
}

// 引っ張る操作は、スクロールできる入れ物の中でしか受けられないので、メッセージも LazyColumn の 1 つの項目として出す。
@Composable
private fun MessageList(
    message: String,
    bottomInset: Dp,
) {
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset)) {
        item {
            Box(modifier = Modifier.fillParentMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text(text = message, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun PostList(
    uiState: ThreadUiState.Success,
    aaState: PrototypeAaState,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val heading = headingText(uiState.heading)
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomInset + 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(
                text = heading,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(16.dp),
            )
        }
        items(uiState.posts, key = { it.number }) { post ->
            PostItem(post, aaState)
        }
    }
}

@Composable
private fun headingText(heading: ThreadHeading): String =
    when (heading) {
        is ThreadHeading.Title -> heading.text
        is ThreadHeading.FileName -> heading.name
        ThreadHeading.None -> stringResource(R.string.thread_untitled)
    }

@Composable
private fun PostItem(
    post: Post,
    aaState: PrototypeAaState,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        when (post) {
            is Post.Readable -> {
                Text(
                    text = stringResource(R.string.thread_post_header, post.number, post.name, post.dateAndId),
                    style = MaterialTheme.typography.labelMedium,
                )
                PrototypeAaPostBody(post = post, state = aaState)
            }

            is Post.Unreadable -> {
                Text(text = stringResource(R.string.thread_unreadable_post, post.number))
            }
        }
    }
}

private val previewPosts =
    listOf(
        Post.Readable(1, "Name", "", "2026/11/08 12:00:00 ID:abcd1234", "Body line 1\nBody line 2"),
        Post.Unreadable(2),
    )

@Composable
private fun PreviewContent(
    uiState: ThreadUiState,
    canUpdate: Boolean = true,
) {
    AAThreadViewerTheme {
        ThreadContent(
            uiState = uiState,
            canUpdate = canUpdate,
            onUpdate = {},
            snackbarHost = { SnackbarHost(remember { SnackbarHostState() }) },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentPreview() {
    PreviewContent(ThreadUiState.Success(heading = ThreadHeading.Title("Sample thread"), posts = previewPosts))
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentLongTitlePreview() {
    PreviewContent(
        ThreadUiState.Success(
            heading = ThreadHeading.Title("Sample thread with a very long title that does not fit in a single line of the top bar"),
            posts = previewPosts,
        ),
    )
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentUpdatingPreview() {
    PreviewContent(ThreadUiState.Success(heading = ThreadHeading.Title("Sample thread"), posts = previewPosts, isUpdating = true))
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentLocalDatPreview() {
    PreviewContent(ThreadUiState.Success(heading = ThreadHeading.Title("Sample thread"), posts = previewPosts), canUpdate = false)
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentLoadingPreview() {
    PreviewContent(ThreadUiState.Loading)
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentErrorPreview() {
    PreviewContent(ThreadUiState.Error(ThreadLoadFailure.CannotOpen), canUpdate = false)
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentNotDatPreview() {
    PreviewContent(ThreadUiState.Error(ThreadLoadFailure.NotDat), canUpdate = false)
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentTooLargePreview() {
    PreviewContent(ThreadUiState.Error(ThreadLoadFailure.TooLarge), canUpdate = false)
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentFetchFailedPreview() {
    PreviewContent(ThreadUiState.Error(ThreadLoadFailure.FetchFailed))
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentFileNamePreview() {
    PreviewContent(ThreadUiState.Success(heading = ThreadHeading.FileName("1234567890.dat"), posts = previewPosts.take(1)))
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentUntitledPreview() {
    PreviewContent(ThreadUiState.Success(heading = ThreadHeading.None, posts = previewPosts.take(1)))
}
