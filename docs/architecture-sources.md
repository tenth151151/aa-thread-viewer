# 出典

Android の設計の決まり (`.claude/rules/architecture.md`、`architecture-ui.md`、`architecture-data.md`、`architecture-test.md`) の根拠にした資料の一覧です。

- Guide to app architecture (図の矢印は依存を表し、domain 層はデータ層に依存すること): https://developer.android.com/topic/architecture
- Architecture recommendations (ViewModel が操作の suspend 関数を `viewModelScope` で呼ぶこと): https://developer.android.com/topic/architecture/recommendations
- UI layer: https://developer.android.com/topic/architecture/ui-layer
- UI events: https://developer.android.com/topic/architecture/ui-layer/events
- State holders and UI state: https://developer.android.com/topic/architecture/ui-layer/stateholders
- State production (`initialize` の例が 2 回目の呼び出しを先頭で断ること、`init` やコンストラクタで非同期の処理を始めないという警告、出力を受け取る側が来るまで待って始める勧め、5 秒以上かかる要求に `viewModelScope` を使わない勧め、利用者の操作による削除を `viewModelScope` で呼ぶ例): https://developer.android.com/topic/architecture/ui-layer/state-production
- Room でのデータの保存の codelab (保存ボタンの `enabled` と ViewModel の `saveItem()` の両方で入力を確かめること): https://developer.android.com/codelabs/basic-android-kotlin-compose-persisting-data-room
- Data layer (処理をするクラスが main-safe にすること、Room の suspend のメソッドが main-safe な API の例であること、操作の種類ごとの寿命): https://developer.android.com/topic/architecture/data-layer
- Background tasks overview (アプリが裏にある間は続けなくてよい処理には、非同期の処理を使うこと): https://developer.android.com/develop/background-work/background-tasks
- Task scheduling (画面を離れても、アプリが終了しても、確実に実行する必要がある処理に WorkManager を使うこと。例にサーバーとの定期的な同期): https://developer.android.com/develop/background-work/background-tasks/persistent
- Domain layer: https://developer.android.com/topic/architecture/domain-layer
- Test doubles: https://developer.android.com/training/testing/fundamentals/test-doubles
- Lifecycle のリリースノート: https://developer.android.com/jetpack/androidx/releases/lifecycle
- androidx.hilt のリリースノート (`hiltViewModel` を新しい artifact とパッケージに移したこと): https://developer.android.com/jetpack/androidx/releases/hilt
- androidx.hilt.navigation.compose の `hiltViewModel` のリファレンス (非推奨の表示): https://developer.android.com/reference/kotlin/androidx/hilt/navigation/compose/hiltViewModel.composable
- Hilt と Jetpack (ViewModel の注入と、WorkManager への注入): https://developer.android.com/training/dependency-injection/hilt-jetpack
- ViewModel と `SavedStateHandle` (状態の保存とテスト): https://developer.android.com/topic/libraries/architecture/viewmodel/viewmodel-savedstate
- Compose の状態のホイスティング (ビジネスロジックが読み書きする UI 要素の状態を state holder に上げる): https://developer.android.com/develop/ui/compose/state-hoisting
- Hilt の基本 (@Provides、qualifier、@ApplicationContext): https://developer.android.com/training/dependency-injection/hilt-android
- Flow のテスト (`stateIn` と `backgroundScope`): https://developer.android.com/kotlin/flow/test
- Coroutines のベストプラクティス (ディスパッチャーの注入と main-safe、画面を離れても終える処理を外の scope で起こす例): https://developer.android.com/kotlin/coroutines/coroutines-best-practices
- コルーチンのテスト (`StandardTestDispatcher` と `advanceUntilIdle`): https://developer.android.com/kotlin/coroutines/test
- kotlinx.coroutines の `Mutex.lock` (待つ側を先入れ先出しで再開すること): https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines.sync/-mutex/lock.html
- Navigation 3 のはじめかた: https://developer.android.com/guide/navigation/navigation-3/get-started
- Now in Android の DispatchersModule (@Provides で Dispatchers.IO を返すモジュール): https://github.com/android/nowinandroid/blob/main/core/common/src/main/kotlin/com/google/samples/apps/nowinandroid/core/common/network/di/DispatchersModule.kt
- Now in Android の NiaDispatchers (enum を引数に取る @Dispatcher の qualifier): https://github.com/android/nowinandroid/blob/main/core/common/src/main/kotlin/com/google/samples/apps/nowinandroid/core/common/network/NiaDispatchers.kt
- Navigation 3 のレシピ (画面ごとの ViewModel のスコープと、assisted injection と creationCallback で画面のキーを ViewModel に渡す書き方): https://developer.android.com/guide/navigation/navigation-3/recipes/passingarguments
- Dagger 2.60 のリリースノート: https://github.com/google/dagger/releases/tag/dagger-2.60
- Gradle の依存関係の constraints (既定では「この版以上」を表すこと。推移的に入らなければ何もしないこと): https://docs.gradle.org/9.9.3/userguide/dependency_constraints.html
- Room のページ (データベースのインスタンスはアプリで 1 つ): https://developer.android.com/training/data-storage/room
- Room のテストのページ: https://developer.android.com/training/data-storage/room/testing-db
- Room 3 のリリースノート: https://developer.android.com/jetpack/androidx/releases/room3
- KMP の SQLite のページ (`BundledSQLiteDriver`): https://developer.android.com/kotlin/multiplatform/sqlite
- Room 3 の `RoomDatabase.Builder` のリファレンス (`setQueryCoroutineContext` に渡したコンテキストで非同期の問い合わせを動かすこと): https://developer.android.com/reference/kotlin/androidx/room3/RoomDatabase.Builder
- Kotlin 2.2.0 の新機能 (`-Xwarning-level`): https://kotlinlang.org/docs/whatsnew22.html
- Kotlin 2.1.0 の新機能 (extra checks): https://kotlinlang.org/docs/whatsnew21.html
- KSP の概要: https://kotlinlang.org/docs/ksp-overview.html
- lint の設定 (`lint.xml`): https://developer.android.com/studio/write/lint
- OkHttp 5.5.1 の `OkHttpClient` (共有): https://github.com/square/okhttp/blob/parent-5.5.1/okhttp/src/commonJvmAndroid/kotlin/okhttp3/OkHttpClient.kt
- Material の Snackbar (material-components-android の docs): https://github.com/material-components/material-components-android/blob/master/docs/components/Snackbar.md
- Kotlin の例外 (`check()` の失敗はコードの誤りを示すこと): https://kotlinlang.org/docs/exceptions.html
- Kotlin のコルーチンの例外 (`CoroutineExceptionHandler` では回復できないこと): https://kotlinlang.org/docs/exception-handling.html
- Android の Flow (`catch` と、外部のライブラリの producer の例外): https://developer.android.com/kotlin/flow
- architecture-samples の `TasksViewModel` (一覧の Flow の例外の扱いと、`refresh()` が更新中の 2 回目の更新を断っていないこと): https://github.com/android/architecture-samples/blob/main/app/src/main/java/com/example/android/architecture/blueprints/todoapp/tasks/TasksViewModel.kt
- architecture-samples の `data` のパッケージ (Repository と外に見せる型を `data/` に、データ源を `data/source/local` と `data/source/network` に置く分け方): https://github.com/android/architecture-samples/tree/main/app/src/main/java/com/example/android/architecture/blueprints/todoapp/data
- Now in Android の `OfflineFirstTopicsRepository.kt` (DAO の呼び出しでスレッドを切り替えないこと): https://github.com/android/nowinandroid/blob/main/core/data/src/main/kotlin/com/google/samples/apps/nowinandroid/core/data/repository/OfflineFirstTopicsRepository.kt
- architecture-samples の `TaskDetailViewModel.kt` (`deleteTask` を `viewModelScope` から呼ぶこと): https://github.com/android/architecture-samples/blob/main/app/src/main/java/com/example/android/architecture/blueprints/todoapp/taskdetail/TaskDetailViewModel.kt
- Now in Android の `BookmarksViewModel.kt` (ブックマークを外す操作を `viewModelScope` から呼ぶこと): https://github.com/android/nowinandroid/blob/main/feature/bookmarks/impl/src/main/kotlin/com/google/samples/apps/nowinandroid/feature/bookmarks/impl/BookmarksViewModel.kt
- architecture-samples の `DefaultTaskRepository.kt` (DAO の呼び出しのスレッドの切り替えが、関数ごとに違うこと、`deleteTask` が suspend の関数で、application の scope はネットワークへの送信に使うこと): https://github.com/android/architecture-samples/blob/main/app/src/main/java/com/example/android/architecture/blueprints/todoapp/data/DefaultTaskRepository.kt
- Now in Android の `SyncUtilities.kt` (`suspendRunCatching`): https://github.com/android/nowinandroid/blob/main/core/data/src/main/kotlin/com/google/samples/apps/nowinandroid/core/data/SyncUtilities.kt
- ログに機密の情報を出すことのリスク (debug でないビルドでは logcat への出力を無害化すること): https://developer.android.com/privacy-and-security/risks/log-info-disclosure
- `android.util.Log` のリファレンス: https://developer.android.com/reference/android/util/Log
- square/logcat の README (入れ方と、ラムダを評価する条件): https://github.com/square/logcat
- ログのレベルの指針 (ERROR、WARN、INFO は残り、DEBUG は実行時に取り除かれること): https://source.android.com/docs/core/tests/debug/understanding-logging
- Compose の Snackbar (数秒で消えること): https://developer.android.com/develop/ui/compose/components/snackbar
- ローカル単体テスト (Android のクラスのメソッドが例外を投げること): https://developer.android.com/training/testing/local-tests
- kotlinx.coroutines の Flow の `catch` 演算子 (下流の例外を受けないこと): https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines.flow/catch.html

