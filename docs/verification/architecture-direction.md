# 公式ガイドと依存の向き

`.claude/rules/architecture.md` の「層」の節の根拠です。

## 公式ガイドの依存の向き

対象の決まりは、設計は Android の公式ガイドを正にし、クリーンアーキテクチャからは下の層が画面に依存しない考え方だけを取り入れ、domain 層とデータ層の依存の向きは公式ガイドに従うことです。

Guide to app architecture (https://developer.android.com/topic/architecture) の図の説明は、矢印が依存を表し、domain 層がデータ層に依存するとしています: "For example, the domain layer depends on data layer classes." このページを読んだ範囲では、Clean Architecture への言及は見当たりませんでした。

domain 層がデータ層に依存する形は、依存を内側の domain に向けるクリーンアーキテクチャの向きと逆なので、両方の向きには沿えません。クリーンアーキテクチャの向きについての部分は、原文の資料を引いていません。
