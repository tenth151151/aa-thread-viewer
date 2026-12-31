---
paths:
  - "gradle/libs.versions.toml"
  - "versions.properties"
  - "build.gradle.kts"
  - "settings.gradle.kts"
  - "app/build.gradle.kts"
  - "app/lint.xml"
  - "gradle/*.gradle.kts"
  - ".github/dependabot.yml"
  - "app/src/main/kotlin/**/di/**"
---

# 版を上げるときの注意

Hilt、KSP、androidx.hilt、Room、Navigation 3、kotlinx-serialization、Lifecycle の版を上げたり、足したりするときの注意と、確かめた事実を置くファイルです。警告の抑止とカバレッジの除外の、既にある例外も、ここに置きます。これから足す確かめた記録と資料の引用は、`docs/verification/` に置きます。設計の方針は、`.claude/rules/architecture.md`、`architecture-ui.md`、`architecture-data.md`、`architecture-test.md` にあります。

テストのライブラリ (モックのライブラリ、UI テストのライブラリなど) を足すときは、足す前に、`.claude/rules/architecture-test.md` の「Fake の作り方」の節と、`.claude/rules/architecture-ui.md` の「画面の Composable」の節の、ユーザーに相談する決まりを読みます。画面の切り替えのライブラリを足すときは、足す前に、`.claude/rules/architecture-ui.md` の「画面の切り替え」の節を読みます。

## 警告とカバレッジの、既にある例外

`.claude/rules/tdd.md` の「運用」の節の、警告を抑えない決まりと、カバレッジの基準値と除外の決まりに、既にある例外と、相談せずに足してよい追加です。

- `app/build.gradle.kts` に既にある lint の `disable` は、外部の状況で結果が変わる検査 (依存や AGP の版の検査) を、Dependabot に任せるために無効にしたものです。コードの警告を消す目的ではないので、抑えない決まりの対象外です。
- `app/build.gradle.kts` の Kotlin のコンパイラの `freeCompilerArgs` に既にある `-Xwarning-level=REDUNDANT_VISIBILITY_MODIFIER:disabled` と `-Xwarning-level=CAN_BE_VAL:disabled` は、Room が生成した Kotlin のコード (`*_Impl.kt`) が出す 2 つの警告で、`allWarningsAsErrors` と `extraWarnings` によりビルドが落ちるのを避けるためのものです。抑えない決まりの対象外です。
  - この 2 つの検査は、モジュール全体で、手で書いたコードにも効かなくなります。
  - 手で書いたコードでは、この 2 つの検査の警告は出ないので、reviewer が、余分な可視性の修飾子と、`val` にできる `var` を、目で確かめます。
- `app/lint.xml` に既にある `RestrictedApi` の `<ignore path="**/build/generated/ksp/**" />` は、Room が生成したコードが Room の内部の API を呼び、`checkGeneratedSources = true` の lint で `RestrictedApi` が出るのを避けるためのものです。抑えない決まりの対象外です。
- Kotlin や Room の版を上げて、Room が生成したコードに別の警告が出たときは、無効にする診断や、外す検査を足す前に、ユーザーに相談します (worker は supervisor に伝えます)。
- `app/build.gradle.kts` に既にある除外 (`@Composable` の関数、Activity と Application とその親のクラス、`*ComposableSingletons*`、Hilt と Dagger が生成したクラス) は、測れないものを外す前提です。Composable と Activity と Application は計装テストを使わないため、Hilt と Dagger の生成クラスは、単体テストが Hilt を使わないため、測れません。除外を足さない決まりの対象外です。
- Activity や Application の親をライブラリのクラス (例: `AppCompatActivity`) に変えたときに、そのクラスを `inheritedFrom` に足すのは、今の方針 (Activity と Application を外す) を保つための追加なので、相談せずに足してかまいません。Kover は、ライブラリのクラスの継承をたどれないためです。
- Kover や AGP などの版を上げて、Hilt と Dagger の生成クラスが Kover の報告に出てきたときに、それを外す `classes` のパターン (例: `*_HiltComponents_*`) を足すのは、今の方針 (Hilt と Dagger の生成クラスを外す) を保つための追加なので、相談せずに足してかまいません。ただし、足すパターンが手で書いたクラス (`app/src/main/kotlin/` の下のクラス) に当たらないことを、足す前に確かめます。当たるときは、相談します。
- Room の生成クラス (`BoardDao_Impl` など) は、今の Kover の除外のパターンに当たらず、Kover の報告 (`report.xml`) に出ていて、測る対象に入っています。除外が要るときは、`.claude/rules/tdd.md` の「運用」の節のとおり、ユーザーに相談します。

