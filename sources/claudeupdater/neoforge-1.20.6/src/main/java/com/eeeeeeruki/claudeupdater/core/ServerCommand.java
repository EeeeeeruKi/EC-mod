package com.eeeeeeruki.claudeupdater.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * What the /update command does, without anything from the game or the loader (each version's command class only
 * turns the lines into chat messages and asks this class for the suggestions).
 *
 * <pre>
 * /update                 how to use it
 * /update all             download every update
 * /update &lt;mod&gt;           every version that can be downloaded, the installed one marked 導入済み
 * /update &lt;mod&gt; &lt;version&gt; download that version (older ones too); swapped when the server stops
 * </pre>
 *
 * Lines use the § colour codes, which every game version shows.
 */
public final class ServerCommand {
    private ServerCommand() {
    }

    /** Where the lines go (the command class sends them as chat messages on the server thread). */
    public interface Out {
        void send(String line);
    }

    private static final String P = "§6[Claude MOD Updater] §r";
    private static final AtomicBoolean busy = new AtomicBoolean();

    public static void help(Out out) {
        out.send(P + "§fMODの更新");
        out.send("§b  /update all §7… 新しい版があるMODを、すべてダウンロードします");
        out.send("§b  /update <MOD> §7… ダウンロードできる版を表示します（今入っている版には「導入済み」と出ます）");
        out.send("§b  /update <MOD> <版> §7… その版をダウンロードします（古い版に戻すこともできます）");
        out.send("§7  ダウンロードしたMODは、サーバーを止めたときに入れ替わります。");
    }

    /** /update all */
    public static void all(Out out) {
        run(out, () -> {
            Map<String, String> waitingBefore = UpdaterCore.waitingFiles();
            List<UpdateCandidate> list = UpdaterCore.check(UpdaterCore.installed(), true);
            if (list.isEmpty()) {
                int w = Apply.read(UpdaterCore.env().pendingFile()).size();
                out.send(P + "§aダウンロードする新しい版はありません。" + (w > 0 ? "§7（" + w + " 個のMODが、最新版をダウンロード済みで入れ替え待ちです。サーバーを止めると入れ替わります）" : "すべて最新です。"));
                return;
            }
            out.send(P + "§f新しい版があるMODが " + list.size() + " 個あります。ダウンロードします…");
            List<UpdateCandidate> done = new ArrayList<>();
            for (UpdateCandidate c : list) {
                c.selected = true;
                if (UpdaterCore.fetch(c)) UpdaterCore.commit(c);
                if (c.state == UpdateCandidate.State.DONE) {
                    done.add(c);
                    out.send("§a  " + c.name + " " + c.installed.version() + " → " + c.release.version
                            + (waitingBefore.containsKey(c.id) ? " §7（入れ替え待ちだった古い版と差し替えました）" : ""));
                } else {
                    out.send("§c  " + c.name + " をダウンロードできませんでした: " + c.error);
                }
            }
            finish(out, done);
        });
    }

