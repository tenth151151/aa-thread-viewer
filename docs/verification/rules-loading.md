# ルールの読み込み

`paths` を付けたルール (`.claude/rules/`) が、いつ読み込まれるかの記録です。

## `.claude/worktrees/` のワークツリーのルールの読み込み

- 確かめたこと: ワークツリーのファイルを Read で読んだときに、ワークツリーの `paths` のあるルールが読み込まれるか。
- 版と環境: Claude Code 2.1.358。`InstructionsLoaded` フックで記録しながら `claude -p` を動かしました。
- やり方と回数: 次の 3 つを各 1 回行いました。読んだのは `app/src/main` の `BackStack.kt`、対象のルールは `paths: app/src/**` の `architecture-details.md` です。
  1. ワークツリーで始めたセッションが、Read で読む。
  2. メインの作業ツリーで始めたセッションが、`.claude/worktrees/` の下のワークツリーの同じファイルを Read で読む。
  3. メインの作業ツリーで始めたセッションの general-purpose のサブエージェントが読む。
- 結果:
  - 1 では、ワークツリーの `architecture-details.md` が `path_glob_match` で入りました。
  - 2 では、ワークツリーの側の同じルールが `path_glob_match` で入り、ワークツリーの `CLAUDE.md` と `paths` のないルールも `nested_traversal` で入りました。メインの側の `paths` のないルールは開始時に入っていて、両方が入ります。
  - 3 でも、2 と同じ読み込みが記録されました。
- 確かめていないこと: Edit、Write、Bash の `cat`。

## architecture のルールが、読むファイルごとに読み込まれること

- 確かめたこと: ワークツリーのファイルを Read で読んだときに、ワークツリーの architecture と名の付くルールのうち、どれが読み込まれるか。
- 版と環境: Claude Code 2.1.358。メインの作業ツリーで `claude -p` を始め、`InstructionsLoaded` フックで記録しました。
- やり方と回数: 下の表のファイルを、1 つにつき 1 回、Read で読ませました。`app/src/main` の下のパスは、`app/src/main/kotlin/io/github/tenth151151/aathreadviewer/` からのパスです。テストのパスは、`app/src/test/kotlin/` の同じパッケージの下です。
- 結果: 次の表のルールが、どれも `path_glob_match` で入りました。

  | 読んだファイル | 入ったワークツリーのルール |
  |---|---|
  | `thread/ThreadViewModel.kt`、`MainActivity.kt`、`ui/theme/Theme.kt` | `architecture.md`、`architecture-ui.md` |
  | `data/DefaultBoardRepository.kt`、`data/source/network/OkHttpSource.kt` | `architecture.md`、`architecture-data.md` |
  | `di/DataModule.kt` | `architecture.md`、`architecture-data.md`、`build-upgrades.md` |
  | 単体テストの `boardlist/BoardListViewModelTest.kt` | `architecture.md`、`architecture-ui.md`、`architecture-test.md` |
  | 単体テストの `data/FakeBoardRepository.kt` | `architecture.md`、`architecture-data.md`、`architecture-test.md` |
  | 使い捨てのファイル `settings/SettingsViewModel.kt` (中身は `package` の行だけで、確かめたあとに消しました) | `architecture.md`、`architecture-ui.md` |
  | `README.md` | architecture と名の付くルールはなし |

- 確かめていないこと: Edit、Write。表にないファイル。

## シェルのコマンドでの変更

Claude Code の memory のページ (https://code.claude.com/docs/en/memory):

- "A path-scoped rule loads when Claude uses the Read, Write, or Edit tool on a matching file."
- "If Claude changes a matching file with a shell command such as `sed -i`, the path-scoped rule doesn't load."
