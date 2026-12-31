# 例外の扱い

`.claude/rules/architecture.md` の「例外の扱い」と「ログ」の節と、`.claude/rules/architecture-ui.md` の「ViewModel での例外の受け方」の節の根拠と、確かめた記録です。資料の URL は、`docs/architecture-sources.md` の「出典」の節にもあります。

## 公式の資料の向き

対象の決まりは、想定した失敗は具体的な型で捕まえ、それ以外の例外は処理の入口で `Exception` を受けることです。公式の資料の向きは、分かれています。

- Coroutines のベストプラクティスのページ: "Prefer catching specific exception types like `IOException` over generic types like `Exception` or `Throwable`."
- Kotlin の例外のページは、`check()` について "it indicates a logic error that needs to be addressed." としています。
- Kotlin のコルーチンの例外のページ: "You cannot recover from the exception in the `CoroutineExceptionHandler`."
- Android の Flow のページは、外部のライブラリの producer は "it can throw unexpected exceptions" とし、`catch` を使うとしています。
- architecture-samples の `TasksViewModel` は、一覧の Flow の例外を型を分けずに `catch` し、失敗の状態にします。Now in Android の `SyncUtilities.kt` の `suspendRunCatching` は、`CancellationException` を投げ直し、ほかの `Exception` をログに残して失敗の結果にします。
- 読んだ範囲の公式のページでは、コードの誤りの例外を捕まえるべきかを書いた文は見つかりませんでした。本プロジェクトは、想定した失敗では具体的な型を捕まえる推奨に合わせますが、処理の入口で `Exception` を広く受ける点は、この推奨と違います。

## Flow の catch 演算子

対象の決まりは、`launch` で Flow を集めるときは、集める処理の全体を囲むことです。

kotlinx.coroutines の Flow の `catch` 演算子 (https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines.flow/catch.html): "This operator is transparent to exceptions that occur in downstream flow"

## release ビルドで例外のメッセージが出ないこと

対象の決まりは、想定していない例外のメッセージを、release ビルドではログに書かないことです。

ログの資料 (https://developer.android.com/privacy-and-security/risks/log-info-disclosure): "Ensure all logging to `logcat` is sanitized in non-debug versions of your application."

Android 17 のエミュレータで、`isDebuggable = false` にしたビルド (R8 なし) の使い捨てのアプリに、使い捨てのコードからメッセージ付きの例外を投げさせると、ログには例外の型の名前とスタックトレースが出て、例外のメッセージは出ませんでした (1 回)。R8 を有効にしたビルドでは確かめていません。

## Log.e と UnknownHostException

対象の決まりは、想定していない例外をスタックトレースごとログに残すことで、ここはその罠の記録です。

`android.util.Log` のリファレンス (https://developer.android.com/reference/android/util/Log): "if any of the throwables in the cause chain is an `UnknownHostException`, then the stack trace is not logged." としています。この記述からは、debug ビルドで、原因の連なりに `UnknownHostException` があると、`Log.e` はスタックトレースを出しません。動かして確かめてはいません。

## JVM の単体テストで android.util.Log を呼べないこと

対象の決まりは、`android.util.Log` を直接呼ばず、`UnknownErrorLog` の interface にすることです。

ログを interface にしているのは、JVM の単体テストで `android.util.Log` を呼ぶと、今の設定では `RuntimeException: Method e in android.util.Log not mocked.` になるためです。ローカルテストの資料は "The Mockable Android library throws an exception if you try to access any of its methods with the `Error: "Method ... not mocked` message." としています。

## 画面に出すものがないときに画面の中に出す理由

対象の決まりは、画面に出すものがないときは、不明な問題を画面の中に出すことです。

Compose の Snackbar (https://developer.android.com/develop/ui/compose/components/snackbar): "Snackbars disappear after a few seconds."

## 板一覧の Flow を再試行で集め直せること

板一覧の Flow は、例外が出ると終わるので、「再試行」で集め直します。

- 使い捨ての JVM のテスト (Room 3.0.3。リポジトリには残していません) で、ロックのファイルを開けずに `IllegalStateException` で終わったあと、原因を取り除くと、同じ `BoardDatabase` のままで一覧が出ました (3 回)。原因が残っている間は、5 回続けて集め直しても、毎回 `IllegalStateException` で終わりました (3 回)。identity hash が違うときも、5 回とも同じ例外でした (3 回)。
- Android 17 のエミュレータ、debug ビルドの使い捨てのアプリで、ロックのファイルの場所をディレクトリにして新しいプロセスで起動すると、落ちずに不明な問題の画面が出ました (3 回)。ディレクトリを残して再試行すると同じ画面に戻り (2 回)、ディレクトリを消してから再試行すると、同じプロセスのまま板の一覧が出ました (1 回)。

## データベースを開く段階の失敗

JVM の `RoomBoardStoreReadFailureTest` で、Room 3.0.3 では、ロックのファイルを開けないとき (ロックのファイルの場所がディレクトリ)、identity hash が違うとき、version が今より新しいときに、板の一覧の Flow が `IllegalStateException` で終わることを確かめました。

## 受けないと落ちること

Android 17 のエミュレータ、debug ビルド、Room 3.0.3、kotlinx.coroutines 1.11.0、lifecycle 2.11.0 の使い捨てのアプリで確かめました。

- `viewModelScope.launch` と `@ApplicationScope` の `launch` の中から `IllegalStateException` が出ると、アプリが落ちました (各 2 回)。同じ場所の `CancellationException` では落ちませんでした (各 2 回)。例外を投げたのは使い捨てのコードで、どちらも `launch` の最初の実行 (中断する前) でした。
- ロックのファイル (`boards.db.lck`) の場所をディレクトリにすると、新しいプロセスで起動するたびに、`IllegalStateException` で落ちました (4 回)。ディレクトリを消すと起動しました (1 回)。落ちたときは、Room の処理が別のスレッドで投げた例外が、板の一覧の Flow を集めている画面のコルーチンに届いていました。
- 確かめていないこと: release ビルド、`stateIn` の中や `async` で出た例外、`@ApplicationScope` の `launch` で中断したあとに出た例外、`boards.db.lck` 以外の原因で開けないとき。

## エミュレータで確かめた範囲

このファイルに書いた、エミュレータで確かめた事実は、どれも実機とほかの Android の版では確かめていません。