Material Design の資料は、m3.material.io を web-fetch で読もうとすると、本文が取れずタイトルだけでした (3 回試しました)。material-components-android の `docs/components/` の Snackbar のページ (Markdown) は、本文が読めました。

Claude Code の WebFetch は、`bin/block-m3-web-fetch.sh` のフックが、m3.material.io を読む前に止め、代わりの資料を伝えます。効くのは Claude Code の WebFetch だけで、`curl` などには効きません。`jq` がないときは止めません。Claude Code 2.1.358 で、使い捨てのディレクトリで `claude -p` を各 1 回実行し、サブエージェント (`web-fetch`) の WebFetch でも、m3.material.io は止まって理由が返り、example.com は止まりませんでした。

material-components-android の `docs/components/` のファイル名は、コンポーネント名と違うことがあります。`BadgeDrawable.md` (見出しは Badges)、`List.md` (見出しは Lists)、`Snackbar.md` があります。`BadgeDrawable.md` は、raw.githubusercontent.com の URL を web-fetch で読めました (1 回)。`List.md` は、raw.githubusercontent.com から `curl` で取れることだけを確かめました。`List.md` を web-fetch で読めるかは、確かめていません。ほかのコンポーネントのページは確かめていません。

Hilt、KSP、androidx.hilt、Room の版と、ビルドの結果は、このリポジトリで確かめたものです (`.claude/rules/build-upgrades.md` の「Hilt の注意」と「Room の注意」の節)。公式のページに書いてあることではありません。
