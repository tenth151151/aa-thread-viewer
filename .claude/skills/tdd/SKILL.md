---
name: tdd
description: このプロジェクトで TDD の 1 サイクル (赤、緑、リファクタリング) を回す手順。機能追加やバグ修正で Kotlin のコードを書くとき、またはユーザーが「TDD で」「テストから」と言ったときに使う。ドキュメント、設定ファイル、環境構築だけの変更では使わない。
---

# TDD の 1 サイクルを回す

原則と役割分担は `.claude/rules/tdd.md` に従います。このスキルは、その原則をこのプロジェクトで実行するためのコマンドと確認方法をまとめたものです。ルールの例外に当たる変更 (ドキュメント、設定ファイルなど) は、ルールに従い、このスキルを使いません。

## 前提

- モジュールは `:app` の 1 つです。パッケージは `io.github.tenth151151.aathreadviewer` の下に置きます。
- 本体は `app/src/main/kotlin/<パッケージのパス>/`、テストは `app/src/test/kotlin/<パッケージのパス>/` に置きます。テストのファイル名は `<対象>Test.kt` とします。
- テストは JUnit 4 のローカル単体テストです。テストの自動実行ではエミュレータを使わない前提なので、計装テスト (`androidTest`) は使わず、ロジックは JVM で試せる単体テストに寄せます。エミュレータでの確認は、テストには含めず、`/emulator-check` で手で行います。
- テスト名は、振る舞いが分かる日本語の文 (バッククォート囲み) にします。

## 実行コマンド

```bash
# すべての単体テストを実行する。
./gradlew :app:testDebugUnitTest --rerun

# 特定のテストに絞る。クラス名、メソッド名のどちらにも、ワイルドカードを使える。
./gradlew :app:testDebugUnitTest --rerun --tests '*DatParserTest'
./gradlew :app:testDebugUnitTest --rerun --tests '*DatParserTest.*2行目*'

# コンパイルだけを確認する (テスト)。
./gradlew :app:compileDebugUnitTestKotlin
```

- 入力が変わっていないと、タスクが `UP-TO-DATE` になり、テストが実際には走りません。結果を確認するときは、必ず `--rerun` を付けます。
- `--tests` の条件に合うテストが 1 つもないと、`No tests found for given includes` で失敗します。絞り込みの指定が誤っているので、指定を直します。
- 結果は `app/build/test-results/testDebugUnitTest/*.xml` に出ます。先頭の `<testsuite>` 行の `tests`、`failures`、`errors` で、実行数と失敗数を確認します。
- `--tests` で絞って実行した後は、結果の XML も絞った分だけになります。最終確認は、全件 (`--tests` なし、`--rerun` 付き) で行います。

```bash
grep -o 'tests="[0-9]*" skipped="[0-9]*" failures="[0-9]*" errors="[0-9]*"' app/build/test-results/testDebugUnitTest/*.xml
```

## 始める前に

1. 今回のサイクルで扱う振る舞いを 1 つに決めます。複数ある場合は、サイクルを分けます。
2. 扱わないこと (後のサイクルに回すこと) を書き出します。例: 「不正な行の扱いは次のサイクル」。
3. 既存のテストと本体を読み、命名や書き方を合わせます。

## 赤

### テストを書く

1. 期待する振る舞いを表すテストを書きます。新しい型や関数を作る場合、本体はまだ作りません。
2. 期待値は、振る舞いがテストから分かる値にします。たとえば、加工しない振る舞いなら、本文の前後の空白を残した値を使います。

### 新しい型や関数を作る場合 (2 段階とも必須)

1. 1 段階目: コンパイルエラーを確認します。
   1. `./gradlew :app:compileDebugUnitTestKotlin` を実行し、未定義の型や関数が原因のコンパイルエラーになることを確認します。
2. 2 段階目: 誤った値を返す本体で、期待値の不一致を確認します。
   1. コンパイルが通る最小限の本体を作り、わざと誤った値を返すようにします。
   2. `./gradlew :app:testDebugUnitTest --rerun --tests '<テスト>'` を実行し、期待値と実際の値の不一致 (`AssertionError` や `ComparisonFailure`) で失敗することを確認します。

### 警告によるコンパイルエラー