    /** /update <mod> [version] */
    public static void pick(Out out, String modArg, String versionArg) {
        run(out, () -> {
            ModIndex index = UpdaterCore.fetchIndex();
            String id = modArg.toLowerCase(Locale.ROOT);
            ModIndex.ModEntry entry = index.mods.get(id);
            List<ModIndex.Release> list = releases(entry);
            InstalledMod inst = installed(id);
            if (list.isEmpty()) {
                out.send(P + "§c「" + modArg + "」は、MODライブラリにありません（この Minecraft とローダー用の版がありません）。");
                return;
            }
            String name = entry.name != null && !entry.name.trim().isEmpty() ? entry.name : id;
            String waiting = waitingVersion(id, list);
            if (versionArg == null) {
                out.send(P + "§f" + name + " の版（新しい順）:");
                for (int i = 0; i < list.size(); i++) {
                    ModIndex.Release r = list.get(i);
                    StringBuilder sb = new StringBuilder("§f  ").append(label(r));
                    if (i == 0) sb.append(" §b最新");
                    if (inst != null && same(r, inst)) sb.append(" §a導入済み");
                    else if (inst == null && placed(r)) sb.append(" §a導入済み（次の起動から）");
                    else if (label(r).equals(waiting)) sb.append(" §e入れ替え待ち");
                    if (r.released != null) sb.append(" §8").append(r.released);
                    out.send(sb.toString());
                }
                boolean anyPlaced = false;
                for (ModIndex.Release r : list) anyPlaced |= placed(r);
                if (inst == null && !anyPlaced) out.send("§7  （まだ入っていません）");
                out.send("§7  /update " + id + " <版> で、その版をダウンロードします。");
                return;
            }
            ModIndex.Release chosen = null;
            for (ModIndex.Release r : list) if (label(r).equalsIgnoreCase(versionArg)) chosen = r;
            if (chosen == null) for (ModIndex.Release r : list) if (Versions.compare(r.version, versionArg) == 0) chosen = r;
            if (chosen == null) {
                out.send(P + "§c" + name + " に「" + versionArg + "」という版はありません。/update " + id + " で、ダウンロードできる版を見られます。");
                return;
            }
            if (inst != null && same(chosen, inst)) {
                if (waiting != null) {
                    cancel(id);
                    out.send(P + "§a入れ替えを取り消しました。今の " + inst.version() + " のまま使い続けます。");
                } else {
                    out.send(P + "§fその版はもう入っています（導入済み）。");
                }
                return;
            }
            if (inst == null && placed(chosen)) {
                out.send(P + "§fその版はもう mods フォルダに入っています。次にサーバーを起動したときから使えます。");
                return;
            }
            UpdateCandidate c = inst != null ? new UpdateCandidate(inst, name, chosen) : new UpdateCandidate(id, name, entry.summary, chosen);
            c.selected = true;
            if (UpdaterCore.fetch(c)) UpdaterCore.commit(c);
            if (c.state != UpdateCandidate.State.DONE) {
                out.send(P + "§c" + name + " をダウンロードできませんでした: " + c.error);
                return;
            }
            if (inst == null) {
                out.send(P + "§a" + name + " " + chosen.version + " を mods フォルダに入れました。次にサーバーを起動したときから使えます。");
            } else {
                boolean older = Versions.compare(chosen.version, inst.version()) < 0;
                out.send(P + "§a" + name + " " + chosen.version + " をダウンロードしました（" + inst.version() + " → " + chosen.version
                        + (older ? "、古い版に戻します" : "") + "）。");
            }
            List<UpdateCandidate> done = new ArrayList<>();
            done.add(c);
            finish(out, done);
        });
    }

    // ---- suggestions (from the index read at startup or by the last command; never waits for the network) ----

    /** MOD IDs: the installed ones that are in the library, and the ones that can be added. */
    public static List<String> modIds() {
        ModIndex index = UpdaterCore.lastIndex;
        List<String> out = new ArrayList<>();
        if (index == null) {
            prefetch();
            return out;
        }
        for (Map.Entry<String, ModIndex.ModEntry> e : index.mods.entrySet()) {
            if (!releases(e.getValue()).isEmpty()) out.add(e.getKey());
        }
        return out;
    }

    /** {version, tooltip or null} for every downloadable version of a mod, newest first. */
    public static List<String[]> versions(String modArg) {
        ModIndex index = UpdaterCore.lastIndex;
        List<String[]> out = new ArrayList<>();
        if (index == null) {
            prefetch();
            return out;
        }
        String id = modArg.toLowerCase(Locale.ROOT);
        List<ModIndex.Release> list = releases(index.mods.get(id));
        InstalledMod inst = installed(id);
        String waiting = waitingVersion(id, list);
        for (int i = 0; i < list.size(); i++) {
            ModIndex.Release r = list.get(i);
            String tip = (inst != null && same(r, inst)) || (inst == null && placed(r)) ? "導入済み" : label(r).equals(waiting) ? "入れ替え待ち" : i == 0 ? "最新" : null;
            out.add(new String[]{label(r), tip});
        }
        return out;
    }

    // ---- inside ---------------------------------------------------------------------------------------------

    private interface Job {
        void run() throws Exception;
    }

