# 警告の抑止とカバレッジの除外

## Room の生成コードの警告を、生成したファイルだけ外せるか

- 確かめたこと: `REDUNDANT_VISIBILITY_MODIFIER` と `CAN_BE_VAL` の 2 つの警告を、生成したファイルだけを対象から外す方法があるか
- 結果: 資料にも試した範囲にも見つかりませんでした。
- 確かめていないこと: Room を別の Gradle モジュールに分け、無効をそのモジュールだけに効かせる案は、試していません。

## -Xwarning-level の扱い

- 結果: `-Xwarning-level` は、Kotlin の資料で Experimental とされています。

## lint の RestrictedApi を KSP の生成物だけ外せるか

- 確かめたこと: `app/lint.xml` の `<ignore path="**/build/generated/ksp/**" />` が効くか
- 版と環境: Room 3.0.3、AGP 9.5.3
- やり方と回数: 除外のある使い捨てのコピーで、`check` を実行しました。
- 結果: 手で書いたコードの `RestrictedApi` は報告され、KSP の生成物の `RestrictedApi` は報告されずに `check` が通りました。
- 確かめていないこと: `**/build/generated/ksp/**` のようなワイルドカードの意味は、lint の資料では確かめていません (資料の `lint.xml` の例は個別のファイルの指定だけです)。

## Room の生成クラスのカバレッジ

- 結果: Room の生成クラス (`BoardDao_Impl` など) は、Kover の報告 (`report.xml`) に出ていました。今は基準値を割っていません。
