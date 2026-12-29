#!/bin/bash
# 進捗のJSONと言語ファイルを作り直して、各ローダーのプロジェクト・データパック・エディターに配る
# 使い方: bash tools/regen.sh
set -e
ROOT=$(cd "$(dirname "$0")/.." && pwd)
OUT=$(mktemp -d)
python3 -I "$ROOT/tools/gen.py" "$ROOT/tools/mcdata" "$OUT" > "$OUT/gen.log"
# 進捗エディターの変更（tools/edits/*.json）を名前の順に当てる
EDITS=$(find "$ROOT/tools/edits" -maxdepth 1 -name '*.json' 2>/dev/null | sort)
if [ -n "$EDITS" ]; then python3 -I "$ROOT/tools/apply_edits.py" "$OUT" $EDITS; fi
for pr in "forge v1201" "neoforge v1211" "fabric-1.21.1 v1211f" "neoforge-26.2 v262n" "fabric-26.2 v262f"; do
  set -- $pr
  rm -rf "$ROOT/$1/src/main/resources/data/tonsofadv"
  mkdir -p "$ROOT/$1/src/main/resources/data"
  cp -r "$OUT/$2/data/tonsofadv" "$ROOT/$1/src/main/resources/data/"
  cp "$OUT"/lang/*.json "$ROOT/$1/src/main/resources/assets/tonsofadv/lang/"
done
rm -rf "$ROOT/datapack/data" "$ROOT/datapack/ov_1211" "$ROOT/datapack/ov_262"
mkdir -p "$ROOT/datapack/data" "$ROOT/datapack/ov_1211/data" "$ROOT/datapack/ov_262/data"
cp -r "$OUT/dp1201/data/tonsofadv" "$ROOT/datapack/data/"
cp -r "$OUT/dp1211/data/tonsofadv" "$ROOT/datapack/ov_1211/data/"
cp -r "$OUT/dp262/data/tonsofadv" "$ROOT/datapack/ov_262/data/"
python3 -I "$ROOT/tools/editor/make_data.py" "$OUT" "$ROOT/tools/lang" "$ROOT/tools/editor"
for r in v1201 v1211 v1211f v262n v262f dp1201; do echo "$r $(find "$OUT/$r" -name '*.json' | wc -l)"; done
rm -rf "$OUT"
