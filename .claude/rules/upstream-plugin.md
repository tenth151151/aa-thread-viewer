---
paths:
  - ".claude/settings.json"
  - ".devcontainer/bin/post-create.sh"
  - ".devcontainer/Dockerfile"
---

# 上流のプラグインの入れ方

`mattpocock/skills` のプラグインの版と入れ方の決まりです。使うスキルなどの決まりは `.claude/rules/upstream-skills.md` にあります。

- プラグインは `mattpocock-skills@mattpocock` で、マーケットプレイスの版はタグ `v1.3.2` です。設定は `.claude/settings.json` の `extraKnownMarketplaces` と `enabledPlugins` にあります。
- `autoUpdate` は使いません (`false`)。タグで固定して、読んだ内容が知らないうちに変わりにくくするためです。タグは付け替えられることがあるので、完全ではありません。
- コンテナの作成時には、`.devcontainer/bin/post-create.sh` が同じ版を `--scope project` でインストールします。Dockerfile で `jq` を入れておらず、ベースイメージにあるとは限らないため、版を設定から読まず、スクリプトの `UPSTREAM_SKILLS_REF` に書いています。
- 版を上げるときは、`.claude/settings.json` の `ref` と、`.devcontainer/bin/post-create.sh` の `UPSTREAM_SKILLS_REF` と、`README.md` の版と、このファイルの先頭の項の版を変える PR にします。上流の差分を読み、このファイルと `.claude/rules/upstream-skills.md` と `.claude/rules/glossary-adr.md` と `docs/agents/` の内容が、新しい版に合うかを確かめます。`.claude/rules/upstream-skills.md` の「ユーザーしか呼べないスキル」の節の区分も、各 `SKILL.md` の frontmatter で確かめ直します。
- 版を上げたとき、`claude plugin install` は、すでに入っていれば何もせず、記録の版を変えません。記録と起動時に読み込まれる版は、`claude plugin update` で新しくなります。そのため、スクリプトは `install` のあとに `update` も実行します。
