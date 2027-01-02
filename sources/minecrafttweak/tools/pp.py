"""master の条件（//#if など）を、ある版の値で展開する。gen.py と検証で使う。"""
import re

def make_env(t):
    env = {'FABRIC': t['loader'] == 'fabric', 'FORGE': t['loader'] == 'forge', 'NEOFORGE': t['loader'] == 'neoforge',
           'MC': t['mc_code'], 'JAVA': t.get('java', 21)}
    for k, v in t.get('flags', {}).items():
        env[k] = v
    # NEO21: 1.20.5 からの NeoForge（独自のイベントや通信）。FORGELIKE: Forge と、Forge とほぼ同じ書き方の NeoForge 1.20.4
    env['NEO21'] = env['NEOFORGE'] and env['MC'] >= 12005
    env['FORGELIKE'] = (env['FORGE'] and env['MC'] >= 11300) or (env['NEOFORGE'] and env['MC'] < 12005)
    # SPAWN_MIXIN: 自然スポーンのイベントがない版（Fabric と、MobSpawnEvent より前の Forge）は mixin で見る
    env['FEB7'] = env['FORGE'] and env['MC'] >= 12106
    env['SPAWN_MIXIN'] = env['FABRIC'] or (env['FORGE'] and env['MC'] < 11904)
    # LEGACY: 1.12.2（名前も仕組みも別物なので、master-legacy/ のファイルで大部分を置きかえる）
    env['LEGACY'] = env['FORGE'] and env['MC'] < 11300
    # MENTION: メンション（旧 Mention Mod）を入れる版。ゑるきが選んだ大事な版（Forge 1.18.2・1.20.1、NeoForge 1.21.1）だけ
    env['MENTION'] = (env['FORGE'] and env['MC'] in (11802, 12001)) or (env['NEOFORGE'] and env['MC'] == 12101)
    # DICE_FX: BCDice で振ったダイスを投げる見た目（今は NeoForge 1.21.1 だけ。beta で試している）
    # 1.18.2〜1.21.8（Fabric 1.18.2 と 1.12.2 を除く）
    env['DICE_FX'] = (not env['LEGACY']) and 11802 <= env['MC'] <= 12108 and not (env['FABRIC'] and env['MC'] < 11900)
    # caramelChat の入力の手当て（NeoForge 1.21.1 だけ。caramelChat の中身に合わせているため）
    env['CARAMEL_NEO'] = env['NEOFORGE'] and env['MC'] == 12101
    # CHATX: チャットの追加機能（右クリックメニュー・選んでコピー・削除・リンク・コマンド・太字など。MC 1.19.2〜1.21.8 と Fabric 26.4 以降）
    # 26.4 の Fabric にも入れた（26.x は入力イベントの形・描く仕組み・権限の書き方が変わったので、master に 26.x 用の分かれ道がある）
    env['CHATX'] = ((not env['LEGACY']) and 11902 <= env['MC'] <= 12108) or (env['FABRIC'] and env['MC'] >= 260400)
    # STREAMER: 配信者モード（名前・スキンの置きかえ、IP を隠す）。1.19.2〜1.21.8 で作って beta で試している
    env['STREAMER'] = (not env['LEGACY']) and 11902 <= env['MC'] <= 12108
    # VOICE: チャットの読み上げ（VOICEVOX と互換ソフト）。まず NeoForge 1.21.1 だけで作って beta で試している
    env['VOICE'] = env['NEO21'] and env['MC'] == 12101
    # SAVESCREEN: ワールドの保存画面（作業の表示・もう一度保存・強制終了）。まず NeoForge 1.21.1 だけで beta で試している
    env['SAVESCREEN'] = env['NEO21'] and env['MC'] == 12101
    # FTBB: FTB Backups 2 のバックアップから戻す（ワールド・読み込めなかったチャンク）。FTB Backups 2 がある 1.18.2〜1.21.5
    env['FTBB'] = (not env['LEGACY']) and 11802 <= env['MC'] <= 12105
    # TOAST: コンパクトなトースト（旧 Compact Toasts を統合）。まず NeoForge 1.21.1 だけで beta で試している
    env['TOAST'] = env['NEO21'] and env['MC'] == 12101
    # RESTART: 再起動の予告と自動の再接続。まず NeoForge 1.21.1 だけで beta で試している
    env['RESTART'] = env['NEO21'] and env['MC'] == 12101
    # AFK: AFKモード（待機 → 当たり判定なし）。まず NeoForge 1.21.1 だけで beta で試している
    env['AFK'] = env['NEO21'] and env['MC'] == 12101
    # OPLEVEL: /op のレベル指定  LISTREFRESH: サーバーの一覧の自動更新（どちらも、まず NeoForge 1.21.1 だけ）
    env['OPLEVEL'] = env['NEO21'] and env['MC'] == 12101
    # EASYSET: /gamerule で server.properties の設定を変える
    env['EASYSET'] = env['NEO21'] and env['MC'] == 12101
    env['LISTREFRESH'] = env['NEO21'] and env['MC'] == 12101
    # XMAS: クリスマスのイースターエッグを 12/31 まで（表示しない機能 #1。まず NeoForge 1.21.1 だけ）
    # TEXTRA: 日本語がないmodを TexTra で翻訳（まず NeoForge 1.21.1 だけ）
    env['TEXTRA'] = env['NEO21'] and env['MC'] == 12101
    env['XMAS'] = env['NEO21'] and env['MC'] == 12101
    # EXITFIX: 停止後に残るサーバーのプロセスを終了させる（表示しない機能 #4。まず NeoForge 1.21.1 だけ）
    env['EXITFIX'] = env['NEO21'] and env['MC'] == 12101
    # AUTOTPS: TPSの自動調整。速さを変える仕組み（/tick rate）がある 1.20.3 以降
    env['AUTOTPS'] = env['MC'] >= 12004
    # PICKPRIO: アイテムを拾う優先（まず NeoForge 1.21.1 だけ）
    env['PICKPRIO'] = env['NEO21'] and env['MC'] == 12101
    return env

def ev(expr, env, where):
    try:
        return bool(eval(expr, {'__builtins__': {}}, env))
    except Exception as e:
        raise SystemExit(f'{where}: bad condition "{expr}": {e}')

def process(text, env, where=''):
    """None を返したら、そのファイルはこの版には入れない。"""
    lines = text.splitlines(keepends=True)
    if lines and lines[0].lstrip().startswith('//#file-if '):
        if not ev(lines[0].strip()[len('//#file-if '):], env, where):
            return None
        lines = lines[1:]
    out, stack, active = [], [], True
    for n, line in enumerate(lines, 1):
        s = line.strip()
        if s.startswith('//#if '):
            c = ev(s[6:], env, f'{where}:{n}')
            stack.append([active, c])
            active = active and c
        elif s.startswith('//#elif '):
            if not stack:
                raise SystemExit(f'{where}:{n}: elif without if')
            parent, taken = stack[-1]
            c = (not taken) and ev(s[8:], env, f'{where}:{n}')
            active = parent and c
            stack[-1][1] = taken or c
        elif s == '//#else':
            if not stack:
                raise SystemExit(f'{where}:{n}: else without if')
            parent, taken = stack[-1]
            active = parent and not taken
            stack[-1][1] = True
        elif s == '//#endif':
            if not stack:
                raise SystemExit(f'{where}:{n}: endif without if')
            active = stack.pop()[0]
        elif active:
            out.append(line)
    if stack:
        raise SystemExit(f'{where}: missing //#endif')
    return ''.join(out)