Kotlin のコンパイラの警告は、`check` だけでなく、テストの実行 (`:app:testDebugUnitTest`) とコンパイル (`:app:compileDebugUnitTestKotlin`) でもエラーになります。赤で確かめる失敗は、未定義の型や関数のコンパイルエラー (1 段階目) か、期待値の不一致 (2 段階目) です。`warnings found and -Werror specified` による失敗は、意図した失敗ではありません。アサーションの前にコンパイルが止まるためです。

- 警告の原因 (使っていない変数など) を、テストや最小限の本体から取り除きます。そのあとで、赤の確認をやり直します。
- 設定を緩めることや、`@Suppress(...)` などで警告を消すことは、`.claude/rules/tdd.md` の決まりのとおり、行いません。
- 原因を取り除けないときや、警告を抑える必要があると思ったときも、同じ決まりのとおり、作業を止めて相談します。

### 既存の本体を変える場合

バグ修正や、既存の関数への振る舞いの追加などが当たります。コンパイルエラーにならないので、1 段階目は行いません。テストを書いて `./gradlew :app:testDebugUnitTest --rerun --tests '<テスト>'` を実行し、期待値の不一致で失敗することを確認します。

### 共通の注意

- `TODO()` の例外で失敗させません。意図した失敗ではなく、テストが正しく書けているか分からないためです。
- 実装の前にテストが通ってしまった場合や、期待と違う理由で失敗する場合の扱いは、`.claude/rules/tdd.md` の「サイクル」の節の手順 2 に従います。

## 緑

1. テストを通すための最小限の実装を書きます。先回りして機能を足しません。
2. `./gradlew :app:testDebugUnitTest --rerun` (`--tests` なし) で全テストを実行し、すべて通ることを確認します。結果の XML で、`tests` が期待どおりで、`failures` と `errors` が 0 であることも見ます。

## リファクタリング

1. テストが通ったまま、重複や分かりにくさを整えます。
2. 整えるたびに `./gradlew :app:testDebugUnitTest --rerun` (`--tests` なし) を実行します。
3. 整える対象は、今回のサイクルで書いたコードに限ります。

## ViewModel のテスト

- ViewModel は Repository の interface に依存させ、テストでは `app/src/test/kotlin/` の `FakeXxxRepository` をコンストラクタに渡します。モックのライブラリは使いません。
- ViewModel は `viewModelScope` で動きます。`@Before` で `Dispatchers.setMain(StandardTestDispatcher())` を呼び、`@After` で `Dispatchers.resetMain()` を呼んで、Main ディスパッチャーを差し替えます。`runTest` にも同じディスパッチャーを渡し、スケジューラーをそろえます。
- 読み込み中の状態を確かめるには、Fake が `CompletableDeferred` を待つようにします。読み込み中であることを確かめてから、`CompletableDeferred` を完了し、`advanceUntilIdle()` を呼んで、最後の状態を確かめます。
- `stateIn(…, SharingStarted.WhileSubscribed(…), …)` で作った `StateFlow` は、集める側がいないと、`value` が初期値のままになります。テストで `value` を検証するときは、`backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.xxx.collect {} }` のように、空の collector を用意します。`MutableStateFlow` を直接更新して公開する ViewModel では、要りません。

## ディスパッチャーを受け取るクラスのテスト

ディスパッチャーをコンストラクタで受け取るクラス (決まりは `.claude/rules/architecture-data.md` の「スレッドの切り替え」の節) は、渡したディスパッチャーで処理が動くことを、仕事を溜めるだけで手で動かすまで実行しないディスパッチャーで確かめます。`ManualDispatcher` は、`app/src/test/kotlin/io/github/tenth151151/aathreadviewer/data/ManualDispatcher.kt` の、パッケージ `data` の public のクラスです。ほかのパッケージのテストで使うときは、import します。例は、`DefaultThreadRepositoryTest` の「データ源を読む前に渡されたディスパッチャーへ切り替える」のテストと、`OkHttpSourceTest`、`FileBoardFileStoreTest`、`DefaultBoardRepositoryTest` の、渡されたディスパッチャーへ切り替えるテストです。

1. `ManualDispatcher` を渡したクラスを作ります。
2. `async` で、対象の関数を呼びます。
3. `advanceUntilIdle()` を呼びます。
4. `try` の中で、結果がまだ出ていないことと、処理が始まっていないことを確かめます。
5. `finally` で `runAll()` を呼び、溜まった仕事を流します。確かめが失敗したときも流すためです。流さないと、`runTest` のタイムアウトまで待って失敗し、本当の失敗 (確かめの失敗) が隠れます。
6. もう一度 `advanceUntilIdle()` を呼び、結果を確かめます。