    private static void run(Out out, Job job) {
        if (!busy.compareAndSet(false, true)) {
            out.send(P + "§cいまダウンロード中です。終わるまで待ってください。");
            return;
        }
        Thread t = new Thread(() -> {
            try {
                job.run();
            } catch (Exception e) {
                out.send(P + "§c更新を確認できませんでした: " + (e.getMessage() == null ? e.toString() : e.getMessage()));
            } finally {
                busy.set(false);
            }
        }, "ClaudeUpdater-Command");
        t.setDaemon(true);
        t.start();
    }

    private static void prefetch() {
        if (busy.get()) return;
        Thread t = new Thread(() -> {
            try {
                UpdaterCore.fetchIndex();
            } catch (Exception ignored) {
            }
        }, "ClaudeUpdater-Index");
        t.setDaemon(true);
        t.start();
    }

    private static void finish(Out out, List<UpdateCandidate> done) {
        if (done.isEmpty()) return;
        UpdaterCore.scheduleSwap();
        UpdaterCore.MissingDeps m = UpdaterCore.missingDeps(done);
        for (UpdateCandidate d : m.library) {
            out.send("§e  " + d.neededBy + " には " + d.name + " が必要です（" + d.source + "にあります。/update " + d.id + " で入れられます）。");
        }
        for (UpdaterCore.MissingDeps.External x : m.external) {
            out.send("§e  " + x.neededBy() + " には " + x.name() + "（" + x.id() + "）が必要です。");
        }
        boolean swap = false;
        for (UpdateCandidate c : done) swap |= c.installed != null;
        if (swap) out.send(P + "§fサーバーを止めると、新しい版に入れ替わります（次に起動したときから新しい版になります）。");
    }

    /** Usable versions of a mod for this game version and loader, newest first (one per version: the latest build). */
    private static List<ModIndex.Release> releases(ModIndex.ModEntry entry) {
        List<ModIndex.Release> out = new ArrayList<>();
        if (entry == null || entry.versions == null) return out;
        Map<String, ModIndex.Release> byVersion = new LinkedHashMap<>();
        for (ModIndex.Release r : entry.versions) {
            if (!UpdaterCore.usable(r)) continue;
            ModIndex.Release old = byVersion.get(r.version);
            if (old == null || UpdaterCore.buildOf(r) > UpdaterCore.buildOf(old)) byVersion.put(r.version, r);
        }
        out.addAll(byVersion.values());
        out.sort((a, b) -> UpdaterCore.compareRelease(b, a));
        return out;
    }

    /** Put straight into the mods folder by an install earlier (it loads on the next start). */
    private static boolean placed(ModIndex.Release r) {
        String name = UpdaterCore.fileNameOf(r);
        return name != null && Files.isRegularFile(UpdaterCore.env().modsDir().resolve(name));
    }

    private static String label(ModIndex.Release r) {
        return r.version;
    }

    private static boolean same(ModIndex.Release r, InstalledMod inst) {
        return Versions.compare(r.version, inst.version()) == 0;
    }

    private static InstalledMod installed(String id) {
        for (InstalledMod m : UpdaterCore.installed()) if (m.id().equals(id)) return m;
        return null;
    }

    /** The version downloaded and waiting for the swap (found by its file name), or null. */
    private static String waitingVersion(String id, List<ModIndex.Release> list) {
        for (Apply.Op op : Apply.read(UpdaterCore.env().pendingFile())) {
            if (!op.id().equals(id)) continue;
            String file = op.staged().getFileName().toString();
            for (ModIndex.Release r : list) if (file.equals(UpdaterCore.fileNameOf(r))) return label(r);
            return "?";
        }
        return null;
    }

    private static void cancel(String id) throws java.io.IOException {
        Path pending = UpdaterCore.env().pendingFile();
        List<Apply.Op> ops = Apply.read(pending);
        List<Apply.Op> keep = new ArrayList<>();
        for (Apply.Op op : ops) {
            if (op.id().equals(id)) Files.deleteIfExists(op.staged());
            else keep.add(op);
        }
        Apply.write(pending, keep);
        UpdaterCore.downloaded.remove(id);
        UpdaterCore.downloadedFile.remove(id);
    }
}
