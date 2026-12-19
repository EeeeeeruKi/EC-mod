package com.eeeeeeruki.claudeupdater.paper;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Claude MOD Updater for Paper servers: checks the library (EC-mod index.json) for newer versions of the
 * installed plugins, downloads the chosen ones, and swaps the jars once the server has stopped.
 */
public final class ClaudeUpdaterPaper extends JavaPlugin implements Listener {
    private static final String PERM = "claudeupdater.admin";
    private static final String CMD = "/update";

    private Updater updater;
    private Path pluginsDir;
    /** Found by the last check; shown to operators when they join. */
    private volatile List<Updater.Offer> lastUpdates = Collections.emptyList();
    private volatile Map<String, Updater.Release> lastIndex;
    /** Every downloadable version of every plugin (for /update <name> <version> and its tab completion). */
    private volatile Map<String, List<Updater.Release>> lastAll = Collections.emptyMap();
    private final AtomicBoolean busy = new AtomicBoolean();
    private final AtomicBoolean helperStarted = new AtomicBoolean();

    @Override
    public void onEnable() {
        try {
            pluginsDir = getDataFolder().toPath().toAbsolutePath().normalize().getParent();
            Path serverDir = pluginsDir.getParent();
            updater = new Updater(serverDir, pluginsDir, getDataFolder().toPath().toAbsolutePath().normalize(),
                    Bukkit.getMinecraftVersion(), getPluginMeta().getVersion());
        } catch (Exception e) {
            getLogger().severe("設定を読めませんでした: " + e);
            return;
        }
        getServer().getPluginManager().registerEvents(this, this);
        try {
            Files.deleteIfExists(updater.workDir().resolve("restart.txt")); // left from a run that did not stop normally
        } catch (Exception ignored) {
        }
        // swaps left from an earlier run (the helper was stopped): try again when this run ends
        if (!updater.readPending().isEmpty()) startHelper();
        if (updater.config.checkOnStartup) {
            Bukkit.getScheduler().runTaskAsynchronously(this, () -> check(null, true));
        }
    }

    // ---- what is installed ------------------------------------------------------------------------

