package com.eeeeeeruki.claudeupdater.client;

import com.eeeeeeruki.claudeupdater.core.UpdateCandidate;
import com.eeeeeeruki.claudeupdater.core.UpdaterCore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lists the mods that have a newer version, lets the player pick which to download, and shows progress.
 * Written against {@link BaseScreen} only, so it is the same on every game version.
 */
public class UpdateScreen extends BaseScreen {
    private enum Mode { CHECKING, NOTHING, LIST, DOWNLOADING, CONFIRM, FINISHED }

    private static final int ROW_W = 320;
    private static final int ROW_H = 22;
    private static final int TOP = 56;

    private final boolean manual; // opened by hand: hidden mods are listed too
    private volatile List<UpdateCandidate> list;
    private volatile Mode mode;
    private volatile String error;
    private volatile int waiting;
    private volatile boolean needRebuild;
    private int page;
    private final Map<UiButton, UpdateCandidate> rows = new LinkedHashMap<>();
    private UiButton mainButton;
    /** Required mods the chosen jars need; asked about before anything is put in place. */
    private volatile UpdaterCore.MissingDeps deps;
    private boolean depsShown;

    /** Shows the result of the startup check. */
    public UpdateScreen(Object parent, List<UpdateCandidate> found) {
        super("MODの更新", parent);
        this.manual = false;
        this.list = new ArrayList<>(found);
        this.mode = Mode.LIST;
    }

    /** Checks again right now (opened by hand). */
    public UpdateScreen(Object parent) {
        super("MODの更新", parent);
        this.manual = true;
        this.list = new ArrayList<>();
        this.mode = Mode.CHECKING;
        Thread t = new Thread(() -> {
            try {
                list = new ArrayList<>(UpdaterCore.check(UpdaterCore.installed(), true));
            } catch (Exception e) {
                error = e.getMessage() == null ? e.toString() : e.getMessage();
                list = new ArrayList<>();
            }
            waiting = UpdaterCore.waitingCount();
            mode = list.isEmpty() ? Mode.NOTHING : Mode.LIST;
            needRebuild = true;
        }, "ClaudeUpdater-Recheck");
        t.setDaemon(true);
        t.start();
    }

    @Override
    protected void build() {
        rows.clear();
        mainButton = null;
        int x = w() / 2 - ROW_W / 2;
        int by = h() - 28;

        if (mode == Mode.CHECKING || mode == Mode.NOTHING) {
            button(mode == Mode.CHECKING ? "戻る" : "閉じる", w() / 2 - 75, by, 150, null, b -> back());
            return;
        }

        int perPage = perPage();
        int pages = Math.max(1, (list.size() + perPage - 1) / perPage);
        if (page >= pages) page = pages - 1;
        for (int i = page * perPage; i < Math.min(list.size(), (page + 1) * perPage); i++) {
            UpdateCandidate c = list.get(i);
            int y = TOP + (i - page * perPage) * ROW_H;
            UiButton b = button(rowLabel(c), x, y, ROW_W, tooltip(c), btn -> {
                if (mode != Mode.LIST) return;
                c.selected = !c.selected;
                btn.label(rowLabel(c));
                if (mainButton != null) mainButton.active(anySelected());
            });
            rows.put(b, c);
        }
        if (pages > 1) {
            int py = TOP + perPage * ROW_H + 2;
            button("◀", x, py, 20, null, b -> { page--; rebuild(); }).active(page > 0);
            button("▶", x + ROW_W - 20, py, 20, null, b -> { page++; rebuild(); }).active(page < pages - 1);
        }

        if (mode == Mode.LIST) {
            mainButton = button("選んだMODを更新", w() / 2 - 155, by, 150, null, b -> startDownload());
            mainButton.active(anySelected());
            button("今回は更新しない", w() / 2 + 5, by, 150, null, b -> back());
            if (!manual) {
                button("二度と表示しない", w() / 2 - 155, by - 24, 310,
                        "ここにあるMODの更新は、起動時に二度と表示しません。\n"
                                + "あとから新しく入れたMODに更新があるときは、そのMODだけが表示されます。\n"
                                + "§7" + ClientHooks.shortcutHint() + "から、いつでも確認できます。",
                        b -> hideAll());
            } else if (list.stream().anyMatch(UpdaterCore::isHidden)) {
                button("起動時にまた表示する", w() / 2 - 155, by - 24, 310,
                        "「二度と表示しない」にしたMODを、起動時の更新画面にまた表示します。", b -> unhideAll());
            }
        } else if (mode == Mode.FINISHED) {
            boolean any = list.stream().anyMatch(c -> c.state == UpdateCandidate.State.DONE);
            if (any && !inWorld()) {
                button("適用して再起動", w() / 2 - 155, by, 150, UpdaterCore.canRestart()
                                ? "ゲームを一度閉じて新しい版に入れ替え、そのままもう一度起動します。"
                                : "ゲームを一度閉じて新しい版に入れ替えます。\n§7このランチャーでは自動で起動し直せないので、入れ替えのあとで起動してください。",
                        b -> {
                            UpdaterCore.requestRestart();
                            stopGame();
                        });
                button("あとで（終了時に入れ替え）", w() / 2 + 5, by, 150, null, b -> back());
            } else {
                button("閉じる", w() / 2 - 75, by, 150, null, b -> back());
            }
        }
        // DOWNLOADING: no buttons, the rows show progress
    }

    private int perPage() {
        int bottom = h() - 28 - 24 - 6; // keep room for the two button rows
        return Math.max(1, (bottom - TOP - ROW_H) / ROW_H);
    }

    private boolean anySelected() {
        return list.stream().anyMatch(c -> c.selected);
    }

