# ビルドのしかた

このリポジトリは、ゑるきが「ビルドして」と頼んだときだけビルドします。勝手にビルドする仕組み（GitHub Actions など）は入れていません。

## 手順

1. **staging を入れる**: `staging/` にある変更をソースに入れます（`staging/README.md` のとおり）。`DELETE.txt` に書かれたファイルを消します。進捗エディター（サイト https://claude.ai/artifact/RNbBzdCnUUi9GHNPEDU4WP ）に保存された変更も読みます。サイトのデータベースの `staging/<モード>`（`all`・`v1201`・`v1211`・`v262`）に件数と分けた数（`chunks`）、`staging/<モード>/chunks/<番号>` の `json` に変更の中身が入っています。これをまとめて `{"mode": <モード>, "edits": {...}}` の形にして、`tools/edits/<日付>-site-<モード>.json` として保存します。サイトの変更はビルドのあともそのまま残る（サイトで続きを直せる）ので、前の `tools/edits/*-site-<モード>.json` は新しいもので置き換えます。入れ終わったら `staging/` を README.md だけに戻します。
2. **版を上げる**: 5つのプロジェクトの `gradle.properties` の `mod_version`（Fabric は `version` も）を同じ番号に上げます。データパックを変えたときは `datapack/pack.mcmeta` ではなく、配る ZIP の名前の版を上げます。
3. **データを作り直す**: `bash tools/regen.sh`
   - 進捗の JSON と言語ファイルを作り直して、各プロジェクトとデータパックに配ります。
   - `tools/edits/` にある進捗エディターの変更を、名前の順に当てます（`tools/apply_edits.py`）。
   - 進捗エディターのデータ（`tools/editor/data-*.gz.b64.txt`）も作り直します。
4. **ビルドする**: Mod作業台（`EeeeeeruKi/mc-build-uploads` の GitHub Actions）で、1つずつ順番にビルドします。同時に動かすと失敗しやすいです。
   ```
   bash tools/workbench-build.sh forge          tonsofadv-<版>-forge-1.20.1     17 <出力先>/1.20.1
   bash tools/workbench-build.sh neoforge       tonsofadv-<版>-neoforge-1.21.1  21 <出力先>/1.21.1
   bash tools/workbench-build.sh fabric-1.21.1  tonsofadv-<版>-fabric-1.21.1    25 <出力先>/1.21.1-fabric
   bash tools/workbench-build.sh neoforge-26.2  tonsofadv-<版>-neoforge-26.2    25 <出力先>/26.2
   bash tools/workbench-build.sh fabric-26.2    tonsofadv-<版>-fabric-26.2      25 <出力先>/26.2-fabric
   ```
   Fabric 1.21.1 は Loom を動かすのに Java 25 が要ります（できる jar は Java 21 用です）。
5. **データパック**: `datapack/` の中身（`pack.mcmeta`・`data`・`ov_1211`・`ov_262`）を ZIP にします。
6. **builds/latest を入れ替える**: できた jar とデータパックの ZIP で `builds/latest/` を入れ替えて、コミットします。
7. **配る**: MODライブラリと EC-mod（Claude MOD Updater の配布元）に新しい版を足します。

## フォルダ

| 場所 | 中身 |
|---|---|
| `forge/` | Forge 1.20.1 版 |
| `neoforge/` | NeoForge 1.21.1 版 |
| `fabric-1.21.1/` | Fabric 1.21.1 版（Fabric API が必要） |
| `neoforge-26.2/` | NeoForge 26.2 版 |
| `fabric-26.2/` | Fabric 26.2 版（Fabric API が必要） |
| `datapack/` | データパック版（1つの ZIP で 1.20.1・1.21.1・26.2） |
| `tools/gen.py` | 進捗を作るスクリプト |
| `tools/modsdata.json` | 対応している MOD のアイテム・モブ・バイオーム |
| `tools/mcdata/` | バニラのレジストリと言語ファイル（gen.py が読みます） |
| `tools/lang/` | 進捗エディターが名前を出すのに使う言語ファイル |
| `tools/editor/` | 進捗エディター（HTML）とそのデータ |
| `tools/edits/` | MOD に入れた進捗エディターの変更（`tools/apply_edits.py` が当てます） |
| `builds/latest/` | いちばん新しいビルド済みの jar とデータパック |
| `staging/` | ビルド前の変更の一時置き場 |