    private List<Updater.Installed> installed() {
        List<Updater.Installed> out = new ArrayList<>();
        for (Plugin p : Bukkit.getPluginManager().getPlugins()) {
            try {
                Path jar = Path.of(p.getClass().getProtectionDomain().getCodeSource().getLocation().toURI())
                        .toAbsolutePath().normalize();
                if (!Files.isRegularFile(jar) || !pluginsDir.equals(jar.getParent())) continue;
                out.add(new Updater.Installed(p.getName().toLowerCase(Locale.ROOT), p.getName(),
                        p.getPluginMeta().getVersion(), jar));
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    // ---- checking ---------------------------------------------------------------------------------

    /** Runs off the main thread. sender == null: the startup check (console log only). */
    private void check(CommandSender sender, boolean startup) {
        try {
            Map<String, List<Updater.Release>> all = updater.fetchAll();
            Map<String, Updater.Release> index = Updater.newest(all);
            List<Updater.Offer> ups = updater.updates(installed(), index);
            lastAll = all;
            lastIndex = index;
            lastUpdates = ups;
            if (startup) {
                List<Updater.Offer> shown = new ArrayList<>();
                for (Updater.Offer o : ups) if (!updater.config.ignored.contains(o.release().id)) shown.add(o);
                if (shown.isEmpty()) {
                    getLogger().info("プラグインはすべて最新です。");
                } else if (updater.config.autoUpdate) {
                    autoUpdate(shown);
                } else {
                    getLogger().info("新しい版があるプラグインが " + shown.size() + " 個あります（" + CMD + " update all で、まとめてダウンロードできます）:");
                    for (Updater.Offer o : shown) {
                        getLogger().info("  " + o.release().name + " " + o.installed().version() + " → " + o.release().version);
                    }
                }
                return;
            }
            sync(() -> showUpdates(sender, ups, updater.installable(installed(), index).size()));
        } catch (Exception e) {
            if (sender == null) getLogger().warning("更新を確認できませんでした: " + e.getMessage());
            else sync(() -> sender.sendMessage(err("更新を確認できませんでした: " + e.getMessage())));
        }
    }

    // ---- automatic update at startup (/cupdate auto on) -------------------------------------------

    /** Runs off the main thread: downloads every update, then restarts the server so the new jars load. */
    private void autoUpdate(List<Updater.Offer> ups) {
        if (!busy.compareAndSet(false, true)) return;
        try {
            getLogger().info("自動更新: 新しい版があるプラグインが " + ups.size() + " 個あるので、ダウンロードします。");
            int got = 0;
            for (Updater.Offer o : ups) {
                try {
                    updater.download(o);
                    got++;
                    getLogger().info("  " + o.release().name + " " + o.installed().version() + " → " + o.release().version + " をダウンロードしました。");
                } catch (Exception e) {
                    getLogger().warning("  " + o.release().name + " をダウンロードできませんでした: " + e.getMessage());
                }
            }
            if (got == 0) return;
            startHelper();
            lastUpdates = updater.updates(installed(), lastIndex);

            // do not restart again and again if something keeps going wrong
            Path stamp = updater.workDir().resolve("last-auto-restart");
            long now = System.currentTimeMillis();
            try {
                if (Files.isRegularFile(stamp) && now - Long.parseLong(Files.readString(stamp).trim()) < 10 * 60 * 1000L) {
                    getLogger().warning("自動更新: 10分以内に自動で再起動したばかりなので、今回は再起動しません。サーバーを止めたときに入れ替わります。");
                    return;
                }
            } catch (Exception ignored) {
            }

            String mode = updater.config.restartMode.toLowerCase(Locale.ROOT);
            Path script = updater.restartScript();
            if (mode.equals("auto")) mode = script != null ? "script" : "none";
            if (mode.equals("script") && script == null) {
                getLogger().warning("自動更新: spigot.yml の restart-script（起動スクリプト）が見つからないので、再起動しません。サーバーを止めたときに入れ替わります。");
                return;
            }
            if (!mode.equals("script") && !mode.equals("stop")) {
                getLogger().info("自動更新: サーバーを止めたときに入れ替わります（config/claudeupdater-paper.json の restartMode が \"none\" か、起動スクリプトがありません）。");
                return;
            }
            if (mode.equals("script")) {
                Files.writeString(updater.workDir().resolve("restart.txt"),
                        script + "\n" + updater.serverDir() + "\n", java.nio.charset.StandardCharsets.UTF_8);
            }
            Files.writeString(stamp, Long.toString(now));
            int delay = updater.config.restartDelaySeconds;
            boolean restartAfter = mode.equals("script");
            getLogger().info("自動更新: " + delay + " 秒後にサーバーを" + (restartAfter ? "再起動" : "止め") + "ます（入れ替えのため）。");
            sync(() -> countdown(delay, restartAfter));
        } catch (Exception e) {
            getLogger().warning("自動更新に失敗しました: " + e);
        } finally {
            busy.set(false);
        }
    }

    /** Warns the players, then stops the server. The helper swaps the jars and (script mode) starts it again. */
    private void countdown(int seconds, boolean restartAfter) {
        String what = restartAfter ? "再起動" : "停止";
        int[] left = {seconds};
        Bukkit.getScheduler().runTaskTimer(this, task -> {
            int t = left[0]--;
            if (t <= 0) {
                task.cancel();
                Bukkit.broadcast(info("プラグインを更新するため、サーバーを" + what + "します。"));
                Bukkit.shutdown();
                return;
            }
            if (t == seconds || t == 30 || t == 10 || t <= 5) {
                Bukkit.broadcast(info("プラグインを更新するため、" + t + " 秒後にサーバーを" + what + "します。"));
            }
        }, 0L, 20L);
    }

    private void showUpdates(CommandSender s, List<Updater.Offer> ups, int installable) {
        if (ups.isEmpty()) {
            s.sendMessage(ok("プラグインはすべて最新です。"));
        } else {
            s.sendMessage(info("新しい版があるプラグイン（" + ups.size() + " 個）:"));
            for (Updater.Offer o : ups) {
                Updater.Release r = o.release();
                Component line = Component.text("  " + r.name + " ", NamedTextColor.WHITE)
                        .append(Component.text(o.installed().version() + " → " + r.version, NamedTextColor.GRAY))
                        .append(Component.text(" [更新する]", NamedTextColor.GREEN)
                                .clickEvent(ClickEvent.runCommand(CMD + " update " + r.id))
                                .hoverEvent(HoverEvent.showText(Component.text(changes(r)))));
                s.sendMessage(line);
            }
            s.sendMessage(Component.text("[すべて更新する]", NamedTextColor.GREEN)
                    .clickEvent(ClickEvent.runCommand(CMD + " update all"))
                    .hoverEvent(HoverEvent.showText(Component.text(CMD + " update all"))));
        }
        if (installable > 0) {
            s.sendMessage(Component.text("まだ入っていないプラグインが " + installable + " 個あります。", NamedTextColor.GRAY)
                    .append(Component.text(" [見る]", NamedTextColor.AQUA).clickEvent(ClickEvent.runCommand(CMD + " install"))));
        }
    }

    private static String changes(Updater.Release r) {
        StringBuilder sb = new StringBuilder(r.name + " " + r.version);
        if (r.released != null) sb.append("（").append(r.released).append("）");
        if (r.changelog != null && !r.changelog.isBlank()) sb.append("\n").append(r.changelog);
        return sb.toString();
    }

    // ---- downloading ------------------------------------------------------------------------------

    private void update(CommandSender s, String which) {
        if (!busy.compareAndSet(false, true)) {
            s.sendMessage(err("いまダウンロード中です。終わるまで待ってください。"));
            return;
        }
        s.sendMessage(info("新しい版を確認しています…"));
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                Map<String, Updater.Release> index = updater.fetchIndex();
                List<Updater.Installed> inst = installed();
                List<Updater.Offer> ups = updater.updates(inst, index);
                List<Updater.Offer> chosen = new ArrayList<>();
                for (Updater.Offer o : ups) {
                    if (which.equalsIgnoreCase("all") || o.release().id.equalsIgnoreCase(which)) chosen.add(o);
                }
                if (chosen.isEmpty()) {
                    boolean known = which.equalsIgnoreCase("all") || inst.stream().anyMatch(p -> p.id().equalsIgnoreCase(which));
                    sync(() -> s.sendMessage(known ? ok("ダウンロードする新しい版はありません。")
                            : err("「" + which + "」というプラグインは入っていません。")));
                    return;
                }
                List<Path> got = new ArrayList<>();
                for (Updater.Offer o : chosen) {
                    try {
                        got.add(updater.download(o));
                        sync(() -> s.sendMessage(ok(o.release().name + " " + o.release().version + " をダウンロードしました。")));
                    } catch (Exception e) {
                        sync(() -> s.sendMessage(err(o.release().name + " をダウンロードできませんでした: " + e.getMessage())));
                    }
                }
                if (!got.isEmpty()) {
                    startHelper();
                    lastUpdates = updater.updates(inst, index);
                    List<Component> deps = dependencyNotes(got, inst, index);
                    sync(() -> {
                        s.sendMessage(info("サーバーを止めると、新しい版に入れ替わります（次に起動したときから新しい版になります）。"));
                        s.sendMessage(Component.text("すぐに入れ替えるときは ", NamedTextColor.GRAY)
                                .append(Component.text(CMD + " restart", NamedTextColor.AQUA)
                                        .clickEvent(ClickEvent.suggestCommand(CMD + " restart")))
                                .append(Component.text(" でサーバーを再起動してください。", NamedTextColor.GRAY)));
                        for (Component c : deps) s.sendMessage(c);
                    });
                }
            } catch (Exception e) {
                sync(() -> s.sendMessage(err("更新を確認できませんでした: " + e.getMessage())));
            } finally {
                busy.set(false);
            }
        });
    }

