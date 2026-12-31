# エミュレータのスクロールの操作

`.claude/skills/emulator-check/SKILL.md` の、長いスレッドをスクロールする項の確かめた記録です。

## 板のスレッドの末尾で更新が始まる引く量

- 確かめたこと: 一覧の末尾からどれだけ引くと、更新が始まるか。
- 版と環境: material3 1.5.0 のソース (`PullToRefresh.kt`) と、アプリの `thread/PullUpConnection.kt`、`thread/ThreadScreen.kt`。
- やり方と回数: コードを読みました。端末では動かしていません。
- 結果:
  - `PullUpConnection` の `onPreFling` は、引いた量 (`distance`) に 0.5 を掛けた値がしきい値を超えるときに更新を始め、`distance` を 0 に戻します。
  - しきい値は、`PullToRefreshDefaults.PositionalThreshold` で、80dp です。このため、末尾を超えて 160dp より長く引いて離すと、更新が始まります。
- 確かめていないこと: 端末で `input swipe` を送ったときに更新が始まる長さ。150dp 以下の振りで更新が始まらないことは、コードからの推論です。