    private void startDownload() {
        mode = Mode.DOWNLOADING;
        rebuild();
        Thread t = new Thread(() -> {
            // fetch first, so the required mods can be asked about before anything is put in place
            UpdaterCore.fetchAll(list);
            UpdaterCore.MissingDeps d = UpdaterCore.missingDeps(list);
            if (d.isEmpty()) {
                UpdaterCore.commitAll(list);
                mode = Mode.FINISHED;
            } else {
                deps = d;
                mode = Mode.CONFIRM;
            }
            needRebuild = true;
        }, "ClaudeUpdater-Download");
        t.setDaemon(true);
        t.start();
    }

    /** Back from the dependency screen. */
    private void onDecision(List<UpdateCandidate> extra, boolean install) {
        if (install) {
            List<UpdateCandidate> all = new ArrayList<>(list);
            all.addAll(extra); // shown in the finished list too
            list = all;
            mode = Mode.DOWNLOADING;
            Thread t = new Thread(() -> {
                UpdaterCore.commitAll(list);
                mode = Mode.FINISHED;
                needRebuild = true;
            }, "ClaudeUpdater-Download-Commit");
            t.setDaemon(true);
            t.start();
        } else {
            UpdaterCore.discard(list);
            for (UpdateCandidate c : list) {
                if (c.state == UpdateCandidate.State.FAILED) c.state = UpdateCandidate.State.WAITING;
                c.error = null;
            }
            mode = Mode.LIST;
        }
        deps = null;
        depsShown = false;
        show(this);
    }

    private void hideAll() {
        UpdaterCore.hide(list);
        back();
    }

    private void unhideAll() {
        UpdaterCore.unhide(list);
        rebuild();
    }

    private String rowLabel(UpdateCandidate c) {
        // required mods added from the dependency screen are new installs
        String ver = c.installed != null ? c.installed.version() + " → " + c.release.version : "v" + c.release.version + "（新しく入れる）";
        if (mode == Mode.LIST) {
            return (c.selected ? "☑ " : "☐ ") + c.name + "   " + ver
                    + (manual && UpdaterCore.isHidden(c) ? "   §8起動時は非表示" : "");
        }
        if (!c.selected) return "§7" + c.name + "   更新しません";
        return c.name + "   " + ver + "   " + stateText(c);
    }

    static String stateText(UpdateCandidate c) {
        switch (c.state) {
            case WAITING: return "§7待機中";
            case DOWNLOADING: return "§eダウンロード中…";
            case READY: return "§7確認中…";
            case DONE: return "§a完了";
            default: return "§c失敗しました";
        }
    }

    private String tooltip(UpdateCandidate c) {
        StringBuilder sb = new StringBuilder();
        sb.append(c.name).append(" ").append(c.release.version);
        if (c.release.released != null) sb.append("（").append(c.release.released).append("）");
        if (c.release.changelog != null && !c.release.changelog.trim().isEmpty()) sb.append("\n").append(c.release.changelog);
        if (c.installed != null) sb.append("\n§7今のファイル: ").append(c.installed.jar().getFileName());
        if (c.error != null) sb.append("\n§c").append(c.error);
        return sb.toString();
    }

    @Override
    protected void update() {
        if (needRebuild) {
            needRebuild = false;
            rebuild();
            return;
        }
        if (mode == Mode.CONFIRM && !depsShown && deps != null) {
            depsShown = true;
            show(new DependencyScreen(this, deps, list, this::onDecision));
            return;
        }
        if (mode == Mode.DOWNLOADING || mode == Mode.CONFIRM || mode == Mode.FINISHED) {
            for (Map.Entry<UiButton, UpdateCandidate> e : rows.entrySet()) {
                e.getKey().label(rowLabel(e.getValue()));
                e.getKey().tooltip(tooltip(e.getValue()));
            }
        }
    }

    @Override
    protected void draw() {
        centered("MODの更新", 14, 0xFFFFFF);
        String l1;
        String l2 = null;
        switch (mode) {
            case CHECKING:
                l1 = "新しい版があるか確認しています…";
                break;
            case NOTHING:
                if (error != null) {
                    l1 = "§c確認できませんでした: " + error;
                } else if (waiting > 0) {
                    l1 = "ほかに新しい版はありません。";
                    l2 = "ダウンロード済みのMOD（" + waiting + "個）は、ゲームを終了したときに新しい版に入れ替わります。";
                } else {
                    l1 = "すべてのMODが最新です。";
                }
                break;
            case LIST:
                l1 = "新しい版が見つかりました。更新するMODを選んでください。";
                l2 = "入れ替えはゲームを終了したあとに行われ、次の起動から新しい版になります。";
                break;
            case DOWNLOADING:
                l1 = "ダウンロードしています…";
                break;
            case CONFIRM:
                l1 = "必要なMODを確かめています…";
                break;
            default:
                boolean ok = list.stream().anyMatch(c -> c.state == UpdateCandidate.State.DONE);
                if (ok && inWorld()) l2 = "ワールドから出て、この画面の「適用して再起動」を押すと入れ替わります。";
                l1 = ok ? "ダウンロードが終わりました。「適用して再起動」を押すと新しい版に入れ替わります。"
                        : "ダウンロードできませんでした。カーソルを合わせると理由が表示されます。";
                break;
        }
        centered(l1, 30, 0xCCCCCC);
        if (l2 != null) centered(l2, 42, 0x999999);

        if (mode != Mode.CHECKING && mode != Mode.NOTHING) {
            int perPage = perPage();
            int pages = Math.max(1, (list.size() + perPage - 1) / perPage);
            if (pages > 1) centered((page + 1) + " / " + pages, TOP + perPage * ROW_H + 8, 0xAAAAAA);
        }
    }

    @Override
    protected boolean canClose() {
        return mode != Mode.DOWNLOADING && mode != Mode.CONFIRM;
    }
}
