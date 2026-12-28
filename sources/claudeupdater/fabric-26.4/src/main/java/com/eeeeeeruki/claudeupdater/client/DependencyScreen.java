package com.eeeeeeruki.claudeupdater.client;

import com.eeeeeeruki.claudeupdater.core.UpdateCandidate;
import com.eeeeeeruki.claudeupdater.core.UpdaterCore;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shown before anything is put in place, when the chosen mods need other mods that are not there.
 * Mods in the library or on Modrinth can be downloaded together (selected by default); the others can have
 * their name copied or a search page opened. The chosen mods are only installed once the player decides.
 */
public class DependencyScreen extends BaseScreen {
    /** What the player decided: install (with the required mods that were fetched) or cancel everything. */
    public interface Decision {
        void done(List<UpdateCandidate> extra, boolean install);
    }

    private enum Mode { LIST, DOWNLOADING }

    private static final int ROW_W = 320;
    private static final int ROW_H = 22;
    private static final int TOP = 56;
    private static final int SMALL = 48;

    /** One row: a mod that can be downloaded, or a mod the player has to get elsewhere. */
    private static final class Row {
        final UpdateCandidate offer;
        final UpdaterCore.MissingDeps.External external;

        Row(UpdateCandidate offer, UpdaterCore.MissingDeps.External external) {
            this.offer = offer;
            this.external = external;
        }
    }

    /** The screen the install started from (the update or install screen); every follow-up screen goes back to it. */
    private final Object origin;
    private final UpdaterCore.MissingDeps deps;
    /** Everything in this install so far (the chosen mods and required mods already fetched). */
    private final List<UpdateCandidate> batch;
    /** Required mods fetched on earlier dependency screens of the same install. */
    private final List<UpdateCandidate> extra;
    /** Mod IDs already offered, so a mod that was turned down is not asked about again. */
    private final Set<String> asked;
    private final Decision decision;
    private final List<Row> rowsData = new ArrayList<>();
    private volatile Mode mode = Mode.LIST;
    private volatile boolean fetchedAll;
    private volatile UpdaterCore.MissingDeps next;
    private volatile boolean needRebuild;
    private int page;
    private final Map<UiButton, UpdateCandidate> rows = new LinkedHashMap<>();
    private UiButton mainButton;

    public DependencyScreen(Object parent, UpdaterCore.MissingDeps deps, List<UpdateCandidate> batch, Decision decision) {
        this(parent, deps, batch, new ArrayList<>(), new HashSet<>(), decision);
    }

    private DependencyScreen(Object parent, UpdaterCore.MissingDeps deps, List<UpdateCandidate> batch,
                             List<UpdateCandidate> extra, Set<String> asked, Decision decision) {
        super("必要なMOD", parent);
        this.origin = parent;
        this.deps = deps;
        this.batch = batch;
        this.extra = extra;
        this.asked = asked;
        this.decision = decision;
        for (UpdateCandidate c : deps.library) {
            rowsData.add(new Row(c, null));
            asked.add(c.id);
        }
        for (UpdaterCore.MissingDeps.External x : deps.external) {
            rowsData.add(new Row(null, x));
            asked.add(x.id());
        }
    }

    /** Rows get room for a line underneath when a mod that is not available has a note about Modrinth. */
    private int rowH() {
        return deps.external.stream().anyMatch(x -> x.note() != null) ? 34 : ROW_H;
    }

    @Override
    protected void build() {
        rows.clear();
        mainButton = null;
        int x = w() / 2 - ROW_W / 2;
        int by = h() - 28;

        int perPage = perPage();
        int pages = Math.max(1, (rowsData.size() + perPage - 1) / perPage);
        if (page >= pages) page = pages - 1;
        for (int i = page * perPage; i < Math.min(rowsData.size(), (page + 1) * perPage); i++) {
            Row r = rowsData.get(i);
            int y = TOP + (i - page * perPage) * rowH();
            if (r.offer != null) {
                UpdateCandidate c = r.offer;
                UiButton b = button(offerLabel(c), x, y, ROW_W, offerTooltip(c), btn -> {
                    if (mode != Mode.LIST) return;
                    c.selected = !c.selected;
                    btn.label(offerLabel(c));
                    if (mainButton != null) mainButton.active(anySelected());
                });
                rows.put(b, c);
            } else {
                UpdaterCore.MissingDeps.External ext = r.external;
                button(ext.name() + "   §7" + ext.neededBy() + " に必要", x, y, ROW_W - SMALL * 2 - 4,
                        ext.name() + "（MOD ID: " + ext.id() + "）\nMODライブラリにも Modrinth にもないので、自分で入れてください。",
                        b -> {
                        }).active(false);
                button("コピー", x + ROW_W - SMALL * 2 - 2, y, SMALL, "「" + ext.name() + "」をクリップボードにコピーします", b -> {
                    copy(ext.name());
                    b.label("§aコピー済");
                });
                button("開く", x + ROW_W - SMALL, y, SMALL, "「" + ext.name() + "」を探すページを開きます", b -> openUrl(ext.url()));
            }
        }
        if (pages > 1) {
            int py = TOP + perPage * rowH() + 2;
            button("◀", x, py, 20, null, b -> { page--; rebuild(); }).active(page > 0);
            button("▶", x + ROW_W - 20, py, 20, null, b -> { page++; rebuild(); }).active(page < pages - 1);
        }

        if (mode != Mode.LIST) return; // DOWNLOADING: no buttons, the rows show progress
        if (!deps.library.isEmpty()) {
            mainButton = button("選んだMODも一緒に入れる", w() / 2 - 155, by - 24, 310, null, b -> startDownload());
            mainButton.active(anySelected());
            button("必要なMODなしで入れる", w() / 2 - 155, by, 150,
                    "必要なMODが無いと、ゲームが起動しないことがあります。", b -> finish(true));
        } else {
            button("このまま入れる", w() / 2 - 155, by, 150,
                    "必要なMODは、あとで自分で入れてください。\n入れないと、ゲームが起動しないことがあります。", b -> finish(true));
        }
        button("やめる", w() / 2 + 5, by, 150, "何も入れずに、MODを選ぶ画面に戻ります。", b -> finish(false));
    }