`StandardTestDispatcher(testScheduler)` を渡す形は、この確認には使いません。コルーチンのテストのページは、`advanceUntilIdle` を「スケジューラーのキューに何も残らなくなるまで、ほかのコルーチンを実行する」ものとし、テスト用のディスパッチャーは同じスケジューラーを共有するべきとしています。そのため、`runTest` と同じスケジューラーの `StandardTestDispatcher` を渡すと、`advanceUntilIdle()` が呼び出し側と渡したディスパッチャーの両方を進め、渡したディスパッチャーを使わなくても通るテストになってしまいます。通常のテストで、処理の結果だけを確かめるときは、`StandardTestDispatcher(testScheduler)` を渡してかまいません (今の `DefaultThreadRepositoryTest` の `repository` の関数)。

## 報告に含めること

worker は、次のことを報告します。

- 今回扱った振る舞いと、扱わなかったこと。
- 赤の 1 段階目 (新しい型や関数を作った場合): 実行したコマンドと、コンパイルエラーの抜粋。
- 赤の 2 段階目 (新しい型や関数を作った場合): 実行したコマンドと、期待値の不一致で失敗した抜粋。
- 既存の本体を変えた場合の赤: 実行したコマンドと、期待値の不一致で失敗した抜粋。
- 緑: 実行したコマンドと、`BUILD SUCCESSFUL` および XML の `tests` と `failures` の値。
- リファクタリングをしたときは、その内容と実行結果。
- コミットの前: `bash bin/check-fullwidth-parens.sh` と `bash bin/check-windows-script-encoding.sh` と `bash bin/check-skill-arg-placeholders.sh` と `bash bin/check-section-refs.sh` と `bash bin/check-direct-logging.sh` と `./gradlew check assembleDebug koverLog koverXmlReport koverHtmlReport --continue` の実行結果 (`BUILD SUCCESSFUL` か、失敗の抜粋)。
- 実行できなかった確認があるときは、そう明記します。

## reviewer の確認手順

reviewer は読み取り専用で、実物のファイルを変えません。

1. テストが先に書かれたことは、worker の報告にある赤の各段階のコマンドと出力で確かめます。テストと実装は 1 コミットにまとめるので、履歴からは順序が分かりません。
2. テストが誤った実装を検出できることを確認するため、赤を再現します。再現しても、テストが先に書かれたことの証明にはなりません。
   1. スクラッチパッドにリポジトリをコピーします (`build/` や `.gradle/` は除いてかまいません)。
   2. コピーの側で、本体を誤った値を返す形に置き換えます。
   3. コピーの側で `./gradlew :app:testDebugUnitTest --rerun --tests '<テスト>'` を実行し、期待値の不一致で失敗することを確認します。
3. 実物のリポジトリで `./gradlew :app:testDebugUnitTest --rerun` を実行し、すべて通ることを確認します。
4. テストが振る舞いを正しく表しているかを確認します。次の点を見ます。
   - 期待値が、振る舞いを区別できる値になっているか。
   - 扱わないと決めたことまでテストしていないか。
   - テストが弱められたり、スキップされたりしていないか。

## コミットの前に

作業の最後 (コミットや PR の前) に、CI と同じ確認として次を実行します。

```bash
bash bin/check-fullwidth-parens.sh
bash bin/check-windows-script-encoding.sh
bash bin/check-skill-arg-placeholders.sh
bash bin/check-section-refs.sh
bash bin/check-direct-logging.sh
./gradlew check assembleDebug koverLog koverXmlReport koverHtmlReport --continue
```

