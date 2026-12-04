"""master（全部の版のもとのソース）から、版ごとのフォルダ（neoforge-1.21.1/ など）を作る。

使い方: python3 tools/gen.py            … targets.json の全部の版
        python3 tools/gen.py fabric-1.20.1 forge-1.20.1 … 指定した版だけ

master の書き方:
  //#if 条件 / //#elif 条件 / //#else / //#endif … 版によって入れる行を変える（行ごと消える）
  1行目の //#file-if 条件 … 条件に合わない版にはそのファイルを入れない
  条件は Python の式。使える名前: FABRIC FORGE NEOFORGE MC（1.21.1 → 12101、26.1.2 → 260102）JAVA と、targets.json の flags
  @@名前@@ … targets.json の vars（と JAVA, MC_VERSION）に置きかわる
  targets.json の rules … 条件に合う版の .java に、正規表現の置きかえ（名前が変わったクラスなど）をかける
"""
import json, os, re, shutil, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from pp import process, make_env

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
MASTER = os.path.join(ROOT, 'master')
CONF = json.load(open(os.path.join(HERE, 'targets.json'), encoding='utf-8'))
WRAPPER = os.path.join(HERE, 'wrapper')


def mc_code(v):
    p = [int(x) for x in v.split('.')] + [0, 0]
    return p[0] * 10000 + p[1] * 100 + p[2]


def gen(t):
    t = dict(t)
    t['mc_code'] = mc_code(t['mc'])
    env = make_env(t)
    out = os.path.join(ROOT, t['id'])
    if os.path.isdir(out):
        shutil.rmtree(out)
    rules = []
    for r in CONF.get('rules', []):
        if eval(r['if'], {'__builtins__': {}}, env):
            rules += [(re.compile(a), b) for a, b in r['java']]
    tvars = dict(CONF.get('vars', {}))
    tvars.update(t.get('vars', {}))
    tvars.setdefault('JAVA', str(t['java']))
    tvars.setdefault('MC_VERSION', t['mc'])
    count = 0
    for dp, dn, fn in os.walk(MASTER):
        for f in fn:
            src = os.path.join(dp, f)
            rel = os.path.relpath(src, MASTER)
            text = process(open(src, encoding='utf-8').read(), env, rel)
            if text is None:
                continue
            if rel.endswith('.java'):
                for pat, rep in rules:
                    text = pat.sub(rep, text)
            text = re.sub(r'@@([A-Z_]+)@@', lambda m: str(tvars.get(m.group(1), m.group(0))), text)
            dst = os.path.join(out, rel)
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            open(dst, 'w', encoding='utf-8').write(text)
            count += 1
    props = dict(CONF['common_props'])
    props['mod_version'] = CONF['mod_version']
    props['minecraft_version'] = t['mc']
    props.update(t.get('props', {}))
    with open(os.path.join(out, 'gradle.properties'), 'w', encoding='utf-8') as fp:
        fp.write('# tools/gen.py で作ったファイル（直すときは tools/targets.json を直す）\n')
        for k, v in props.items():
            fp.write(f'{k}={v}\n')
    if t.get('gradle'):
        os.makedirs(os.path.join(out, 'gradle', 'wrapper'), exist_ok=True)
        shutil.copy(os.path.join(WRAPPER, 'gradle-wrapper.jar'), os.path.join(out, 'gradle', 'wrapper'))
        for g in ('gradlew', 'gradlew.bat'):
            shutil.copy(os.path.join(WRAPPER, g), out)
        os.chmod(os.path.join(out, 'gradlew'), 0o755)
        with open(os.path.join(out, 'gradle', 'wrapper', 'gradle-wrapper.properties'), 'w') as fp:
            fp.write('distributionBase=GRADLE_USER_HOME\ndistributionPath=wrapper/dists\n'
                     f'distributionUrl=https\\://services.gradle.org/distributions/gradle-{t["gradle"]}-bin.zip\n'
                     'networkTimeout=10000\nvalidateDistributionUrl=true\nzipStoreBase=GRADLE_USER_HOME\nzipStorePath=wrapper/dists\n')
    lic = os.path.join(ROOT, '..', '..', 'LICENSE')
    if os.path.isfile(lic):
        shutil.copy(lic, os.path.join(out, 'LICENSE'))
    return count


if __name__ == '__main__':
    want = set(sys.argv[1:])
    for t in CONF['targets']:
        if not want or t['id'] in want:
            print(t['id'], gen(t), 'files')
