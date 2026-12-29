"""進捗エディターの変更（tonsofadv-editor.json）を、gen.py が作った進捗に当てる
使い方: python3 -I apply_edits.py <gen.pyの出力先> <editor.json> [<editor.json> ...]
tools/edits/ に置いた JSON は、tools/regen.sh が名前の順に当てます。"""
import json, os, sys

NS = "tonsofadv"
ROOTS = {  # 出力のフォルダ: (バージョン, ローダー)
    "v1201": ("1.20.1", "forge"), "dp1201": ("1.20.1", None),
    "v1211": ("1.21.1", "neoforge"), "v1211f": ("1.21.1", "fabric"), "dp1211": ("1.21.1", None),
    "v262n": ("26.2", "neoforge"), "v262f": ("26.2", "fabric"), "dp262": ("26.2", None),
}


def folder(out, root):
    base = os.path.join(out, root, "data", NS)
    for name in ("advancements", "advancement"):
        if os.path.isdir(os.path.join(base, name)):
            return os.path.join(base, name)
    return None


def fix_loader(j, loader):
    """新しく作った進捗の MOD の条件を、そのローダーの書き方にそろえる"""
    nc = j.pop("neoforge:conditions", None)
    fc = j.pop("fabric:load_conditions", None)
    mods = [c["modid"] for c in (nc or []) if c.get("type") == "neoforge:mod_loaded"]
    if fc:
        for c in fc:
            mods += c.get("values", [])
    if loader == "neoforge" and mods:
        j["neoforge:conditions"] = [{"type": "neoforge:mod_loaded", "modid": m} for m in dict.fromkeys(mods)]
    elif loader == "fabric" and mods:
        j["fabric:load_conditions"] = [{"condition": "fabric:all_mods_loaded", "values": list(dict.fromkeys(mods))}]
    if loader is None:  # データパックには MOD の進捗を入れない
        j.pop("conditions", None)
    return j


def apply(out, edits_file):
    st = json.load(open(edits_file, encoding="utf-8"))
    mode, edits = st.get("mode", "all"), st.get("edits", {})
    done = 0
    for root, (ver, loader) in ROOTS.items():
        if mode != "all" and mode != ver:
            continue
        adir = folder(out, root)
        if not adir:
            continue
        path = lambda p: os.path.join(adir, p + ".json")
        nf = ver != "1.20.1"
        advs = {}
        for p in edits:
            if os.path.exists(path(p)):
                advs[p] = json.load(open(path(p), encoding="utf-8"))
        # 新しい進捗
        for p, e in edits.items():
            if not e.get("isNew") or p in advs:
                continue
            j = (e.get("jsonByVer") or {}).get(ver) or (e.get("json") if mode == ver else None)
            if e.get("raw") and mode == ver:
                j = json.loads(e["raw"])
            if not j:
                continue
            if loader is None and any(k in j for k in ("conditions", "neoforge:conditions", "fabric:load_conditions")):
                continue  # MOD のタブの進捗はデータパックに入れない
            advs[p] = fix_loader(json.loads(json.dumps(j)), loader)
        off = {p for p, e in edits.items() if e.get("off") and p in advs}
        for p, j in advs.items():
            e = edits[p]
            if p in off:
                continue
            if e.get("raw") and mode == ver and not e.get("isNew"):
                j = advs[p] = json.loads(e["raw"])
                continue
            d = j.setdefault("display", {})
            if e.get("title") is not None:
                d["title"] = {"text": e["title"]}
            if e.get("desc") is not None:
                d["description"] = {"text": e["desc"]}
            if e.get("icon"):
                d["icon"] = {"id": e["icon"]} if nf else {"item": e["icon"]}
            if e.get("frame"):
                d["frame"] = e["frame"]
            if e.get("toast") is not None:
                d["show_toast"] = e["toast"]
            if e.get("chat") is not None:
                d["announce_to_chat"] = e["chat"]
            if e.get("hidden") is not None:
                d["hidden"] = e["hidden"]
            if e.get("xp") is not None:
                j.setdefault("rewards", {})["experience"] = e["xp"]
            if e.get("parent") is not None:
                if e["parent"]:
                    j["parent"] = e["parent"] if ":" in e["parent"] else f"{NS}:{e['parent']}"
                else:
                    j.pop("parent", None)
        for p, j in advs.items():
            if p in off:
                continue
            os.makedirs(os.path.dirname(path(p)), exist_ok=True)
            with open(path(p), "w", encoding="utf-8") as f:
                json.dump(j, f, ensure_ascii=False, separators=(",", ":"))
            done += 1
        if off:
            # 消す進捗の先につながっていた進捗を、1つ前の進捗につなぎ直す
            parent_of = {}
            for p in off:
                parent_of[p] = (advs[p].get("parent") or "").split(":", 1)[-1] or None

            def up(q):
                while q in off:
                    q = parent_of[q]
                return q
            for dp, _, fs in os.walk(adir):
                for fn in fs:
                    fp = os.path.join(dp, fn)
                    j = json.load(open(fp, encoding="utf-8"))
                    par = (j.get("parent") or "").split(":", 1)[-1]
                    if par in off:
                        np = up(par)
                        if np:
                            j["parent"] = f"{NS}:{np}"
                        else:
                            j.pop("parent", None)
                        with open(fp, "w", encoding="utf-8") as f:
                            json.dump(j, f, ensure_ascii=False, separators=(",", ":"))
            for p in off:
                os.remove(path(p))
                done += 1
    print(f"{os.path.basename(edits_file)}: {len(edits)} 個の変更を当てました（ファイル {done} 個）")


for f in sys.argv[2:]:
    apply(sys.argv[1], f)
