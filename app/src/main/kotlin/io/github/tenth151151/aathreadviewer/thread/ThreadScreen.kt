package io.github.tenth151151.aathreadviewer.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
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
    SaveFailedEffect(
        saveFailed = (uiState as? ThreadUiState.Success)?.saveFailed == true,
        snackbarHostState = snackbarHostState,
        onSaveFailedShown = viewModel::saveFailedShown,
    )
    ThreadContent(
        uiState = uiState,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        modifier = modifier,
    )
}

// 保存できなかったことを Snackbar で知らせ、出し終えたら ViewModel に伝える。
@Composable
private fun SaveFailedEffect(
    saveFailed: Boolean,
    snackbarHostState: SnackbarHostState,
    onSaveFailedShown: () -> Unit,
) {
    val message = stringResource(R.string.thread_save_failed)
    val currentOnSaveFailedShown by rememberUpdatedState(onSaveFailedShown)
    LaunchedEffect(saveFailed) {
        if (saveFailed) {
            snackbarHostState.showSnackbar(message)
            currentOnSaveFailedShown()
        }
    }
}

@Composable
fun ThreadContent(
    uiState: ThreadUiState,
    snackbarHost: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (uiState) {
            ThreadUiState.Loading -> CenteredMessage(stringResource(R.string.thread_loading))
            is ThreadUiState.Error -> CenteredMessage(stringResource(errorMessage(uiState.failure)))
            is ThreadUiState.Success -> PostList(uiState)
        }
        Box(modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding()) {
            snackbarHost()
        }
    }
}

@Composable
private fun CenteredMessage(
    message: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = message, textAlign = TextAlign.Center)
    }
}

@Composable
private fun PostList(
    uiState: ThreadUiState.Success,
    modifier: Modifier = Modifier,
) {
    val heading = headingText(uiState.heading)
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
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
            PostItem(post)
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
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        when (post) {
            is Post.Readable -> {
                Text(
                    text = stringResource(R.string.thread_post_header, post.number, post.name, post.dateAndId),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(text = post.body)
            }

            is Post.Unreadable -> {
                Text(text = stringResource(R.string.thread_unreadable_post, post.number))
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentPreview() {
    AAThreadViewerTheme {
        ThreadContent(
            uiState =
                ThreadUiState.Success(
                    heading = ThreadHeading.Title("Sample thread"),
                    posts =
                        listOf(
                            Post.Readable(1, "Name", "", "2026/11/08 12:00:00 ID:abcd1234", "Body line 1\nBody line 2"),
                            Post.Unreadable(2),
                        ),
                ),
            snackbarHost = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentLoadingPreview() {
    AAThreadViewerTheme {
        ThreadContent(uiState = ThreadUiState.Loading, snackbarHost = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentErrorPreview() {
    AAThreadViewerTheme {
        ThreadContent(uiState = ThreadUiState.Error(ThreadLoadFailure.CannotOpen), snackbarHost = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentNotDatPreview() {
    AAThreadViewerTheme {
        ThreadContent(uiState = ThreadUiState.Error(ThreadLoadFailure.NotDat), snackbarHost = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentTooLargePreview() {
    AAThreadViewerTheme {
        ThreadContent(uiState = ThreadUiState.Error(ThreadLoadFailure.TooLarge), snackbarHost = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentFetchFailedPreview() {
    AAThreadViewerTheme {
        ThreadContent(uiState = ThreadUiState.Error(ThreadLoadFailure.FetchFailed), snackbarHost = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentFileNamePreview() {
    AAThreadViewerTheme {
        ThreadContent(
            uiState =
                ThreadUiState.Success(
                    heading = ThreadHeading.FileName("1234567890.dat"),
                    posts = listOf(Post.Readable(1, "Name", "", "2026/11/08 12:00:00 ID:abcd1234", "Body")),
                ),
            snackbarHost = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ThreadContentUntitledPreview() {
    AAThreadViewerTheme {
        ThreadContent(
            uiState =
                ThreadUiState.Success(
                    heading = ThreadHeading.None,
                    posts = listOf(Post.Readable(1, "Name", "", "2026/11/08 12:00:00 ID:abcd1234", "Body")),
                ),
            snackbarHost = {},
        )
    }
}