(確かめた記録: `docs/verification/warnings-coverage.md` の「Room の生成コードの警告を、生成したファイルだけ外せるか」と「-Xwarning-level の扱い」と「lint の RestrictedApi を KSP の生成物だけ外せるか」と「Room の生成クラスのカバレッジ」の節)

## Hilt の注意

使っている版は、Hilt 2.61、KSP 2.3.15、androidx.hilt 1.4.0 です (`gradle/libs.versions.toml`)。AGP 9.5.3 (`gradle/libs.versions.toml`)、Kotlin 2.4.21、JDK 25 (`versions.properties`) で、`./gradlew check assembleDebug` が通ることを確かめました。今の Kotlin の版は、`gradle/libs.versions.toml` を見ます。この節の確かめた事実は、上の版 (Kotlin 2.4.21) で確かめたものです。Kotlin 2.5.0 で `./gradlew check assembleDebug` を実行した記録は、「Kotlin のメタデータを読む版の引き上げ」の項の、使い捨てのコピーでの記録だけです。それ以外に、Kotlin 2.5.0 でこの節の事実を確かめ直したかは、確かめていません。次は、版を上げたり、足したりするときの注意です。

- 生成コードの警告:
  - 確かめた事実: 上の版では、Hilt と Dagger が生成したものは `.java` のファイルだけでした (`app/build/generated/ksp/` の下を見ました)。lint の `checkGeneratedSources` を有効にしたまま、Hilt と Dagger の生成物から、lint の警告は出ていません。Java のコンパイラの警告が出ていないかは、確かめていません。Room の生成物は Kotlin で、警告が出ます。「Room の注意」の節を見ます。
  - 警告を厳しく扱う設定 (`app/build.gradle.kts` の Kotlin のコンパイラの `allWarningsAsErrors` と `extraWarnings`、lint の `checkGeneratedSources` と `checkTestSources`) は、版を上げたあとに、生成コードの警告でビルドが落ちることがあります。Java のコンパイラの警告は、エラーにしていません (`JavaCompile` の `-Werror` がありません)。
  - KSP 自身の `allWarningsAsErrors` (KSP の既定は false) を、`app/build.gradle.kts` の `ksp` で有効にしています。KSP の警告が出たことがないので、この設定で実際にエラーになるところは確かめていません。
  - Hilt の生成コードに直せない警告が出たときは、どれを外すか (生成コードを対象から外す、検査を無効にするなど) を、ユーザーに相談します。Room の生成コードの警告は、上の「警告とカバレッジの、既にある例外」の節と、`.claude/rules/tdd.md` の「運用」の節の相談の決まりに従います。
- 生成クラスのカバレッジ: Hilt と Dagger が生成したクラスは、Kover の測る対象から外しています (上の「警告とカバレッジの、既にある例外」の節)。手で書いた Module (`di/`) は測る対象に残します。
  - Dagger のコンポーネント (`DaggerAatvApplication_HiltComponents_SingletonC`) は、今の Kover の除外のパターンのどれにも当たりません。それでも、今の Kover の報告 (`report.xml`) には出ていません (Hilt 2.61、Kover 0.9.11 で確かめました)。報告に出ない理由は、確かめていません。
  - Kover や AGP などの版を上げて報告に出てきたときは、生成クラスの除外として、`classes` のパターン (例: `*_HiltComponents_*`) を足します。足してよい条件は、上の「警告とカバレッジの、既にある例外」の節のとおりです。