    private int perPage() {
        int bottom = h() - 28 - 24 - 6; // keep room for the two button rows
        return Math.max(1, (bottom - TOP - ROW_H) / rowH());
    }

    private boolean anySelected() {
        return deps.library.stream().anyMatch(c -> c.selected);
    }

    private void startDownload() {
        mode = Mode.DOWNLOADING;
        rebuild();
        Thread t = new Thread(() -> {
            List<UpdateCandidate> chosen = new ArrayList<>();
            for (UpdateCandidate c : deps.library) if (c.selected) chosen.add(c);
            UpdaterCore.fetchAll(chosen);
            for (UpdateCandidate c : chosen) if (c.fetched) extra.add(c);
            // what the newly fetched mods need in turn (anything asked about already is left out)
            List<UpdateCandidate> all = new ArrayList<>(batch);
            all.addAll(extra);
            UpdaterCore.MissingDeps more = UpdaterCore.missingDeps(all);
            more.library.removeIf(c -> asked.contains(c.id));
            more.external.removeIf(x -> asked.contains(x.id()));
            next = more;
            fetchedAll = true;
        }, "ClaudeUpdater-Dependencies");
        t.setDaemon(true);
        t.start();
    }

    private void finish(boolean install) {
        if (!install) {
            UpdaterCore.discard(extra);
            UpdaterCore.discard(deps.library);
        }
        decision.done(new ArrayList<>(extra), install);
    }

    private String offerLabel(UpdateCandidate c) {
        String ver = "v" + c.release.version;
        String from = "§8（" + c.source + "）";
        if (mode == Mode.LIST) return (c.selected ? "☑ " : "☐ ") + c.name + " " + from + "  §7" + c.neededBy + " に必要";
        if (!c.selected) return "§7" + c.name + "   入れません";
        String s;
        switch (c.state) {
            case WAITING: s = "§7待機中"; break;
            case DOWNLOADING: s = "§eダウンロード中…"; break;
            case READY: case DONE: s = "§aダウンロードしました"; break;
            default: s = "§c失敗しました"; break;
        }
        return c.name + "   " + ver + "   " + s;
    }

    private String offerTooltip(UpdateCandidate c) {
        StringBuilder sb = new StringBuilder();
        sb.append(c.name).append(" v").append(c.release.version).append("\n§7").append(c.neededBy).append(" を動かすのに必要です");
        sb.append("\n§7").append("Modrinth".equals(c.source) ? "Modrinth からダウンロードします" : "MODライブラリからダウンロードします");
        if (c.summary != null && !c.summary.trim().isEmpty()) sb.append("\n§f").append(c.summary);
        sb.append("\n§8").append(c.release.fileName);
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
        if (fetchedAll) {
            fetchedAll = false;
            UpdaterCore.MissingDeps more = next;
            if (more != null && !more.isEmpty()) {
                show(new DependencyScreen(origin, more, batch, extra, asked, decision));
            } else {
                finish(true);
            }
            return;
        }
        if (mode != Mode.LIST) {
            for (Map.Entry<UiButton, UpdateCandidate> e : rows.entrySet()) {
                e.getKey().label(offerLabel(e.getValue()));
                e.getKey().tooltip(offerTooltip(e.getValue()));
            }
        }
    }

    @Override
    protected void draw() {
        centered("必要なMOD", 14, 0xFFFFFF);
        String l1;
        String l2;
        if (mode == Mode.DOWNLOADING) {
            l1 = "必要なMODをダウンロードしています…";
            l2 = null;
        } else {
            l1 = "§e選んだMODを動かすには、ほかのMODも必要です。§rまだ何も入れていません。";
            if (!deps.library.isEmpty()) {
                l2 = deps.external.isEmpty() ? "MODライブラリか Modrinth にあるので、一緒に入れるのがおすすめです。"
                        : "チェックしたMODは一緒に入れられます。ほかのMODは自分で入れてください。";
            } else {
                l2 = "MODライブラリにも Modrinth にもないので、名前をコピーするか「開く」で探して入れてください。";
            }
        }
        centered(l1, 30, 0xCCCCCC);
        if (l2 != null) centered(l2, 42, 0x999999);

        int perPage = perPage();
        int pages = Math.max(1, (rowsData.size() + perPage - 1) / perPage);
        if (pages > 1) centered((page + 1) + " / " + pages, TOP + perPage * rowH() + 8, 0xAAAAAA);
        // under each mod that cannot be downloaded here: what Modrinth said
        for (int i = page * perPage; i < Math.min(rowsData.size(), (page + 1) * perPage); i++) {
            Row r = rowsData.get(i);
            if (r.external == null || r.external.note() == null) continue;
            int y = TOP + (i - page * perPage) * rowH() + 23;
            centered(r.external.note(), y, 0xFFFFFF);
        }
    }

    @Override
    protected boolean canClose() {
        return mode != Mode.DOWNLOADING;
    }

    @Override
    protected void back() {
        finish(false); // Esc = cancel, nothing is installed
    }
}
