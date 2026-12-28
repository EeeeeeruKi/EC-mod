package com.eeeeeeruki.claudeupdater.core;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Checks the index, downloads new jars and schedules the swap for when the game exits. */
public final class UpdaterCore {
    private UpdaterCore() {
    }

    public static final String USER_AGENT = "ClaudeUpdater/" + java.util.Objects.requireNonNullElse(
            UpdaterCore.class.getPackage().getImplementationVersion(), "dev");

    private static Env env;
    private static UpdaterConfig config;

    private static volatile boolean checked;
    /** The index from the latest check, reused to look up required mods after a download. */
    static volatile ModIndex lastIndex;
    private static volatile boolean dedicated;
    private static volatile List<UpdateCandidate> found = List.of();
    private static volatile String checkError;

    public static Env env() {
        return env;
    }

    public static UpdaterConfig config() {
        return config;
    }

    /** True once the startup check has finished (successfully or not). */
    public static boolean checked() {
        return checked;
    }

    /** The startup result, minus the mods that were downloaded since (so nothing is offered twice). */
    public static List<UpdateCandidate> found() {
        // called every frame for the title-screen icon, so only the in-memory set is checked here
        List<UpdateCandidate> list = found;
        if (list.isEmpty() || downloaded.isEmpty()) return list;
        List<UpdateCandidate> out = new ArrayList<>();
        for (UpdateCandidate c : list) {
            if (!downloaded.contains(c.id)) out.add(c);
        }
        return out;
    }

    /**
     * Mods downloaded in this session, by ID. They stay installed at the old version until the game restarts,
     * so the index still looks newer: without this they would be offered (and downloaded) again.
     */
    static final Set<String> downloaded = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** The jar file name downloaded this session, by mod ID (to tell when an even newer version came out since). */
    static final Map<String, String> downloadedFile = new java.util.concurrent.ConcurrentHashMap<>();

    /** The file name of the version downloaded and waiting, by mod ID (this session or pending.txt). */
    static Map<String, String> waitingFiles() {
        Map<String, String> m = new HashMap<>(downloadedFile);
        for (Apply.Op op : Apply.read(env.pendingFile())) m.put(op.id(), op.staged().getFileName().toString());
        return m;
    }

    /** The jar file name a release is saved as, or null if it has none that is safe. */
    static String fileNameOf(ModIndex.Release r) {
        String name = r.fileName;
        if (name == null || name.isEmpty()) {
            try {
                String path = URI.create(r.url).getPath();
                name = path.substring(path.lastIndexOf('/') + 1);
            } catch (Exception e) {
                return null;
            }
        }
        return name;
    }

    /** Downloaded this session, or waiting in pending.txt for the game to exit. */
    private static Set<String> alreadyHandled() {
        Set<String> s = new HashSet<>(downloaded);
        for (Apply.Op op : Apply.read(env.pendingFile())) s.add(op.id());
        return s;
    }

    /** How many mods were downloaded (this session or earlier) and wait for the game to restart. */
    public static int waitingCount() {
        return alreadyHandled().size();
    }

    public static String checkError() {
        return checkError;
    }

    /**
     * Called once from the mod constructor.
     *
     * @param dedicatedServer when true and serverAutoUpdate is on, every update is downloaded without asking
     */
    private static List<InstalledMod> installedMods = List.of();
    private static Set<String> loadedIds = Set.of();

    public static List<InstalledMod> installed() {
        return installedMods;
    }

