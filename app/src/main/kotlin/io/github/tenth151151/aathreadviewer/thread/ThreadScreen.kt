package io.github.tenth151151.aathreadviewer.thread

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tenth151151.aathreadviewer.R
import io.github.tenth151151.aathreadviewer.dat.Post
import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import io.github.tenth151151.aathreadviewer.data.ThreadLoadFailure
import io.github.tenth151151.aathreadviewer.ui.theme.AAThreadViewerTheme
import kotlinx.coroutines.launch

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
        onUnknownErrorShown = viewModel::unknownErrorShown,
    )
    // 板のスレッドの位置を、ON_STOP と、画面が組み立てから外れるときに保存する。
    LifecycleStartEffect(viewModel) {
        onStopOrDispose { viewModel.savePosition() }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    ThreadContent(
        uiState = uiState,
        canUpdate = viewModel.canUpdate,
        onUpdate = viewModel::update,
        onPositionShown = viewModel::positionShown,
        // 画面を離れたあと (切り替えの動きの途中) にスクロールが止まっても、保存しない。
        onSavePosition = { if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) viewModel.savePosition() },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        modifier = modifier,
    )
}

// 更新の知らせと、保存できなかったことと、読んだ位置を読めなかった不明な問題を Snackbar で知らせ、出し終えたら ViewModel に伝える。
// 3 つが同時に立っているときは、更新の知らせ、不明な問題、保存できなかったことの順に出るはず (LaunchedEffect の並びからの推論で、画面では確かめていない)。保存できなかったことは、更新の知らせが消えてから出す。
@Composable
private fun NoticeEffects(
    uiState: ThreadUiState,
    snackbarHostState: SnackbarHostState,
    onUpdateNoticeShown: () -> Unit,
    onSaveFailedShown: () -> Unit,
    onUnknownErrorShown: () -> Unit,
) {
    val success = uiState as? ThreadUiState.Success
    val updateNotice = success?.updateNotice
    val saveFailed = success?.saveFailed == true
    val unknownError = success?.unknownError == true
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
    val unknownErrorMessage = stringResource(R.string.unknown_error)
    val currentOnUpdateNoticeShown by rememberUpdatedState(onUpdateNoticeShown)
    val currentOnSaveFailedShown by rememberUpdatedState(onSaveFailedShown)
    val currentOnUnknownErrorShown by rememberUpdatedState(onUnknownErrorShown)
    LaunchedEffect(updateNotice) {
        if (updateNoticeMessage != null) {
            snackbarHostState.showSnackbar(updateNoticeMessage)
            currentOnUpdateNoticeShown()
        }
    }
    LaunchedEffect(unknownError) {
        if (unknownError) {
            snackbarHostState.showSnackbar(unknownErrorMessage)
            currentOnUnknownErrorShown()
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
    onPositionShown: (ReadingPosition) -> Unit,
    onSavePosition: () -> Unit,
    snackbarHost: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 末尾で引っ張る操作の受け手。上のバーがスクロールの操作を受けるときに読み、組み立ての中では読まない。
    var pullUpConnection by remember { mutableStateOf<PullUpConnection?>(null) }
    // 上のバーは、末尾の操作の受け手の親なので、指を戻した分を先に受け取る。末尾で引いた分がある間はバーを動かさず、引いた量を先に減らせるようにする。
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(canScroll = { pullUpConnection?.hasPulled != true })
    // 印を出す側は、ビジネスロジックが使わない UI 要素の状態なので、Composable に持つ。末尾で始めた更新の間だけ下に出す。
    var updatingFromEnd by rememberSaveable { mutableStateOf(false) }
    val isUpdating = uiState is ThreadUiState.Success && uiState.isUpdating
    LaunchedEffect(isUpdating) {
        if (!isUpdating) updatingFromEnd = false
    }
    // 先頭とメニューで始める更新は、印を上に出す。更新の途中の操作では、印を出す側を変えない。
    val updateFromStart = {
        if (!isUpdating) updatingFromEnd = false
        onUpdate()
    }
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = snackbarHost,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { barHeading(uiState)?.let { Text(text = headingText(it), maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                actions = { if (canUpdate) OverflowMenu(isUpdateEnabled = uiState.isReadyForUpdate, onUpdate = updateFromStart) },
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
                    val refreshingAtEnd = uiState.isUpdating && updatingFromEnd
                    UpdateBox(
                        canUpdate = canUpdate,
                        isUpdating = uiState.isUpdating && !updatingFromEnd,
                        onUpdate = updateFromStart,
                        // 末尾で始めた更新の間は、先頭で引っ張っても印を動かさず、次の更新を始めない。
                        enabled = !refreshingAtEnd,
                    ) {
                        PullUpBox(
                            canUpdate = canUpdate,
                            isUpdating = uiState.isUpdating,
                            isRefreshing = refreshingAtEnd,
                            bottomInset = bottomInset,
                            onConnectionChanged = { pullUpConnection = it },
                            onUpdate = {
                                updatingFromEnd = true
                                onUpdate()
                            },
                        ) {
                            PostList(
                                uiState = uiState,
                                // 区切り線を出すことがあるのは、板のスレッドだけである。
                                hasSeparator = canUpdate,
                                bottomInset = bottomInset,
                                onPositionShown = onPositionShown,
                                onSavePosition = onSavePosition,
                            )
                        }
                    }
                }
            }
        }
    }
}

// 引っ張る操作の入れ物。更新できないとき (端末の dat) は、入れ物を作らず、そのまま出す。
// [isUpdating] は、上の印を更新中にするかどうかである。末尾で始めた更新の間は false にし、[enabled] を false にして引っ張りを受けない。
@Composable
private fun UpdateBox(
    canUpdate: Boolean,
    isUpdating: Boolean,
    onUpdate: () -> Unit,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (canUpdate) {
        PullToRefreshBox(
            isRefreshing = isUpdating,
            onRefresh = onUpdate,
            modifier = Modifier.fillMaxSize(),
            enabled = enabled,
            content = { content() },
        )
    } else {
        content()
    }
}

// 一覧の末尾からさらに上へ引っ張る操作の入れ物。更新できないとき (端末の dat) は、入れ物を作らず、そのまま出す。
// [isUpdating] は更新の途中かどうか、[isRefreshing] は下の印を更新中にするかどうかである。
// 印は、先頭の操作の印を 180 度回して、下の中央に重ねる。
// [onConnectionChanged] には、操作の受け手を渡す。組み立てから外れるときは null を渡す。
@Composable
private fun PullUpBox(
    canUpdate: Boolean,
    isUpdating: Boolean,
    isRefreshing: Boolean,
    bottomInset: Dp,
    onConnectionChanged: (PullUpConnection?) -> Unit,
    onUpdate: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!canUpdate) {
        content()
        return
    }
    // 引いた量と印の位置は保存しない。画面が組み立てから外れたら、捨てる。
    val state = remember { PullToRefreshState() }
    val scope = rememberCoroutineScope()
    val currentIsUpdating by rememberUpdatedState(isUpdating)
    val currentOnUpdate by rememberUpdatedState(onUpdate)
    // 画面に触れているかどうか。組み立ての中では読まないので、変わっても組み直さない。
    var isPressed by remember { mutableStateOf(false) }
    val thresholdPx = with(LocalDensity.current) { PullToRefreshDefaults.PositionalThreshold.roundToPx().toFloat() }
    val connection =
        remember(thresholdPx, state, scope) {
            PullUpConnection(
                thresholdPx = thresholdPx,
                isUpdating = { currentIsUpdating },
                isPressed = { isPressed },
                onPulled = { fraction -> scope.launch { state.snapTo(fraction) } },
                onReleased = { scope.launch { state.animateToHidden() } },
                onUpdate = { currentOnUpdate() },
            )
        }
    DisposableEffect(connection, onConnectionChanged) {
        onConnectionChanged(connection)
        onDispose { onConnectionChanged(null) }
    }
    LaunchedEffect(connection, isUpdating, isRefreshing) {
        // 引っ張っている途中で更新が始まったときに、引いた量を残さない。
        if (isUpdating) connection.reset()
        if (isRefreshing) state.animateToThreshold() else state.animateToHidden()
    }
    // 子より先に (Initial) 見るだけで、消費しない。
    // 操作が取り消されたときは、Compose (ui 1.13.1) が、押していた指を離した形のイベントを作って届けるので、触れたままにはならない。
    val watchPress =
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    isPressed = event.changes.any { it.pressed }
                }
            }
        }
    Box(modifier = Modifier.fillMaxSize().then(watchPress).nestedScroll(connection)) {
        content()
        PullToRefreshDefaults.Indicator(
            state = state,
            isRefreshing = isRefreshing,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset).graphicsLayer { rotationZ = 180f },
        )
    }
}

