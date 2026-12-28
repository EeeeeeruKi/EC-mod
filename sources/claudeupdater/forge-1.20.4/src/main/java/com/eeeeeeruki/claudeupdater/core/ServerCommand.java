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

        /** True for the console, RCON and command blocks: many consoles cannot show Japanese. */
        default boolean english() {
            return false;
        }

        default void send(String ja, String en) {
            send(english() ? en : ja);
        }
    }

    private static final String P = "§6[Claude MOD Updater] §r";
    private static final AtomicBoolean busy = new AtomicBoolean();

    public static void help(Out out) {
        out.send(P + "§fMODの更新", P + "§fMod updates");
        out.send("§b  /update all §7… 新しい版があるMODを、すべてダウンロードします",
                "§b  /update all §7- download every update");
        out.send("§b  /update <MOD> §7… ダウンロードできる版を表示します（今入っている版には「導入済み」と出ます）",
                "§b  /update <mod> §7- list the versions you can download (the current one is marked \"installed\")");
        out.send("§b  /update <MOD> <版> §7… その版をダウンロードします（古い版に戻すこともできます）",
                "§b  /update <mod> <version> §7- download that version (older ones too)");
        out.send("§7  ダウンロードしたMODは、サーバーを止めたときに入れ替わります。",
                "§7  Downloaded mods are swapped in when the server stops.");
    }

    /** /update all */
    public static void all(Out out) {
        run(out, () -> {
            Map<String, String> waitingBefore = UpdaterCore.waitingFiles();
            List<UpdateCandidate> list = UpdaterCore.check(UpdaterCore.installed(), true);
            if (list.isEmpty()) {
                int w = Apply.read(UpdaterCore.env().pendingFile()).size();
                out.send(P + "§aダウンロードする新しい版はありません。" + (w > 0 ? "§7（" + w + " 個のMODが入れ替え待ちです。サーバーを止めると入れ替わります）" : "すべて最新です。"),
                        P + "§aNothing new to download. " + (w > 0 ? "§7(" + w + " mod(s) waiting to be swapped in when the server stops)" : "Everything is up to date."));
                return;
            }
            out.send(P + "§f新しい版があるMODが " + list.size() + " 個あります。ダウンロードします…",
                    P + "§f" + list.size() + " update(s) found. Downloading...");
            List<UpdateCandidate> done = new ArrayList<>();
            for (UpdateCandidate c : list) {
                c.selected = true;
                if (UpdaterCore.fetch(c)) UpdaterCore.commit(c);
                if (c.state == UpdateCandidate.State.DONE) {
                    done.add(c);
                    boolean replaced = waitingBefore.containsKey(c.id);
                    out.send("§a  " + c.name + " " + c.installed.version() + " → " + c.release.version
                                    + (replaced ? " §7（入れ替え待ちだった古い版と差し替えました）" : ""),
                            "§a  " + c.name + " " + c.installed.version() + " -> " + c.release.version
                                    + (replaced ? " §7(replaces the older one that was waiting)" : ""));
                } else {
                    out.send("§c  " + c.name + " をダウンロードできませんでした: " + c.error,
                            "§c  Could not download " + c.name + ": " + c.error);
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
                out.send(P + "§c「" + modArg + "」は、MODライブラリにありません（この Minecraft とローダー用の版がありません）。",
                        P + "§c\"" + modArg + "\" is not in the mod library (nothing for this Minecraft version and loader).");
                return;
            }
            String name = entry.name != null && !entry.name.trim().isEmpty() ? entry.name : id;
            String waiting = waitingVersion(id, list);
            if (versionArg == null) {
                boolean en = out.english();
                out.send(P + "§f" + name + " の版（新しい順）:", P + "§fVersions of " + name + " (newest first):");
                for (int i = 0; i < list.size(); i++) {
                    ModIndex.Release r = list.get(i);
                    StringBuilder sb = new StringBuilder("§f  ").append(label(r));
                    if (i == 0) sb.append(en ? " §blatest" : " §b最新");
                    if (inst != null && same(r, inst)) sb.append(en ? " §ainstalled" : " §a導入済み");
                    else if (inst == null && placed(r)) sb.append(en ? " §ainstalled (from the next start)" : " §a導入済み（次の起動から）");
                    else if (label(r).equals(waiting)) sb.append(en ? " §ewaiting" : " §e入れ替え待ち");
                    if (r.released != null) sb.append(" §8").append(r.released);
                    out.send(sb.toString());
                }
                boolean anyPlaced = false;
                for (ModIndex.Release r : list) anyPlaced |= placed(r);
                if (inst == null && !anyPlaced) out.send("§7  （まだ入っていません）", "§7  (not installed)");
                out.send("§7  /update " + id + " <版> で、その版をダウンロードします。",
                        "§7  /update " + id + " <version> downloads that version.");
                return;
            }
            ModIndex.Release chosen = null;
            for (ModIndex.Release r : list) if (label(r).equalsIgnoreCase(versionArg)) chosen = r;
            if (chosen == null) for (ModIndex.Release r : list) if (Versions.compare(r.version, versionArg) == 0) chosen = r;
            if (chosen == null) {
                out.send(P + "§c" + name + " に「" + versionArg + "」という版はありません。/update " + id + " で、ダウンロードできる版を見られます。",
                        P + "§c" + name + " has no version \"" + versionArg + "\". /update " + id + " lists the versions.");
                return;
            }
            if (inst != null && same(chosen, inst)) {
                if (waiting != null) {
                    cancel(id);
                    out.send(P + "§a入れ替えを取り消しました。今の " + inst.version() + " のまま使い続けます。",
                            P + "§aCancelled the swap. Staying on " + inst.version() + ".");
                } else {
                    out.send(P + "§fその版はもう入っています（導入済み）。", P + "§fThat version is already installed.");
                }
                return;
            }
            if (inst == null && placed(chosen)) {
                out.send(P + "§fその版はもう mods フォルダに入っています。次にサーバーを起動したときから使えます。",
                        P + "§fThat version is already in the mods folder. It loads on the next start.");
                return;
            }
            if (inst != null && label(chosen).equals(waiting)) {
                out.send(P + "§fその版はダウンロード済みで、入れ替え待ちです。サーバーを止めると入れ替わります。",
                        P + "§fThat version is already downloaded. It is swapped in when the server stops.");
                return;
            }
            UpdateCandidate c = inst != null ? new UpdateCandidate(inst, name, chosen) : new UpdateCandidate(id, name, entry.summary, chosen);
            c.selected = true;
            if (UpdaterCore.fetch(c)) UpdaterCore.commit(c);
            if (c.state != UpdateCandidate.State.DONE) {
                out.send(P + "§c" + name + " をダウンロードできませんでした: " + c.error,
                        P + "§cCould not download " + name + ": " + c.error);
                return;
            }
            if (inst == null) {
                out.send(P + "§a" + name + " " + chosen.version + " を mods フォルダに入れました。次にサーバーを起動したときから使えます。",
                        P + "§aPut " + name + " " + chosen.version + " in the mods folder. It loads on the next start.");
            } else {
                boolean older = Versions.compare(chosen.version, inst.version()) < 0;
                out.send(P + "§a" + name + " " + chosen.version + " をダウンロードしました（" + inst.version() + " → " + chosen.version
                        + (older ? "、古い版に戻します" : "") + "）。",
                        P + "§aDownloaded " + name + " " + chosen.version + " (" + inst.version() + " -> " + chosen.version
                                + (older ? ", going back to an older version" : "") + ").");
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
            out.send(P + "§cいまダウンロード中です。終わるまで待ってください。", P + "§cA download is running. Please wait.");
            return;
        }
        Thread t = new Thread(() -> {
            try {
                job.run();
            } catch (Exception e) {
                String why = e.getMessage() == null ? e.toString() : e.getMessage();
                out.send(P + "§c更新を確認できませんでした: " + why, P + "§cCould not check for updates: " + why);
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
            out.send("§e  " + d.neededBy + " には " + d.name + " が必要です（" + d.source + "にあります。/update " + d.id + " で入れられます）。",
                    "§e  " + d.neededBy + " needs " + d.name + " (/update " + d.id + " installs it).");
        }
        for (UpdaterCore.MissingDeps.External x : m.external) {
            out.send("§e  " + x.neededBy() + " には " + x.name() + "（" + x.id() + "）が必要です。",
                    "§e  " + x.neededBy() + " needs " + x.name() + " (" + x.id() + ").");
        }
        boolean swap = false;
        for (UpdateCandidate c : done) swap |= c.installed != null;
        if (swap) out.send(P + "§fサーバーを止めると、ダウンロードした版に入れ替わります（次に起動したときから使えます）。",
                P + "§fThe downloaded version is swapped in when the server stops (used from the next start).");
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