    /**
     * @param loadedIds every loaded mod ID (including ones not in the mods folder), so the install screen
     *                  does not offer a mod that is already there
     */
    public static void start(Env e, List<InstalledMod> installed, Set<String> loadedIds, boolean dedicatedServer) {
        env = e;
        dedicated = dedicatedServer;
        Lang.english = dedicatedServer;
        installedMods = new ArrayList<>(installed);
        UpdaterCore.loadedIds = new HashSet<>(loadedIds);
        config = UpdaterConfig.load(e.configFile());
        Sys.holdGameLock(e.workDir().resolve("game.lock")); // Java 8 versions: the helper waits on this lock
        try {
            Files.deleteIfExists(restartFile()); // a restart asked for in an earlier session is never carried over
        } catch (Exception ignored) {
        }
        applyLeftovers();
        registerShutdownHook();

        if (!config.checkOnStartup) {
            checked = true;
            return;
        }
        Thread t = new Thread(() -> {
            try {
                found = check(installed, false); // hidden mods are left out at startup (screen and server alike)
                if (found.isEmpty()) {
                    Log.info(Lang.t("すべてのMODが最新です（確認したMOD: " + installed.size() + "個）", "All mods are up to date (" + installed.size() + " checked)"));
                } else {
                    for (UpdateCandidate c : found) {
                        Log.info(Lang.t("新しい版があります: ", "Update available: ") + c.name + " " + c.installed.version() + " -> " + c.release.version);
                    }
                }
                if (dedicatedServer && config.serverAutoUpdate && !found.isEmpty()) {
                    downloadAll(found);
                    Log.info(Lang.t("ダウンロードした更新は、サーバーを停止したあとに入れ替わります。", "Downloaded updates are swapped in after the server stops."));
                    MissingDeps m = missingDeps(found);
                    for (UpdateCandidate c : m.library) Log.warn(Lang.t(c.neededBy + " には " + c.name + " が必要です（" + c.source + "にあります）", c.neededBy + " needs " + c.name + " (/update " + c.id + ")"));
                    for (MissingDeps.External x : m.external) Log.warn(Lang.t(x.neededBy() + " には " + x.name() + "（" + x.id() + "）が必要です", x.neededBy() + " needs " + x.name() + " (" + x.id() + ")"));
                }
            } catch (Exception ex) {
                checkError = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                Log.warn(Lang.t("更新の確認に失敗しました: ", "Could not check for updates: ") + checkError);
            } finally {
                checked = true;
            }
        }, "ClaudeUpdater-Check");
        t.setDaemon(true);
        t.start();
    }

    /** @param includeHidden true for the 設定 button (shows everything), false for the startup screen */
    public static List<UpdateCandidate> check(List<InstalledMod> installed, boolean includeHidden)
            throws IOException, InterruptedException {
        return findUpdates(fetchIndex(), installed, includeHidden);
    }

    /** Mods in the index that are not installed, for the hidden install screen. */
    public static List<UpdateCandidate> checkInstallable() throws IOException, InterruptedException {
        return findInstallable(fetchIndex());
    }

