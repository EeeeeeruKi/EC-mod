"""エディター（index.html）が読むデータ data-<版>.gz.b64.txt を作る
使い方: python3 -I make_data.py <gen.pyの出力先> <tools/lang> <出力先>"""
import base64, glob, gzip, json, os, re, sys
OUT, LANG, DST = sys.argv[1:4]
tl = json.load(open(os.path.join(OUT, "lang", "ja_jp.json"), encoding="utf-8"))
ml = json.load(open(os.path.join(LANG, "modlangs.json"), encoding="utf-8"))


def pretty(k):
    return k.rsplit(".", 1)[-1].replace("_", " ").title()


for r, v in (("v1201", "1.20.1"), ("v1211", "1.21.1"), ("v262n", "26.2")):
    lang = {}
    lang.update(json.load(open(os.path.join(LANG, f"{v}-ja_jp.json"), encoding="utf-8")))
    lang.update(ml.get(v, {}))
    lang.update(tl)

    def res(c):
        if c is None:
            return ""
        if isinstance(c, str):
            return c
        if isinstance(c, list):
            return "".join(res(x) for x in c)
        if "text" in c:
            return c["text"] + "".join(res(x) for x in c.get("extra", []))
        k = c.get("translate", "")
        s = lang.get(k) or c.get("fallback") or (pretty(k) if re.match(r"^(item|block|entity|biome)\.", k) else k)
        args = [res(x) for x in c.get("with", [])]
        n = [0]

        def sub(m):
            if m.group(0) == "%%":
                return "%"
            if m.group(1):
                i = int(m.group(1)) - 1
            else:
                i = n[0]
                n[0] += 1
            return args[i] if i < len(args) else ""
        return re.sub(r"%(?:(\d+)\$)?s|%%", sub, s)

    base = glob.glob(os.path.join(OUT, r, "data", "tonsofadv", "advancement*"))[0]
    advs = {}
    for f in glob.glob(base + "/**/*.json", recursive=True):
        a = json.load(open(f, encoding="utf-8"))
        d = a.get("display", {})
        advs[os.path.relpath(f, base)[:-5].replace(os.sep, "/")] = {"j": a, "t": res(d.get("title")), "d": res(d.get("description"))}
    b = json.dumps({"version": v, "folder": os.path.basename(base), "advs": advs}, ensure_ascii=False, separators=(",", ":")).encode()
    open(os.path.join(DST, f"data-{v}.gz.b64.txt"), "w").write(base64.b64encode(gzip.compress(b, 9)).decode())
    print(v, len(advs))
