# 画面の設計の根拠

`.claude/rules/architecture-ui.md` の「画面の設計」の節の決まりの根拠と、確かめた記録です。

## UI 要素の状態の置き場所

対象の決まりは、UI 要素の状態は Composable に置き、ViewModel のビジネスロジックが読み書きするものだけを ViewModel に上げることです (`LazyListState` は Composable に置いたままにします)。

- State holders and UI state (https://developer.android.com/topic/architecture/ui-layer/stateholders): 公式の state holder のページが、UI 要素の状態を Composable や普通のクラスの state holder に持たせるものとし、UI のロジックを UI の中に直接書くことも認めているためです。
- Compose の状態のホイスティング (https://developer.android.com/develop/ui/compose/state-hoisting): 公式の state hoisting のページは、ビジネスロジックが読み書きする UI 要素の状態を、画面の state holder に上げてよいとしています。本プロジェクトでは、ビジネスロジックが読み書きする UI 要素の状態を上げる決まりにします。
- 同じページ: 公式の state hoisting のページは、`LazyListState` を、当てる UI のロジックに要る高さまで上げるとし ("`LazyListState` is hoisted as high as required for the UI logic that has to be applied.")、例でも Composable に置いています。計算した値だけを ViewModel に渡す形は、このページには書かれていないので、本プロジェクトの決まりです。

## UI state の公開の形

対象の決まりは、データ層の `Flow` を含む UI state は `stateIn` と `WhileSubscribed(5_000)` で公開し、データ層の `Flow` がないときは `MutableStateFlow` を読み取り専用で公開してよいこと、ViewModel の `init` とコンストラクタで非同期の処理を始めないこと、画面を開いたときに 1 回だけ行う読み込みは、`stateIn` の上流が集め始められたときに、始めた印を付けて `viewModelScope.launch` で始めること (そのような ViewModel は、データ層の `Flow` がなくても `stateIn` にすること) です。

- Architecture recommendations (https://developer.android.com/topic/architecture/recommendations): 公式の Architecture recommendations のページが、データが階層のほかの層からのストリームで来るなら、`WhileSubscribed(5000)` の方針の `stateIn` で `uiState` を作る ("Create the `uiState` using the `stateIn` operator with the `WhileSubscribed(5000)` policy if the data comes as a stream of data from other layers of the hierarchy.") とし、データ層からのストリームがない単純なときは、`MutableStateFlow` を不変の `StateFlow` として公開してよい ("For simpler cases with no streams of data coming from the data layer, it's acceptable to use a `MutableStateFlow` exposed as an immutable `StateFlow`.") としているためです。5000 ミリ秒の理由は、このページに書かれていません。
- `ThreadListViewModel` のような、中の状態 (`MutableStateFlow`) とデータ層の `Flow` を `combine` でまとめる形は、公式のページ (UI layer、State holders and UI state、Architecture recommendations、Flow のテスト、StateFlow と SharedFlow のページ) には見つかりませんでした。
- State production (https://developer.android.com/topic/architecture/ui-layer/state-production): 公式の State production のページは、「State production pipeline initialization」の見出しの下で、`ViewModel` の `init` やコンストラクタで非同期の処理を始めないよう警告しています ("Don't launch asynchronous operations in the `init` block or constructor of a `ViewModel`. You must avoid launching asynchronous operations as side effects of creating an object because the asynchronous code can read from or write to the object before it is fully initialized.")。
- 同じページの同じ見出しの下: できるときは、出力を受け取る側が来るまで待つ形で遅らせて始めることを勧めています ("When possible, initialize the state production pipeline lazily to conserve system resources. Practically, this often means waiting until there is a consumer of the output. `Flow` APIs allow for this with the `started` argument in the `stateIn` method. In the cases where this is inapplicable, define an idempotent `initialize` function to explicitly start the state production pipeline as shown in the following snippet:")。
- 始めた印を付けて `viewModelScope` で起こし、`stateIn` の上流から始める形は、State production のページと Architecture recommendations のページにそのままの例はなく、本プロジェクトの決まりです。

## 画面の切り替え

対象の決まりは、ビジネスロジックが要らない画面の切り替えはラムダで呼び出し元に知らせ、要る切り替えは UI state を見て `LaunchedEffect` の中で行い、戻ってきたときにまた切り替わらないようにすることです。

- UI events (https://developer.android.com/topic/architecture/ui-layer/events): 公式の UI events のページが、画面の切り替えを UI が扱うもの (UI behavior logic) とし、呼び出し元の Composable にラムダで知らせる例を示しているためです。
- 同じページ: 公式の UI events のページの例も、切り替えの呼び出しを `LaunchedEffect` の中で行い、呼び出し元のラムダを `rememberUpdatedState` で持つ形です。
- 同じページ: 公式のページは、元の画面がバックスタックに残るときは、切り替えるかどうかを示す追加の状態を UI に持つとしています (画面の切り替えのロジックは UI の関心ごとであるため)。例では、操作を受けたときに `rememberSaveable` のフラグを true にし、フラグが true の間だけ UI state を見て切り替え、切り替える直前にフラグを false に戻しています。

## 受けてはいけない操作を ViewModel で断る

対象の決まりは、今の状態で受けてはいけない操作を、ViewModel が自分で断ることです。

公式の State production のページの `initialize` の例は、2 回目の呼び出しを先頭で断っています。公式の Room の codelab は、保存ボタンの `enabled` と、ViewModel の `saveItem()` の中の確かめの両方で、入力を確かめています。無効な操作を ViewModel で断るべきだとする公式の文は、UI layer の下のページや Architecture recommendations などを調べた範囲 (語句の検索を含みます) では見つかりませんでした。architecture-samples の `TasksViewModel.refresh()` は、更新中の 2 回目の更新を断っていません。すべての操作に、ViewModel で断る決まりを当てるのは、本プロジェクトの決めごとです。
