package io.github.tenth151151.aathreadviewer.fontlicense

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.tenth151151.aathreadviewer.R
import io.github.tenth151151.aathreadviewer.ui.theme.AAThreadViewerTheme

// 状態を持たず、データ層ともやり取りしないので、ViewModel は置かない。
// ライセンスの文は、同梱のリソースなので、Composable で読む。リソースがないとビルドできないため、読めなかったときの扱いはない。
@Composable
fun FontLicenseScreen(modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    val lines =
        remember(resources) {
            licenseLines(resources.openRawResource(R.raw.ipa_font_license_agreement_v1_0).use { it.readBytes().toString(Charsets.UTF_8) })
        }
    FontLicenseContent(lines = lines, modifier = modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FontLicenseContent(
    lines: List<String>,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            // 縦の余白を足す理由は、BoardListContent の TopAppBar のコメントと同じ。
            TopAppBar(title = { Text(text = stringResource(R.string.font_license_title), modifier = Modifier.padding(vertical = 8.dp)) })
        },
    ) { innerPadding ->
        // 下の余白は、最後の行がナビゲーションバーの裏まで描かれるよう、一覧の contentPadding に渡す。
        val layoutDirection = LocalLayoutDirection.current
        val bottomInset = innerPadding.calculateBottomPadding()
        SelectionContainer(
            modifier =
                Modifier.fillMaxSize().padding(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    top = innerPadding.calculateTopPadding(),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                ),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp + bottomInset),
            ) {
                item { SourceSection() }
                items(lines) { line ->
                    // 空行も、1 行の高さを持たせて残す。
                    Text(text = line.ifEmpty { " " }, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun SourceSection() {
    Column(
        modifier = Modifier.padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = stringResource(R.string.font_license_font_name))
        Text(text = stringResource(R.string.font_license_font_origin))
        Text(text = stringResource(R.string.font_license_license_name))
        Text(text = stringResource(R.string.font_license_distribution))
        Text(text = stringResource(R.string.font_license_source))
    }
}

@Preview(showBackground = true)
@Composable
private fun FontLicenseContentPreview() {
    AAThreadViewerTheme {
        FontLicenseContent(lines = listOf("Sample license line 1", "", "Sample license line 2"))
    }
}