@Composable
private fun OverflowMenu(
    isUpdateEnabled: Boolean,
    onUpdate: () -> Unit,
) {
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
                enabled = isUpdateEnabled,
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
    hasSeparator: Boolean,
    bottomInset: Dp,
    onPositionShown: (ReadingPosition) -> Unit,
    onSavePosition: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val heading = headingText(uiState.heading)
    // 切り替えたレスの番号は、LazyColumn の外に持つ。理由は ReadablePostItem のコメントを見る。
    var toggledNumbers by rememberSaveable(stateSaver = toggledPostsSaver) { mutableStateOf(emptySet<Int>()) }
    // 区切り線の分の余白は、線の有無によらず、どのレスの項目の上にも同じ高さで取る。線が変わっても、項目の数と高さを変えないためである。
    // 詳細は `.claude/rules/architecture-details.md` の「スレッドの読んだ位置」の節にある。
    val density = LocalDensity.current
    val labelHeight = if (hasSeparator) unreadLabelHeight() else 0.dp
    val separatorSpace = separatorSpace(hasSeparator = hasSeparator, labelHeight = labelHeight)
    // 開いたときの位置は、一覧の状態の初期値にする。出したあとで動かさないためと、回転などで保存した状態があるときに戻し直さないためである。
    val start =
        listStart(
            posts = uiState.posts,
            initialPosition = uiState.initialPosition,
            unreadFrom = uiState.unreadFrom,
            gap = with(density) { separatorSpace.roundToPx() },
        )
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = start.index, initialFirstVisibleItemScrollOffset = start.offset)
    ShownPositionEffect(
        listState = listState,
        posts = uiState.posts,
        bottomInsetPx = with(density) { bottomInset.roundToPx() },
        onPositionShown = onPositionShown,
        onSavePosition = onSavePosition,
    )
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomInset + 16.dp),
    ) {
        item {
            Text(
                text = heading,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(16.dp),
            )
        }
        items(uiState.posts, key = { it.number }) { post ->
            Column {
                UnreadSeparator(shown = post.number == uiState.unreadFrom, height = separatorSpace)
                PostItem(
                    post = post,
                    toggled = post.number in toggledNumbers,
                    onToggle = { toggledNumbers = toggleNumber(toggledNumbers, post.number) },
                )
            }
        }
    }
}

