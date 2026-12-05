# Claude MOD Updater のソース

v1.8.0 から、minEcraft twEEk と同じしくみで、ひとつのソース（`master/`）から全部の版（38種類）を作っています。

- `master/` … 全部の版のもとのソース。`//#if 条件` などで版ごとに書き分けています
- `master-legacy/` … Forge 1.12.2 だけで使うファイル（画面・ボタン・入口。`master/` の同じ場所のファイルを置きかえます）
- `tools/targets.json` … 版の一覧（Minecraft・ローダーの版、Java、Gradle）と、版ごとの名前の置きかえ（rules）
- `tools/gen.py` … `master/` から版ごとのフォルダ（`neoforge-1.21.1/` など）を作ります

```
python3 tools/gen.py                 # 全部の版
python3 tools/gen.py fabric-1.20.1   # 指定した版だけ
```

できたフォルダはそのまま Gradle でビルドできます（`./gradlew build`）。Fabric の版と 26.x の版は Java 25、1.20.5〜1.21.x は Java 21、それより前は Java 17 で Gradle を動かします（`targets.json` の `run_java`）。1.12.2 と 1.16.5 は Java 17 で作ったものを JvmDowngrader で Java 8 向けに直します。

## 中身

- `core/` … ローダーに関係ない部分（更新の確認・ダウンロード・入れ替え・再起動・必要なMODの確認）。全部の版で同じです。
  Java 8 の版でも動くように、HTTP は `HttpURLConnection`（`Http.java`）、プロセスまわりは `Sys.java` にまとめています。
- `client/` … 画面。`UpdateScreen`・`InstallScreen`・`DependencyScreen` は `BaseScreen` の小さな道具だけで書いてあるので、全部の版で同じです。
  版ごとに違うのは `BaseScreen`（画面の土台）・`UpdateIconButton`（タイトル画面とポーズ画面のボタン）・`Keys`（キー）です。
- `platform/` … ローダーごとの入口（Forge・NeoForge は `ForgeEntry`/`ForgeClient`、Fabric は `FabricEntry`/`FabricClient`）。