- プロセッサのクラスパスの脆弱性対策: KSP のプロセッサのクラスパス (`ksp` で始まり `ProcessorClasspath` で終わる configuration) と、Hilt の Gradle プラグインが作る注釈プロセッサのクラスパス (`hiltAnnotationProcessor` で始まる configuration) と、名前が `kspClasspath` で終わる configuration にも、`androidLintTool` と同じ constraints を足しています (`app/build.gradle.kts`)。`kspClasspath` で終わる名前に今当たるのは、AGP の内部の KSP 用クラスパス (`_agp_internal_*_kspClasspath`) です。AGP の版で名前が変わるおそれがあり、名前が変わっても当たり続けるとは限りません。KSP を動かすときに使われるかも確かめていません。constraints の当て漏れは、`./gradlew check` が頼る `checkBuildConstraints` が見つけます。検査の説明は、`gradle/build-constraints-check.gradle.kts` のコメントを正とします。Hilt や AGP を上げたあとに Dependabot alerts が出たら、constraints を見直します。
- Kotlin のメタデータを読む版の引き上げ: Hilt の注釈プロセッサのクラスパス (`hiltAnnotationProcessor` で始まる configuration) の `org.jetbrains.kotlin:kotlin-metadata-jvm` を、カタログの Kotlin の版に引き上げる constraint を足しています (`app/build.gradle.kts`)。依存の追加ではなく、推移的に入っている版を上げるだけです。KSP のクラスパスには足していません。
  - この constraint は `checkBuildConstraints` の対象外です。`checkBuildConstraints` は `buildConstraintNotations` の一覧にあるライブラリだけを調べ (`gradle/build-constraints-check.gradle.kts`)、`kotlin-metadata-jvm` はこの一覧にないためです。configuration の名前が変わって constraint が当たらなくなっても、この検査は見つけないと考えられます (推論です。確かめていません)。
  - constraint は、既定では「この版以上」を表すので、推移的に入る版のほうが新しいときは、その新しい版が使われます。対象のライブラリが推移的に入らないときは、何もしません (依存を足しません)。Gradle 9.9.3 の資料の文面は、"By default, a constraint expresses "at least this version", so Gradle can still upgrade past it." と "If `commons-codec` isn't brought in transitively, the constraint is a no-op (it doesn't add the module)." です (`docs/architecture-sources.md` の「出典」の節の Gradle の依存関係の constraints)。資料による説明で、このリポジトリで動かして確かめたものではありません。
  - 確かめた事実: 使い捨てのコピーで、Hilt 2.61、KSP 2.3.15、Room 3.0.3、Kotlin 2.5.0 にして `./gradlew check assembleDebug` を 1 回実行すると、この constraint がないときは、`:app:hiltJavaCompileDebug` が `Provided Metadata instance has version 2.5.0, while maximum supported version is 2.4.0. To support newer versions, update the kotlin-metadata-jvm library.` で落ちました。そのときの `hiltAnnotationProcessor*` の `kotlin-metadata-jvm` は 2.3.21 でした。constraint を足して `./gradlew clean` のあとに `./gradlew check assembleDebug --rerun-tasks` を 1 回実行すると、`hiltAnnotationProcessorDebug` の版が 2.5.0 になり、通りました。`--rerun-tasks` を付けずに実行したときも、1 回通りました。
  - 確かめていないこと: Hilt や Dagger の新しい版が Kotlin 2.5 に対応しているか。KSP のクラスパスでも引き上げが要るか。「最大で読める版」と `kotlin-metadata-jvm` の版の一般的な関係。
