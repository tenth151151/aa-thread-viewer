# Room のテスト

`.claude/rules/architecture-test.md` の「Room のテスト」の節と、`.claude/rules/architecture-data.md` の「Room のデータベース」の節の確かめた記録です。

## DAO のテストで使う SQLite のドライバー

対象の決まりは、DAO のテストで `androidx.sqlite:sqlite-bundled-jvm` を使うことです。

Room 3.0.3、`androidx.sqlite` 2.7.1 では、`sqlite-bundled` のままだと、Android 向けのものが選ばれ、`UnsatisfiedLinkError` になりました。`sqlite-bundled-jvm` を使う形が公式のページに書かれているかは、確かめていません。

## 移行のテスト

対象の決まりは、移行を `BoardDatabaseMigrationTest` で確かめることです。

Room 3.0.3、`androidx.sqlite` 2.7.1、AGP 9.5.3、Kotlin 2.5.0 の JVM の単体テストで、version 1 から 3 と、version 2 から 3 への自動の移行が、`app/schemas/` の古い版の JSON の SQL でファイルのデータベースを作り、`Context` を使わない `Room.databaseBuilder<BoardDatabase>(パス)` で開く形で動きました。`androidx.room3:room3-testing` は足していません (JVM で使えるかは確かめていません)。端末での移行は、このテストでは確かめられません。

## SQLiteException のメッセージと @Upsert

対象の決まりは、Room の `@Upsert` を使わないことです。

JVM の単体テストでは、`SQLiteException` (`android.database.SQLException`) のメッセージに頼る処理が、そのままは動きません。Room 3.0.3、`androidx.sqlite` 2.7.1、AGP 9.5.3、Kotlin 2.5.0 で 1 回確かめると、`SQLiteException("UNIQUE constraint failed")` の `message` は null でした。Room 3.0.3 の `@Upsert` は、例外のメッセージで主キーの重なりを見分けて更新に回すので (`room3-runtime-android` の `EntityUpsertAdapter` のバイトコードを見ました)、主キーが重なる書き込みが、JVM のテストでは例外で失敗しました。そのため、`ReadingPositionDao` は `@Insert(onConflict = OnConflictStrategy.REPLACE)` を使います。端末で `@Upsert` が動くかは、確かめていません。