// 画面に出ている位置を伝え、スクロールが止まっているときは保存を頼む。スクロールの 1 コマごとには保存しない。
// 位置は、項目の配置が変わるたびに計算し、変わったときだけ伝える。
@Composable
private fun ShownPositionEffect(
    listState: LazyListState,
    posts: List<Post>,
    bottomInsetPx: Int,
    onPositionShown: (ReadingPosition) -> Unit,
    onSavePosition: () -> Unit,
) {
    val currentOnPositionShown by rememberUpdatedState(onPositionShown)
    val currentOnSavePosition by rememberUpdatedState(onSavePosition)
    LaunchedEffect(listState, posts, bottomInsetPx) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val shown =
                shownPosition(
                    items = layoutInfo.visibleItemsInfo.map { ListItemBounds(index = it.index, offset = it.offset, size = it.size) },
                    posts = posts,
                    bottomLimit = layoutInfo.viewportEndOffset - bottomInsetPx,
                )
            listState.isScrollInProgress to shown
        }.collect { (scrolling, shown) ->
            if (shown != null) {
                currentOnPositionShown(shown)
                if (!scrolling) currentOnSavePosition()
            }
        }
    }
}

// 区切り線の文字を 1 行に並べた高さを返す。開いたときの位置の計算にも使うので、最初の組み立てで測る。
// `lineHeight` は使わない。確かめた版 (Compose BOM 2026.12.00、Android 17 のエミュレータ、密度 160) では、
// 文字の大きさ 2.0 倍のとき、この文字を並べた高さは 36px で、`labelMedium` の `lineHeight` (28px) より大きかった。
@Composable
private fun unreadLabelHeight(): Dp {
    val result =
        rememberTextMeasurer().measure(
            text = stringResource(R.string.thread_unread_from),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
    return with(LocalDensity.current) { result.size.height.toDp() }
}

// レスの項目の上の、高さ [height] の余白。[shown] のときは、ここに区切り線を出す。
@Composable
private fun UnreadSeparator(
    shown: Boolean,
    height: Dp,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(height).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (shown) {
            val color = MaterialTheme.colorScheme.primary
            HorizontalDivider(modifier = Modifier.weight(1f), color = color)
            Text(
                text = stringResource(R.string.thread_unread_from),
                style = MaterialTheme.typography.labelMedium,
                color = color,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            HorizontalDivider(modifier = Modifier.weight(1f), color = color)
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
    toggled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (post) {
        is Post.Readable -> {
            ReadablePostItem(post, toggled, onToggle, modifier)
        }

        is Post.Unreadable -> {
            Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text(text = stringResource(R.string.thread_unreadable_post, post.number))
            }
        }
    }
}

// AA の見せ方にするかは、本文からの自動の見分けを、長押しの切り替えが反転して決める。
// 切り替えは、ビジネスロジックが読み書きしない UI 要素の状態なので、ViewModel には上げず、Composable に持つ。
// 切り替えたかは、項目の中の rememberSaveable ではなく、PostList が LazyColumn の外に持つ。
// 確かめた版 (Compose foundation 1.13.1、Android 17 のエミュレータ) では、切り替えを項目の中の rememberSaveable に持つと、
// 切り替えたレスが画面の外にある間は、回転、ホームで裏に回す、プロセスの作り直しのどれでも、切り替えが消えた。
// 画面の外にスクロールして戻しただけのときと、切り替えたレスが画面に出ているときは、消えなかった。
// foundation のクラスの逆アセンブルでは、LazyColumn の保存の処理が、画面の外に出た項目のキーの状態を消す呼び出しを持っていた。
// これが消えた原因かは、確かめていない (推測)。
// 長押しは、レスの全体 (見出しの行と左右の余白を含む) で受ける。
// 読み上げで、見出しと本文が別々の項目にならないように、子をまとめる (mergeDescendants)。
@Composable
private fun ReadablePostItem(
    post: Post.Readable,
    toggled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val detectedAsAa = remember(post.body) { isAaPost(post.body) }
    val asAa = showAsAa(detectedAsAa = detectedAsAa, toggled = toggled)
    val haptic = LocalHapticFeedback.current
    val toggle by rememberUpdatedState {
        onToggle()
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    val longClickLabel = stringResource(if (asAa) R.string.thread_post_show_as_prose else R.string.thread_post_show_as_aa)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .pointerInput(Unit) { detectTapGestures(onLongPress = { toggle() }) }
                .semantics(mergeDescendants = true) {
                    onLongClick(label = longClickLabel) {
                        toggle()
                        true
                    }
                }.padding(horizontal = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.thread_post_header, post.number, post.name, post.dateAndId),
            style = MaterialTheme.typography.labelMedium,
        )
        if (asAa) {
            AaBody(body = post.body)
        } else {
            Text(text = post.body)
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
            onPositionShown = {},
            onSavePosition = {},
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
private fun ThreadContentUnreadPreview() {
    PreviewContent(ThreadUiState.Success(heading = ThreadHeading.Title("Sample thread"), posts = previewPosts, unreadFrom = 2))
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