- Dagger 2.60 以降では、Hilt の Gradle プラグインを使うとき、プラグインが管理するフラグを設定すると、エラーになります。
- `.github/dependabot.yml` の `hilt-ksp` グループに、Dagger と Hilt のライブラリ、Hilt の Gradle プラグイン、KSP のプラグインをまとめています。生成コードの警告で CI が落ちたときに、ほかの更新と切り分けやすくするためです。
- 渡し忘れ: ディスパッチャー (`@Dispatcher(AatvDispatchers.IO)` など) の渡し忘れは、Dagger のコンパイル時の検査で見つかります。ほかの束縛の渡し忘れは確かめていません。使い捨てのコピーで `DispatchersModule` の `@Provides` を外すと、`./gradlew assembleDebug` が `hiltJavaCompileDebug` で `[Dagger/MissingBinding]` のエラー (`cannot be provided without an @Provides-annotated method`) になりました (Hilt 2.60.1)。
- WorkManager を使うときは、Worker に依存を注入するための追加の設定が要ります。公式の Hilt と Jetpack のページ (`docs/architecture-sources.md` の「出典」の節) では、`androidx.hilt:hilt-work` と、追加の注釈プロセッサ (`androidx.hilt:hilt-compiler`) を足し、Worker に `@HiltWorker` を付け、`Application` で WorkManager の設定に `HiltWorkerFactory` を渡し、マニフェストから WorkManager の既定の初期化を外すとしています。この `androidx.hilt:hilt-compiler` は、`com.google.dagger:hilt-compiler` とは別のライブラリなので、カタログの別名も分けます。版と書き方は、足すときに公式のページで確かめます。

## Room の注意

使っている版は、Room 3.0.3 (`androidx.room3`)、`androidx.sqlite` 2.7.1 です (`gradle/libs.versions.toml`)。AGP 9.5.3 と KSP 2.3.15 (`gradle/libs.versions.toml`)、Kotlin 2.4.21、JDK 25 (`versions.properties`) で、`./gradlew check assembleDebug` が通ることを確かめました。今の Kotlin の版は、`gradle/libs.versions.toml` を見ます。この節の確かめた事実も、上の版 (Kotlin 2.4.21) で確かめたもので、Kotlin 2.5.0 では確かめ直していません (Kotlin 2.5.0 での実行の記録は、「Hilt の注意」の節の「Kotlin のメタデータを読む版の引き上げ」の項に書いたものだけです)。次は、版を上げたり、足したりするときの注意です。

- 生成コードの警告: Room 3 は Kotlin のコードだけを生成するので、その警告が Kotlin のコンパイラの `allWarningsAsErrors` と `extraWarnings` に当たります。2 つの警告 (`REDUNDANT_VISIBILITY_MODIFIER` と `CAN_BE_VAL`) を `-Xwarning-level` で無効にし、lint の `RestrictedApi` は `app/lint.xml` で KSP の生成物だけ外しています。範囲と、ほかの警告が出たときの扱いは、上の「警告とカバレッジの、既にある例外」の節を見ます。
- DAO のテストの決まりは、`.claude/rules/architecture-test.md` の「Room のテスト」の節に、enum の保存の決まりは、`.claude/rules/architecture-data.md` の「Room のデータベース」の節にあります。
- `.github/dependabot.yml` の `room` グループに、Room 3 のライブラリ、Room の Gradle プラグイン、`androidx.sqlite` のライブラリをまとめています。生成コードの警告で CI が落ちたときに、ほかの更新と切り分けやすくするためです。
- Room の生成クラスのカバレッジは、上の「警告とカバレッジの、既にある例外」の節を見ます。

## Navigation 3 と Lifecycle の注意

- 画面を 2 つ以上にするとき (`NavDisplay` を入れるとき) に、`androidx.navigation3` の `navigation3-runtime` と `navigation3-ui` を足します。あわせて、`kotlinx-serialization-core` と、Kotlin の serialization のプラグイン (`org.jetbrains.kotlin.plugin.serialization`) を足します。`kotlinx-serialization-core` は、画面のキーをシリアライズできるようにするためです (出典は `docs/architecture-sources.md` の「出典」の節の Navigation 3 のはじめかた)。プラグインは公式では任意とされていますが、本プロジェクトでは、画面のキーに `@Serializable` を付けてシリアライザーを生成するので、足します。serialization のプラグインの版は、Kotlin の版にそろえます。
- `NavDisplay` と ViewModel を持つ画面の両方がそろったときに、`lifecycle-viewmodel-navigation3` を足します。
- Lifecycle のライブラリ (`lifecycle-runtime-compose`、`lifecycle-viewmodel-compose`、`lifecycle-viewmodel-navigation3`) は、同じ安定版にそろえます。版は Lifecycle のリリースノートで確かめます。Navigation 3 が 1.2.0 のとき、公式の Navigation 3 のはじめかたのページの例は、`lifecycle-viewmodel-navigation3` に alpha の版を示していました。