    public static List<UpdateCandidate> findInstallable(ModIndex index) {
        Set<String> pending = alreadyHandled();
        List<UpdateCandidate> out = new ArrayList<>();
        for (var e : index.mods.entrySet()) {
            String id = e.getKey();
            ModIndex.ModEntry entry = e.getValue();
            if (entry == null || entry.versions == null || Boolean.FALSE.equals(entry.installable)) continue;
            if (loadedIds.contains(id) || pending.contains(id)) continue;
            ModIndex.Release best = null;
            for (ModIndex.Release r : entry.versions) {
                if (!usable(r)) continue;
                if (best == null || compareRelease(r, best) > 0) best = r;
            }
            if (best == null) continue;
            // already put in the mods folder (e.g. by this screen earlier, before a restart loads it)
            if (best.fileName != null && Files.exists(env.modsDir().resolve(best.fileName))) continue;
            String name = entry.name != null && !entry.name.isBlank() ? entry.name : id;
            out.add(new UpdateCandidate(id, name, entry.summary, best));
        }
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    static ModIndex fetchIndex() throws IOException {
        String url = config.indexUrl + (config.indexUrl.contains("?") ? "&" : "?") + "t=" + System.currentTimeMillis() / 60000;
        int[] status = new int[1];
        String body = Http.getText(url, USER_AGENT, config.timeoutSeconds, status);
        if (status[0] != 200) throw new IOException(Lang.t("index.json の取得に失敗しました (HTTP ", "Could not get index.json (HTTP ") + status[0] + ")");
        ModIndex index = UpdaterConfig.parseIndex(body);
        if (index == null || index.mods == null) throw new IOException(Lang.t("index.json の形式が正しくありません", "index.json is not valid"));
        lastIndex = index;
        return index;
    }

    /** Pure matching step, separate so it can be tested without the network. */
    public static List<UpdateCandidate> findUpdates(ModIndex index, List<InstalledMod> installed, boolean includeHidden) {
        Set<String> alreadyPending = alreadyHandled();
        Map<String, String> waiting = waitingFiles();

        List<UpdateCandidate> out = new ArrayList<>();
        for (InstalledMod mod : installed) {
            ModIndex.ModEntry entry = index.mods.get(mod.id());
            if (entry == null || entry.versions == null) continue;
            ModIndex.Release best = null;
            for (ModIndex.Release r : entry.versions) {
                if (!usable(r)) continue;
                if (best == null || compareRelease(r, best) > 0) best = r;
            }
            if (best == null) continue;
            if (alreadyPending.contains(mod.id())) {
                // downloaded already and waiting for the game to exit: offered again only when a newer version came out since
                String w = waiting.get(mod.id());
                if (w == null || w.equals(fileNameOf(best))) continue;
            }
            int cmp = Versions.compare(best.version, mod.version());
            if (cmp < 0 || (cmp == 0 && buildOf(best) <= installedBuild(mod.jar()))) continue;
            if (!includeHidden && config.hidden.contains(mod.id())) continue;
            String name = entry.name != null && !entry.name.isBlank() ? entry.name : mod.name();
            out.add(new UpdateCandidate(mod, name, best));
        }
        return out;
    }

    /** 版で比べて、同じ版なら作り直しの番号で比べる。 */
    static int compareRelease(ModIndex.Release a, ModIndex.Release b) {
        int c = Versions.compare(a.version, b.version);
        return c != 0 ? c : Integer.compare(buildOf(a), buildOf(b));
    }

    static int buildOf(ModIndex.Release r) {
        return r == null || r.build == null ? 0 : r.build;
    }

    /** 入っている jar の作り直しの番号（jar の中の claude-build.txt。無ければ 0）。 */
    static int installedBuild(java.nio.file.Path jar) {
        if (jar == null) return 0;
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile())) {
            java.util.zip.ZipEntry e = zip.getEntry("claude-build.txt");
            if (e == null) return 0;
            try (java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(zip.getInputStream(e), java.nio.charset.StandardCharsets.UTF_8))) {
                String line = in.readLine();
                return line == null ? 0 : Integer.parseInt(line.trim());
            }
        } catch (Exception ex) {
            return 0;
        }
    }

    static boolean usable(ModIndex.Release r) {
        return r != null && r.version != null
                && env.mcVersion().equals(r.mc)
                && env.loader().equalsIgnoreCase(r.loader)
                && r.url != null && r.url.startsWith("https://")
                && r.sha256 != null && r.sha256.length() == 64;
    }

    public static void downloadAll(List<UpdateCandidate> list) {
        for (UpdateCandidate c : list) {
            if (!c.selected) continue;
            if (c.state == UpdateCandidate.State.DONE
                    || (downloaded.contains(c.id) && java.util.Objects.equals(downloadedFile.get(c.id), fileNameOf(c.release)))) {
                c.state = UpdateCandidate.State.DONE; // got it already (from another screen): do not fetch again
                continue;
            }
            download(c);
        }
        scheduleSwap();
    }

    /** Downloads one jar into the staging folder, checks its hash and records the swap in pending.txt. */
    public static void download(UpdateCandidate c) {
        if (fetch(c)) commit(c);
    }

    /** Downloads every selected mod into the staging folder only (nothing changes in the mods folder yet). */
    public static void fetchAll(List<UpdateCandidate> list) {
        for (UpdateCandidate c : list) {
            if (!c.selected || c.fetched) continue;
            if (c.state == UpdateCandidate.State.DONE || downloaded.contains(c.id)) {
                c.state = UpdateCandidate.State.DONE;
                continue;
            }
            fetch(c);
        }
    }

    /** Puts every fetched mod in place (new jars into mods, updates into pending.txt). */
    public static void commitAll(List<UpdateCandidate> list) {
        for (UpdateCandidate c : list) {
            if (c.selected && c.fetched) commit(c);
        }
        scheduleSwap();
    }

    /** Throws away what was fetched but not put in place (the player cancelled). */
    public static void discard(List<UpdateCandidate> list) {
        for (UpdateCandidate c : list) {
            if (!c.fetched) continue;
            try {
                if (c.file != null) Files.deleteIfExists(c.file);
            } catch (IOException ignored) {
            }
            c.fetched = false;
            c.file = null;
            c.state = UpdateCandidate.State.WAITING;
        }
    }

    /**
     * Step 1 of a download: the jar goes into the staging folder and its hash is checked.
     *
     * @return true when it is ready for {@link #commit}
     */
    public static boolean fetch(UpdateCandidate c) {
        c.state = UpdateCandidate.State.DOWNLOADING;
        c.error = null;
        Path tmp = null;
        try {
            String fileName = safeFileName(c);
            Files.createDirectories(env.stagingDir());
            Path staged = env.stagingDir().resolve(fileName);
            tmp = env.stagingDir().resolve(fileName + ".part");

            Http.Response res = Http.get(c.release.url, USER_AGENT, Math.max(config.timeoutSeconds, 30));
            if (res.status != 200) {
                res.close();
                throw new IOException("HTTP " + res.status);
            }
            boolean sha256 = c.release.sha256 != null && !c.release.sha256.isBlank();
            MessageDigest sha = MessageDigest.getInstance(sha256 ? "SHA-256" : "SHA-512");
            try (Http.Response r = res; InputStream in = r.body; java.io.OutputStream out = Files.newOutputStream(tmp)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    sha.update(buf, 0, n);
                    out.write(buf, 0, n);
                }
            }
            String got = hex(sha.digest());
            String want = sha256 ? c.release.sha256 : c.release.sha512;
            if (want == null || !got.equalsIgnoreCase(want)) {
                throw new IOException(Lang.t("ファイルが壊れています（" + (sha256 ? "SHA-256" : "SHA-512") + "が一致しません）", "The file is damaged (" + (sha256 ? "SHA-256" : "SHA-512") + " does not match)"));
            }
            Files.move(tmp, staged, StandardCopyOption.REPLACE_EXISTING);
            c.file = staged;
            c.fetched = true;
            c.state = UpdateCandidate.State.READY;
            return true;
        } catch (Exception e) {
            c.error = e.getMessage() == null ? e.toString() : e.getMessage();
            c.state = UpdateCandidate.State.FAILED;
            Log.warn(Lang.t(c.name + " のダウンロードに失敗しました: ", "Could not download " + c.name + ": ") + c.error);
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                }
            }
            return false;
        }
    }

    /** Step 2 of a download: a new jar goes into the mods folder, an update is queued in pending.txt. */
    public static void commit(UpdateCandidate c) {
        try {
            String fileName = safeFileName(c);
            Path staged = c.file;
            if (staged == null || !Files.isRegularFile(staged)) throw new IOException(Lang.t("ダウンロードしたファイルが見つかりません", "The downloaded file is missing"));
            Path target = env.modsDir().resolve(fileName);
            if (c.isNewInstall()) {
                // nothing to replace: a new jar can go straight into the mods folder, it loads on the next launch
                if (Files.exists(target)) {
                    Files.deleteIfExists(staged);
                    throw new IOException(Lang.t("mods フォルダに同じ名前のファイルがあります: ", "The mods folder already has this file: ") + fileName);
                }
                Files.move(staged, target);
            } else {
                // a newer download replaces one still waiting: remove the older jar from the staging folder
                for (Apply.Op old : Apply.read(env.pendingFile())) {
                    if (old.id().equals(c.installed.id()) && !old.staged().toAbsolutePath().equals(staged.toAbsolutePath())) {
                        Files.deleteIfExists(old.staged());
                    }
                }
                Apply.put(env.pendingFile(), new Apply.Op(c.installed.id(),
                        c.installed.jar().toAbsolutePath(), staged.toAbsolutePath(), target.toAbsolutePath()));
            }
            downloaded.add(c.id);
            downloadedFile.put(c.id, fileName);
            c.file = c.isNewInstall() ? target : staged;
            c.fetched = false;
            c.state = UpdateCandidate.State.DONE;
            Log.info(Lang.t("ダウンロードしました: ", "Downloaded: ") + c.name + " " + c.release.version);
        } catch (Exception e) {
            c.error = e.getMessage() == null ? e.toString() : e.getMessage();
            c.state = UpdateCandidate.State.FAILED;
            c.fetched = false;
            Log.warn(Lang.t(c.name + " を入れられませんでした: ", "Could not install " + c.name + ": ") + c.error);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // required mods

    /** Required mods that the downloaded ones need but that are not there. */
    public static final class MissingDeps {
        /** @param note a line about Modrinth (not found there, or it could not be reached), may be null */
        public record External(String id, String name, String neededBy, String url, String note) {
        }

        /**
         * Can be downloaded right away (selected by default): from the library, or from Modrinth when it has a
         * file for this Minecraft version and loader ({@link UpdateCandidate#source} says which).
         */
        public final List<UpdateCandidate> library = new ArrayList<>();
        /** Not in the library: the player has to get these themselves. */
        public final List<External> external = new ArrayList<>();

        public boolean isEmpty() {
            return library.isEmpty() && external.isEmpty();
        }
    }

    /**
     * Reads the required mods of every downloaded (or fetched) jar in the list and returns the ones that are
     * neither loaded, nor downloaded, nor part of the same batch. Mods that are not in the library are looked
     * up on Modrinth, so this makes network requests: call it off the render thread.
     */
    public static MissingDeps missingDeps(List<UpdateCandidate> list) {
        MissingDeps out = new MissingDeps();
        Set<String> have = new HashSet<>(loadedIds);
        have.addAll(alreadyHandled());
        Map<String, List<String>> need = new java.util.LinkedHashMap<>();
        for (UpdateCandidate c : list) {
            if (c.selected) have.add(c.id);
        }
        for (UpdateCandidate c : list) {
            boolean ready = c.state == UpdateCandidate.State.DONE || c.fetched;
            if (!ready || c.file == null || !Files.isRegularFile(c.file)) continue;
            Deps.Info info = Deps.read(c.file, !dedicated);
            have.addAll(info.provides);
            for (String id : info.requires) need.computeIfAbsent(id, k -> new ArrayList<>()).add(c.name);
        }
        need.keySet().removeAll(have);
        if (need.isEmpty()) return out;

        ModIndex index = lastIndex;
        if (index == null) {
            try {
                index = fetchIndex();
            } catch (Exception e) {
                Log.warn(Lang.t("必要なMODをライブラリで探せませんでした: ", "Could not look up required mods in the library: ") + e);
            }
        }
        for (Map.Entry<String, List<String>> e : need.entrySet()) {
            String id = e.getKey();
            String by = String.join("・", e.getValue());
            ModIndex.ModEntry entry = index == null ? null : index.mods.get(id);
            ModIndex.Release best = null;
            if (entry != null && entry.versions != null && !Boolean.FALSE.equals(entry.installable)) {
                for (ModIndex.Release r : entry.versions) {
                    if (!usable(r)) continue;
                    if (best == null || compareRelease(r, best) > 0) best = r;
                }
            }
            if (best != null) {
                String name = entry.name != null && !entry.name.isBlank() ? entry.name : id;
                UpdateCandidate c = new UpdateCandidate(id, name, entry.summary, best);
                c.selected = true;
                c.neededBy = by;
                c.source = "ライブラリ";
                out.library.add(c);
                continue;
            }
            String name = Deps.displayName(id);
            String note;
            try {
                ModSites.Hit hit = ModSites.modrinth(id, name, env.mcVersion(), env.loader());
                if (hit != null) {
                    UpdateCandidate c = new UpdateCandidate(id, hit.title(), hit.summary(), hit.release());
                    c.selected = true;
                    c.neededBy = by;
                    c.source = "Modrinth";
                    out.library.add(c);
                    continue;
                }
                note = "§6Modrinth には " + env.mcVersion() + " " + ModSites.loaderName(env.loader())
                        + " 版がありませんでした。名前をコピーして探してください。";
            } catch (Exception ex) {
                Log.warn(Lang.t("Modrinth で " + id + " を探せませんでした: ", "Could not look up " + id + " on Modrinth: ") + ex);
                note = "§7Modrinth に接続できなかったため、あるか確かめられませんでした。";
            }
            String url = ModSites.launcher(env.gameDir()) == ModSites.Launcher.CURSEFORGE
                    ? ModSites.curseSearchUrl(name, env.mcVersion())
                    : Deps.searchUrl(id, env.mcVersion(), env.loader());
            out.external.add(new MissingDeps.External(id, name, by, url, note));
        }
        return out;
    }

    /** The startup screen will not show these mods again, whatever version comes out. */
    public static void hide(List<UpdateCandidate> list) {
        for (UpdateCandidate c : list) config.hidden.add(c.id);
        config.save(env.configFile());
    }

    public static void unhide(List<UpdateCandidate> list) {
        for (UpdateCandidate c : list) config.hidden.remove(c.id);
        config.save(env.configFile());
    }

    public static boolean isHidden(UpdateCandidate c) {
        return config.hidden.contains(c.id);
    }

    private static String safeFileName(UpdateCandidate c) throws IOException {
        String name = c.release.fileName;
        if (name == null || name.isBlank()) {
            String path = URI.create(c.release.url).getPath();
            name = path.substring(path.lastIndexOf('/') + 1);
        }
        if (!name.toLowerCase(Locale.ROOT).endsWith(".jar") || name.contains("/") || name.contains("\\")
                || name.contains("..") || name.length() > 200) {
            throw new IOException(Lang.t("ファイル名が不正です: ", "Bad file name: ") + name);
        }
        return name;
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    // ---------------------------------------------------------------------------------------------
    // after the game exits

    /**
     * The swap is attempted two ways, so it still happens if one of them is cut off:
     * <ol>
     *   <li>a helper process started as soon as something is downloaded (and at startup when an earlier swap is
     *       still pending), which waits for this game process to end and then swaps;</li>
     *   <li>the game's own shutdown hook, which swaps in-process once the game has stopped (Java opens jars so
     *       that Windows still lets them be deleted).</li>
     * </ol>
     * Whichever runs first does the work; the other finds pending.txt empty.
     */
    private static final java.util.concurrent.atomic.AtomicBoolean helperStarted = new java.util.concurrent.atomic.AtomicBoolean();

    private static Path applyLog() {
        return env.workDir().resolve("apply.log");
    }

    /** Swaps left over from the last session: queue them for when this session ends. */
    private static void applyLeftovers() {
        List<Apply.Op> ops = Apply.read(env.pendingFile());
        if (ops.isEmpty()) return;
        Log.warn(Lang.t("前回入れ替えられなかった更新が " + ops.size() + " 件あります。ゲームを終了すると入れ替えます。", ops.size() + " update(s) could not be swapped in last time; trying again when the server stops."));
        startHelper();
    }

    /** Called after downloads finish. */
    public static void scheduleSwap() {
        if (!Apply.read(env.pendingFile()).isEmpty()) startHelper();
    }

    private static Path restartFile() {
        return env.pendingFile().resolveSibling("restart.txt");
    }

    /** Whether "適用して再起動" can start the game again by itself (otherwise it only closes the game). */
    public static boolean canRestart() {
        return Restart.plan(env.gameDir()).isPresent();
    }

    /**
     * "適用して再起動": remember how to start the game again; the helper swaps the jars once the game has closed
     * and then starts it. The caller stops the game right after this.
     */
    public static void requestRestart() {
        try {
            Optional<Restart.Plan> plan = Restart.plan(env.gameDir());
            if (plan.isPresent()) {
                Restart.write(restartFile(), plan.get());
                Log.info("入れ替えのあとでゲームをもう一度起動します（" + plan.get().how() + "）");
            } else {
                Files.deleteIfExists(restartFile());
                Log.warn("このランチャーではゲームを自動で起動し直せません。入れ替えのあとで、もう一度起動してください。");
            }
        } catch (Throwable t) {
            Log.warn("再起動の準備ができませんでした: " + t);
        }
        startHelper(); // already waiting in most cases; makes sure someone runs the restart
    }

    private static void registerShutdownHook() {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                if (Files.isRegularFile(restartFile())) {
                    Apply.applyNow(env.pendingFile(), applyLog());
                    startHelper(); // the helper also does the restart, after this process is gone
                    return;
                }
                if (Apply.read(env.pendingFile()).isEmpty()) return;
                if (Apply.applyNow(env.pendingFile(), applyLog()).isEmpty()) return;
                startHelper(); // still locked: let the helper retry after the process is gone
            } catch (Throwable t) {
                System.err.println("[ClaudeUpdater] " + Lang.t("入れ替えに失敗しました: ", "Could not swap the mods: ") + t);
            }
        }, "ClaudeUpdater-Apply"));
    }

    private static void startHelper() {
        if (!helperStarted.compareAndSet(false, true)) return;
        try {
            Files.createDirectories(env.workDir());
            // run the helper from a copy, so the updater can replace its own jar too
            Path helper = env.workDir().resolve("helper.jar");
            Files.copy(env.selfJar(), helper, StandardCopyOption.REPLACE_EXISTING);

            // relative paths on purpose: the helper starts inside the work folder, so a game folder with
            // non-ASCII characters (e.g. a Japanese instance name) never has to pass through the command line,
            // which Windows converts with the system code page
            ProcessBuilder pb = new ProcessBuilder(javaExecutable(), "-cp", "helper.jar",
                    Apply.class.getName(), Long.toString(Sys.pid()),
                    env.workDir().relativize(env.pendingFile()).toString());
            pb.directory(env.workDir().toFile());
            pb.redirectErrorStream(true);
            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(applyLog().toFile()));
            pb.start();
            Log.info(Lang.t("入れ替え用のプロセスを起動しました（ゲームの終了を待っています）", "Started the swap helper (waiting for the server to exit)"));
        } catch (Throwable t) {
            helperStarted.set(false);
            Apply.appendLog(applyLog(), java.time.LocalDateTime.now().withNano(0) + " 入れ替え用のプロセスを起動できませんでした: " + t + "\n");
            Log.warn(Lang.t("入れ替え用のプロセスを起動できませんでした: ", "Could not start the swap helper: ") + t);
        }
    }

    private static String javaExecutable() {
        return Sys.javaExecutable();
    }
}