    private void install(CommandSender s, String which) {
        if (!busy.compareAndSet(false, true)) {
            s.sendMessage(err("いまダウンロード中です。終わるまで待ってください。"));
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                Map<String, Updater.Release> index = updater.fetchIndex();
                List<Updater.Installed> inst = installed();
                List<Updater.Offer> can = updater.installable(inst, index);
                if (which == null) {
                    sync(() -> {
                        if (can.isEmpty()) {
                            s.sendMessage(ok("追加できるプラグインはありません（この版の Minecraft 用のものは、すべて入っています）。"));
                            return;
                        }
                        s.sendMessage(info("MODライブラリにある、まだ入っていないプラグイン:"));
                        for (Updater.Offer o : can) {
                            Updater.Release r = o.release();
                            String sum = r.summary == null ? "" : r.summary;
                            s.sendMessage(Component.text("  " + r.name + " ", NamedTextColor.WHITE)
                                    .append(Component.text("v" + r.version, NamedTextColor.GRAY))
                                    .append(Component.text(" [入れる]", NamedTextColor.GREEN)
                                            .clickEvent(ClickEvent.runCommand(CMD + " install " + r.id))
                                            .hoverEvent(HoverEvent.showText(Component.text(r.name + "\n" + sum)))));
                        }
                    });
                    return;
                }
                Updater.Offer chosen = null;
                for (Updater.Offer o : can) if (o.release().id.equalsIgnoreCase(which)) chosen = o;
                if (chosen == null) {
                    boolean have = inst.stream().anyMatch(p -> p.id().equalsIgnoreCase(which));
                    sync(() -> s.sendMessage(err(have ? "「" + which + "」はもう入っています。"
                            : "「" + which + "」は MODライブラリにありません（この版の Minecraft 用のものがありません）。")));
                    return;
                }
                Path jar = updater.download(chosen);
                Updater.Offer done = chosen;
                List<Component> deps = dependencyNotes(List.of(jar), inst, index);
                sync(() -> {
                    s.sendMessage(ok(done.release().name + " " + done.release().version + " を plugins フォルダに入れました。"));
                    s.sendMessage(info("次にサーバーを起動したときから使えます。"));
                    for (Component c : deps) s.sendMessage(c);
                });
            } catch (Exception e) {
                sync(() -> s.sendMessage(err("ダウンロードできませんでした: " + e.getMessage())));
            } finally {
                busy.set(false);
            }
        });
    }

    /** Plugins the downloaded jars need that are not on the server (and not just downloaded). */
    private List<Component> dependencyNotes(List<Path> jars, List<Updater.Installed> inst, Map<String, Updater.Release> index) {
        Set<String> have = new HashSet<>();
        for (Updater.Installed p : inst) have.add(p.id());
        for (Plugin p : Bukkit.getPluginManager().getPlugins()) have.add(p.getName().toLowerCase(Locale.ROOT));
        for (Path j : jars) {
            String n = Updater.pluginName(j);
            if (n != null) have.add(n.toLowerCase(Locale.ROOT));
        }
        List<Component> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Path j : jars) {
            for (String dep : Updater.requiredPlugins(j)) {
                String id = dep.toLowerCase(Locale.ROOT);
                if (have.contains(id) || !seen.add(id)) continue;
                if (out.isEmpty()) out.add(Component.text("ダウンロードしたプラグインには、ほかのプラグインが必要です。入れないと読み込まれません:", NamedTextColor.YELLOW));
                Updater.Release r = index.get(id);
                if (r != null) {
                    out.add(Component.text("  " + dep + " ", NamedTextColor.WHITE)
                            .append(Component.text("（MODライブラリにあります）", NamedTextColor.GRAY))
                            .append(Component.text(" [入れる]", NamedTextColor.GREEN).clickEvent(ClickEvent.runCommand(CMD + " install " + id))));
                } else {
                    String url = Updater.modrinthSearch(dep);
                    out.add(Component.text("  " + dep + " ", NamedTextColor.WHITE)
                            .append(Component.text("（MODライブラリにはありません）", NamedTextColor.GRAY))
                            .append(Component.text(" [Modrinthで探す]", NamedTextColor.AQUA)
                                    .clickEvent(ClickEvent.openUrl(url)).hoverEvent(HoverEvent.showText(Component.text(url)))));
                }
            }
        }
        return out;
    }

    // ---- the swap helper --------------------------------------------------------------------------

    /** Starts the process that swaps the jars once the server has stopped (once per run). */
    private void startHelper() {
        if (!helperStarted.compareAndSet(false, true)) return;
        try {
            Path work = updater.workDir();
            Files.createDirectories(work);
            Path helper = work.resolve("helper.jar");
            Files.copy(getFile().toPath(), helper, StandardCopyOption.REPLACE_EXISTING); // the jar itself may be swapped too
            List<String> cmd = new ArrayList<>();
            boolean win = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
            // its own session on Linux, so Ctrl+C in the server's terminal does not stop it too
            if (!win && Files.isExecutable(Path.of("/usr/bin/setsid"))) cmd.add("/usr/bin/setsid");
            cmd.add(javaExecutable(win));
            cmd.add("-cp");
            cmd.add(helper.toString());
            cmd.add(Apply.class.getName());
            cmd.add(Long.toString(ProcessHandle.current().pid()));
            cmd.add(updater.pendingFile().toString());
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(work.toFile());
            pb.redirectErrorStream(true);
            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(work.resolve("apply.log").toFile()));
            pb.start();
        } catch (Exception e) {
            helperStarted.set(false);
            getLogger().warning("入れ替え用のプロセスを起動できませんでした: " + e);
        }
    }

    private static String javaExecutable(boolean win) {
        String cmd = ProcessHandle.current().info().command().orElse(null);
        if (cmd != null && Path.of(cmd).getFileName().toString().toLowerCase(Locale.ROOT).startsWith("java")) return cmd;
        return Path.of(System.getProperty("java.home"), "bin", win ? "java.exe" : "java").toString();
    }

    // ---- commands ---------------------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender s, Command command, String label, String[] args) {
        if (updater == null) {
            s.sendMessage(err("設定を読めなかったので、動いていません。サーバーのログを見てください。"));
            return true;
        }
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        // /update all = /update update all
        switch (sub) {
            case "check" -> {
                s.sendMessage(info("新しい版を確認しています…"));
                Bukkit.getScheduler().runTaskAsynchronously(this, () -> check(s, false));
            }
            case "update" -> update(s, args.length >= 2 ? args[1] : "all");
            case "all" -> update(s, "all");
            case "help" -> help(s);
            case "install" -> install(s, args.length >= 2 ? args[1] : null);
            case "status" -> status(s);
            case "auto" -> auto(s, args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : null);
            case "cancel" -> {
                try {
                    int n = updater.cancelPending();
                    s.sendMessage(n == 0 ? info("入れ替えを待っているプラグインはありません。")
                            : ok(n + " 個の入れ替えを取り消しました。今の版のまま使い続けます。"));
                } catch (Exception e) {
                    s.sendMessage(err("取り消せませんでした: " + e));
                }
            }
            case "ignore", "unignore" -> {
                if (args.length < 2) {
                    s.sendMessage(err("使い方: " + CMD + " " + sub + " <プラグイン名>"));
                    break;
                }
                String id = args[1].toLowerCase(Locale.ROOT);
                if (sub.equals("ignore")) {
                    if (!updater.config.ignored.contains(id)) updater.config.ignored.add(id);
                } else {
                    updater.config.ignored.remove(id);
                }
                try {
                    updater.saveConfig();
                } catch (Exception e) {
                    s.sendMessage(err("設定を保存できませんでした: " + e));
                    break;
                }
                s.sendMessage(ok(sub.equals("ignore") ? args[1] + " の更新は、起動時に知らせないようにしました。"
                        : args[1] + " の更新を、起動時にまた知らせるようにしました。"));
            }
            case "restart" -> {
                if (updater.readPending().isEmpty()) s.sendMessage(info("入れ替えを待っているプラグインはありませんが、再起動します。"));
                s.sendMessage(info("サーバーを再起動します。spigot.yml の restart-script が設定されていないときは、止まるだけなので、手で起動してください。"));
                Bukkit.getScheduler().runTask(this, () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "restart"));
            }
            // /update <name> [version]: list the versions, or change to that version
            default -> pick(s, args[0], args.length >= 2 ? args[1] : null);
        }
        return true;
    }

    private void auto(CommandSender s, String arg) {
        if (arg != null && !arg.equals("on") && !arg.equals("off")) {
            s.sendMessage(err("使い方: " + CMD + " auto [on|off]"));
            return;
        }
        if (arg != null) {
            updater.config.autoUpdate = arg.equals("on");
            try {
                updater.saveConfig();
            } catch (Exception e) {
                s.sendMessage(err("設定を保存できませんでした: " + e));
                return;
            }
        }
        if (!updater.config.autoUpdate) {
            s.sendMessage(info("自動更新はオフです。" + (arg == null ? "オンにするときは " + CMD + " auto on" : "")));
            return;
        }
        s.sendMessage(ok("自動更新はオンです。サーバーの起動時に新しい版があれば、ダウンロードしてから再起動して入れ替えます。"));
        String mode = updater.config.restartMode.toLowerCase(Locale.ROOT);
        Path script = updater.restartScript();
        if ((mode.equals("auto") || mode.equals("script")) && script == null) {
            s.sendMessage(Component.text("ただし、spigot.yml の restart-script（起動スクリプト）が見つからないので、今は再起動できません。"
                    + "ダウンロードだけして、サーバーを止めたときに入れ替えます。起動スクリプトを置くか、"
                    + "config/claudeupdater-paper.json の restartMode を \"stop\"（止めるだけ。起動し直しはパネルや起動ループに任せる）にしてください。",
                    NamedTextColor.YELLOW));
        } else if (mode.equals("stop")) {
            s.sendMessage(Component.text("restartMode が \"stop\" なので、止めるだけです（起動し直しはサーバーのパネルや起動ループに任せます）。", NamedTextColor.GRAY));
        } else if (mode.equals("none")) {
            s.sendMessage(Component.text("restartMode が \"none\" なので、再起動はしません。サーバーを止めたときに入れ替わります。", NamedTextColor.GRAY));
        } else if (script != null) {
            s.sendMessage(Component.text("再起動には " + script.getFileName() + " を使います（" + updater.config.restartDelaySeconds + " 秒前からチャットで知らせます）。", NamedTextColor.GRAY));
        }
    }

    /** /update <name> [version]. Without a version: every downloadable version, the installed one marked. */
    private void pick(CommandSender s, String name, String version) {
        if (!busy.compareAndSet(false, true)) {
            s.sendMessage(err("いまダウンロード中です。終わるまで待ってください。"));
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                Map<String, List<Updater.Release>> all = updater.fetchAll();
                lastAll = all;
                lastIndex = Updater.newest(all);
                String id = name.toLowerCase(Locale.ROOT);
                List<Updater.Release> list = all.get(id);
                Updater.Installed inst = null;
                for (Updater.Installed p : installed()) if (p.id().equals(id)) inst = p;
                if (list == null) {
                    sync(() -> s.sendMessage(err("「" + name + "」は MODライブラリにありません（この版の Minecraft 用のものがありません）。"
                            + " 使い方は " + CMD + " help で見られます。")));
                    return;
                }
                Updater.Installed installed = inst;
                String pendingVer = null;
                for (Apply.Op op : updater.readPending()) if (op.id.equals(id)) pendingVer = op.version;
                String waiting = pendingVer;
                if (version == null) {
                    sync(() -> {
                        s.sendMessage(info(list.get(0).name + " の版（新しい順）:"));
                        for (int i = 0; i < list.size(); i++) {
                            Updater.Release r = list.get(i);
                            Component line = Component.text("  " + r.version, NamedTextColor.WHITE);
                            boolean here = installed != null && Versions.compare(r.version, installed.version()) == 0;
                            if (i == 0) line = line.append(Component.text(" 最新", NamedTextColor.AQUA));
                            if (here) {
                                line = line.append(Component.text(" 導入済み", NamedTextColor.GREEN));
                            } else if (r.version.equals(waiting)) {
                                line = line.append(Component.text(" 入れ替え待ち", NamedTextColor.YELLOW));
                            } else {
                                line = line.append(Component.text(installed == null ? " [入れる]" : " [この版にする]", NamedTextColor.GREEN)
                                        .clickEvent(ClickEvent.runCommand(CMD + " " + r.id + " " + r.version))
                                        .hoverEvent(HoverEvent.showText(Component.text(changes(r)))));
                            }
                            s.sendMessage(line);
                        }
                        if (installed == null) s.sendMessage(Component.text("  （まだ入っていません）", NamedTextColor.GRAY));
                    });
                    return;
                }
                Updater.Release chosen = null;
                for (Updater.Release r : list) if (r.version.equalsIgnoreCase(version)) chosen = r;
                if (chosen == null) for (Updater.Release r : list) if (Versions.compare(r.version, version) == 0) chosen = r;
                if (chosen == null) {
                    sync(() -> s.sendMessage(err(list.get(0).name + " に「" + version + "」という版はありません。"
                            + CMD + " " + id + " で、ダウンロードできる版を見られます。")));
                    return;
                }
                if (installed != null && Versions.compare(chosen.version, installed.version()) == 0) {
                    if (waiting != null) {
                        updater.cancelOne(id); // back to the installed one: forget the swap that was waiting
                        sync(() -> s.sendMessage(ok("入れ替えを取り消しました。今の " + installed.version() + " のまま使い続けます。")));
                    } else {
                        sync(() -> s.sendMessage(info("その版はもう入っています（導入済み）。")));
                    }
                    return;
                }
                Updater.Release r = chosen;
                updater.download(new Updater.Offer(r, installed));
                if (installed != null) {
                    startHelper();
                    lastUpdates = updater.updates(installed(), lastIndex);
                }
                boolean older = installed != null && Versions.compare(r.version, installed.version()) < 0;
                sync(() -> {
                    if (installed == null) {
                        s.sendMessage(ok(r.name + " " + r.version + " を plugins フォルダに入れました。次にサーバーを起動したときから使えます。"));
                    } else {
                        s.sendMessage(ok(r.name + " " + r.version + " をダウンロードしました（" + installed.version() + " → " + r.version
                                + (older ? "、古い版に戻します" : "") + "）。"));
                        s.sendMessage(info("サーバーを止めると入れ替わります。すぐに入れ替えるときは " + CMD + " restart で再起動してください。"));
                    }
                });
            } catch (Exception e) {
                sync(() -> s.sendMessage(err("ダウンロードできませんでした: " + e.getMessage())));
            } finally {
                busy.set(false);
            }
        });
    }

    private void status(CommandSender s) {
        List<Apply.Op> ops = updater.readPending();
        if (ops.isEmpty()) {
            s.sendMessage(info("入れ替えを待っているプラグインはありません。"));
            return;
        }
        s.sendMessage(info("サーバーを止めたときに入れ替わるプラグイン:"));
        for (Apply.Op op : ops) s.sendMessage(Component.text("  " + op.id + " → " + op.version, NamedTextColor.WHITE));
        s.sendMessage(Component.text("やめるときは " + CMD + " cancel", NamedTextColor.GRAY));
    }

    private void help(CommandSender s) {
        s.sendMessage(info("Claude MOD Updater（Paper） " + getPluginMeta().getVersion()));
        String[][] rows = {
                {"all", "新しい版があるプラグインを、すべてダウンロードします"},
                {"<名前>", "ダウンロードできる版を表示します（今入っている版には「導入済み」と出ます）"},
                {"<名前> <版>", "その版をダウンロードします（古い版に戻すこともできます）"},
                {"check", "新しい版があるか確認します"},
                {"update [名前|all]", "新しい版をダウンロードします（サーバーを止めたときに入れ替わります）"},
                {"install [名前]", "まだ入っていないプラグインを表示する・入れます"},
                {"status", "入れ替えを待っているプラグインを表示します"},
                {"cancel", "入れ替えを取り消します"},
                {"auto [on|off]", "起動時に自動で更新して、再起動して入れ替えます"},
                {"ignore / unignore <名前>", "起動時に、そのプラグインの更新を知らせない・また知らせます"},
                {"restart", "サーバーを再起動して、すぐに入れ替えます"},
        };
        for (String[] r : rows) {
            s.sendMessage(Component.text("  " + CMD + " " + r[0], NamedTextColor.AQUA)
                    .append(Component.text("  " + r[1], NamedTextColor.GRAY)));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String c : new String[]{"all", "check", "update", "install", "status", "cancel", "auto", "ignore", "unignore", "restart", "help"}) {
                if (c.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(c);
            }
            for (String id : lastAll.keySet()) if (id.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(id);
        } else if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            String pre = args[1].toLowerCase(Locale.ROOT);
            if (lastAll.containsKey(sub)) {
                for (Updater.Release r : lastAll.get(sub)) out.add(r.version);
            } else if (sub.equals("update")) {
                out.add("all");
                for (Updater.Offer o : lastUpdates) out.add(o.release().id);
            } else if (sub.equals("install") && lastIndex != null) {
                for (Updater.Offer o : updater.installable(installed(), lastIndex)) out.add(o.release().id);
            } else if (sub.equals("auto")) {
                out.add("on");
                out.add("off");
            } else if (sub.equals("ignore")) {
                for (Updater.Installed p : installed()) out.add(p.id());
            } else if (sub.equals("unignore")) {
                out.addAll(updater.config.ignored);
            }
            out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(pre));
        }
        return out;
    }

    /**
     * Paper: the version list in tab completion shows "導入済み" (and "最新") next to the versions. Only when the
     * player has the permission and the list is known; everything else is left to onTabComplete.
     */
    @EventHandler
    public void onAsyncTab(com.destroystokyo.paper.event.server.AsyncTabCompleteEvent e) {
        if (!e.isCommand() || !e.getSender().hasPermission(PERM)) return;
        String buf = e.getBuffer();
        if (buf.startsWith("/")) buf = buf.substring(1);
        String[] parts = buf.split(" ", -1);
        if (parts.length != 3) return;
        String label = parts[0].toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':');
        if (colon >= 0) label = label.substring(colon + 1);
        if (!label.equals("update") && !label.equals("cupdate") && !label.equals("cu") && !label.equals("claudeupdater")) return;
        List<Updater.Release> list = lastAll.get(parts[1].toLowerCase(Locale.ROOT));
        if (list == null) return;
        String installedVer = null;
        for (Updater.Installed p : installed()) if (p.id().equals(parts[1].toLowerCase(Locale.ROOT))) installedVer = p.version();
        List<com.destroystokyo.paper.event.server.AsyncTabCompleteEvent.Completion> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Updater.Release r = list.get(i);
            if (!r.version.toLowerCase(Locale.ROOT).startsWith(parts[2].toLowerCase(Locale.ROOT))) continue;
            String tip = installedVer != null && Versions.compare(r.version, installedVer) == 0 ? "導入済み" : (i == 0 ? "最新" : null);
            out.add(tip == null
                    ? com.destroystokyo.paper.event.server.AsyncTabCompleteEvent.Completion.completion(r.version)
                    : com.destroystokyo.paper.event.server.AsyncTabCompleteEvent.Completion.completion(r.version, Component.text(tip)));
        }
        e.completions(out);
        e.setHandled(true);
    }

    // ---- operators joining ------------------------------------------------------------------------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (updater == null || !updater.config.notifyOps || !p.hasPermission(PERM)) return;
        List<Updater.Offer> shown = new ArrayList<>();
        for (Updater.Offer o : lastUpdates) if (!updater.config.ignored.contains(o.release().id)) shown.add(o);
        if (shown.isEmpty()) return;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline()) return;
            p.sendMessage(Component.text("[Claude MOD Updater] ", NamedTextColor.GOLD)
                    .append(Component.text("新しい版があるプラグインが " + shown.size() + " 個あります。", NamedTextColor.WHITE))
                    .append(Component.text(" [見る]", NamedTextColor.GREEN).clickEvent(ClickEvent.runCommand(CMD + " check"))));
        }, 40L);
    }

    // ---- helpers ----------------------------------------------------------------------------------

    private void sync(Runnable r) {
        if (Bukkit.isPrimaryThread()) r.run();
        else Bukkit.getScheduler().runTask(this, r);
    }

    private static Component info(String s) {
        return Component.text("[Claude MOD Updater] ", NamedTextColor.GOLD).append(Component.text(s, NamedTextColor.WHITE));
    }

    private static Component ok(String s) {
        return Component.text("[Claude MOD Updater] ", NamedTextColor.GOLD).append(Component.text(s, NamedTextColor.GREEN));
    }

    private static Component err(String s) {
        return Component.text("[Claude MOD Updater] ", NamedTextColor.GOLD).append(Component.text(s, NamedTextColor.RED));
    }
}