- `bin/check-fullwidth-parens.sh` は、全角の丸括弧 (U+FF08、U+FF09) が残っていないかを調べます。見つかったときは、`.claude/rules/writing-style.md` に従って半角に直します。
- `bin/check-windows-script-encoding.sh` は、`.ps1` が BOM 付きの UTF-8 で、`.bat` が ASCII だけかを調べます。決まりに反するファイルが見つかったときは、README の決まりのとおりに直す必要があります。保存し直すと挙動が変わるので、worker は自分で直さず、supervisor に伝えます。直してよいかは supervisor が決めます。
- `bin/check-skill-arg-placeholders.sh` は、`.claude/skills/` の `SKILL.md` に、ドルの記号に数字や `ARGUMENTS` が続く書き方がないかを調べます。スキルを引数つきで呼ぶと、その書き方は渡した引数の語に置き換わり、コマンドが壊れるためです。見つかったときの直し方は、位置の引数を使わず変数を読む形に、awk はフィールドの指定を使わない形にすることです (例は、`.claude/skills/emulator-check/SKILL.md` の `evidence_path` です)。ただし、直すとコマンドの動きが変わりうるので、worker は自分で直さず、supervisor に伝えます。直してよいかは supervisor が決めます。
- `bin/check-section-refs.sh` は、見出しや項目を名前で指す参照が、指す先にあるかを調べます。見つかったときは、`.claude/rules/writing-style.md` の「見出しと項目を指す書き方」の節に従って直します。
- `bin/check-direct-logging.sh` は、アプリのコードが、`android.util.Log`、`print`、`println`、`System.out`、`System.err`、`printStackTrace` でログを直接出していないかを調べます。見つかったときは、`.claude/rules/architecture.md` の「ログ」の節に従って直します。
- `check` には、単体テスト、Android Lint (警告もエラー。テストのコードと生成されたコードも調べます。`checkTestSources`、`checkGeneratedSources`)、`spotlessCheck`、Kover の基準値の検査 (`koverVerify`。行のカバレッジが 80% 未満なら失敗します) が含まれます。lint の警告で失敗したときも、`.claude/rules/tdd.md` の決まりのとおり、コードを直します。Kotlin のコンパイラの警告も、エラーになります (`allWarningsAsErrors` と `extraWarnings`。使っていない変数なども含みます)。この設定は、テストの実行とコンパイルでも効きます (「警告によるコンパイルエラー」の節を参照)。警告で失敗したときの扱いは、「警告によるコンパイルエラー」の節のとおりです。
- format の崩れで失敗したときは、`./gradlew spotlessApply` で直し、もう一度実行します。
- 緑とリファクタリングの途中は、`./gradlew :app:testDebugUnitTest --rerun` で確認します。

### カバレッジの確認

新しく書いたコードがテストを通っているかは、カバレッジのレポートで確認します。基準値は `check` で検査されるので (手元でも CI でも)、ここでは確認の手順だけを示します。次のコマンドは、赤緑の途中で手早く見るためのものです。コミットの前の確認は、「コミットの前に」の節のコマンドで行います。

```bash
./gradlew :app:koverPrintCoverage koverHtmlReport
```

1. `koverPrintCoverage` の出力 (`application line coverage: <割合>%`) で、行のカバレッジを見ます。この値は、`check` に入っている `koverVerify` が基準値と比べる値と同じです。どちらも、debug と release を合わせた全体のレポート (`koverGenerateArtifact`) から計算し、`app/build.gradle.kts` の `kover` の `filters` の除外を反映するためです (Kover 0.9.11 で確かめました)。
   - `app/build/reports/kover/` の `reportDebug.xml` と `htmlDebug/` は、debug だけのレポートです。判定に使う値ではないので、カバレッジの値を読み取りません。古いファイルが残っていることもあります。
   - `report.xml` と `html/` は全体のレポートですが、`koverXmlReport` や `koverHtmlReport` を実行した時点の内容です。最新の値は、`koverPrintCoverage` の出力で見ます。
2. `app/build/reports/kover/html/index.html` を開き、今回書いたクラスの通っていない行を探します。`koverHtmlReport` を実行した直後の内容かを確かめます。
3. 通っていない行が、今回扱う振る舞いの行なら、その振る舞いのテストが足りません。サイクルに戻ります。
4. `@Composable` の関数と、Activity と Application のクラスは、測る対象から外してあります。レポートに出なくても、問題ではありません。
5. 基準値 (80%) を下回ると `check` が失敗します。基準値と除外の扱いは、`.claude/rules/tdd.md` の決まりのとおりです。

## コミットの単位

1 サイクル (テストと実装) を 1 コミットにします。worker はコミットしません。コミットは、supervisor の指示で helper が行います。PR を作る前には、`/pre-pr-check` で確認してから、`/squash-commits` でブランチ内のコミットをまとめます。

- 1 サイクルで 1 コミットにすると、各コミットでテストが通る状態になります。
- テストが先だったことは、履歴ではなく worker の報告で確かめます。
