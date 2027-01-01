package com.eeeeeeruki.callai;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * AIに渡す、いまのゲームの様子（話しかけたプレイヤーの状態・時間・ほかのプレイヤー・使えるコマンド）。
 */
public final class GameInfo {
    private GameInfo() {}

    /** systemPrompt の後ろに付ける、いまの様子（サーバーのスレッドで呼んでください） */
    public static String promptFor(ServerPlayer player) {
        Player p = player.bukkit();
        String name = p.getName();
        StringBuilder sb = new StringBuilder("\n\n【いまのゲームの様子】（質問に答えるときに使ってください）");

        sb.append("\n").append(name).append("の状態: ")
                .append("ディメンション ").append(dimension(p))
                .append("、座標 ").append(player.getBlockX()).append(" ").append(player.getBlockY()).append(" ").append(player.getBlockZ())
                .append("、体力 ").append(fmt(player.getHealth())).append("/").append(fmt(player.getMaxHealth()))
                .append("、空腹度 ").append(p.getFoodLevel()).append("/20")
                .append("（隠し満腹度 ").append(fmt(p.getSaturation())).append("）")
                .append("、経験値レベル ").append(p.getLevel())
                .append("、ゲームモード ").append(p.getGameMode().name().toLowerCase(Locale.ROOT))
                .append("、権限レベル ").append(player.permissionLevel());
        sb.append("\n").append(name).append("のエフェクト: ").append(effects(p));

        World w = p.getWorld();
        long dayTime = w.getFullTime();
        long t = Math.floorMod(w.getTime(), 24000L);
        long minutes = ((t + 6000L) % 24000L) * 1440L / 24000L;
        String weather = w.isThundering() ? "雷雨" : w.hasStorm() ? "雨" : "晴れ";
        sb.append("\n時間: ").append(dayTime / 24000L + 1).append("日目 ")
                .append(String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60))
                .append("（").append(t < 12000 ? "昼" : t < 13000 ? "夕方" : t < 23000 ? "夜" : "明け方").append("）")
                .append("、天気 ").append(weather);

        List<String> others = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) others.add(o.getName() + "（" + dimension(o) + "）");
        sb.append("\nオンラインのプレイヤー（").append(others.size()).append("人）: ").append(String.join("、", others));
        return sb.toString();
    }

    /** AIが実行できるコマンドの一覧（あまり変わらないので、AIへの指示の前のほうに置く） */
    public static String commandList(ServerPlayer player) {
        if (Saver.on()) return "";
        return "\n\n【使えるコマンドの一覧】\n" + commands(player);
    }

    private static String commands(ServerPlayer player) {
        boolean canRun = CommandRunner.allowed(false) || CommandRunner.allowed(true);
        int level = canRun ? CommandRunner.levelFor(player) : player.permissionLevel();
        Set<String> blocked = CommandRunner.blocked();
        Set<String> names = new TreeSet<>();
        for (Map.Entry<String, Command> e : Bukkit.getCommandMap().getKnownCommands().entrySet()) {
            String n = e.getKey();
            if (n.contains(":") || blocked.contains(n)) continue;
            // 同じコマンドの別名は送らない
            if (!n.equalsIgnoreCase(e.getValue().getName())) continue;
            if (usable(player, e.getValue(), level)) names.add(n);
        }
        return (canRun ? "あなたが実行できるコマンド（権限レベル " + level + "）: "
                : "このプレイヤーが使えるコマンド（あなたは実行できません）: ")
                + String.join(", ", names);
    }

    private static boolean usable(ServerPlayer player, Command cmd, int level) {
        if (!cmd.testPermissionSilent(player.bukkit())) return false;
        return level >= 2 || CommandRunner.openToEveryone(cmd);
    }

    private static String effects(Player p) {
        List<String> list = new ArrayList<>();
        for (PotionEffect e : p.getActivePotionEffects()) {
            String dur = e.isInfinite() ? "無限" : (e.getDuration() / 20) + "秒";
            list.add(e.getType().getKey().getKey() + " " + (e.getAmplifier() + 1) + "（残り" + dur + "）");
        }
        return list.isEmpty() ? "なし" : String.join("、", list);
    }

    private static String dimension(Player p) {
        return p.getWorld().getKey().toString();
    }

    private static String fmt(float v) {
        return v == Math.floor(v) ? String.valueOf((int) v) : String.format(Locale.ROOT, "%.1f", v);
    }

    /** かんたんモード用の、短い様子 */
    public static String liteStatus(ServerPlayer player) {
        Player p = player.bukkit();
        World ow = Bukkit.getWorlds().get(0);
        long t = Math.floorMod(ow.getTime(), 24000L);
        long minutes = ((t + 6000L) % 24000L) * 1440L / 24000L;
        World.Environment env = p.getWorld().getEnvironment();
        String dimJa = env == World.Environment.NORMAL ? "オーバーワールド"
                : env == World.Environment.NETHER ? "ネザー"
                : env == World.Environment.THE_END ? "エンド" : dimension(p);
        List<String> others = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) others.add(o.getName());
        return "- いる場所: " + dimJa + "（x " + player.getBlockX() + ", y " + player.getBlockY() + ", z " + player.getBlockZ() + "）\n"
                + "- 体力 " + fmt(player.getHealth()) + "/" + fmt(player.getMaxHealth())
                + "、空腹度 " + p.getFoodLevel() + "/20、レベル " + p.getLevel() + "\n"
                + "- エフェクト: " + effects(p) + "\n"
                + "- 時間: " + (t < 12000 ? "昼" : t < 13000 ? "夕方" : t < 23000 ? "夜" : "明け方")
                + String.format(Locale.ROOT, "（%02d:%02d）", minutes / 60, minutes % 60)
                + "、天気: " + (ow.isThundering() ? "雷雨" : ow.hasStorm() ? "雨" : "晴れ") + "\n"
                + "- サーバーにいる人: " + String.join("、", others) + "\n";
    }

    private static final String[] LITE_COMMANDS = {
            "time", "weather", "give", "tp", "effect", "gamemode", "summon", "kill", "clear",
            "xp", "experience", "enchant", "setblock", "fill", "locate", "spawnpoint", "difficulty",
            "say", "title", "particle", "playsound", "heal"
    };

    /** かんたんモードで見せる、よく使うコマンドのうち実行できるもの */
    public static String liteCommands(ServerPlayer player) {
        int level = CommandRunner.levelFor(player);
        Set<String> blocked = CommandRunner.blocked();
        List<String> names = new ArrayList<>();
        for (String n : LITE_COMMANDS) {
            if (blocked.contains(n)) continue;
            Command cmd = Bukkit.getCommandMap().getCommand(n);
            if (cmd != null && usable(player, cmd, level)) names.add("/" + n);
        }
        return names.isEmpty() ? "（使えるコマンドがありません）" : String.join(" ", names);
    }

    /** コンソール（管理者）と話す時の、サーバーの様子 */
    public static String promptForServer(MinecraftServer server) {
        org.bukkit.World w = Bukkit.getWorlds().get(0);
        long day = w.getFullTime() / 24000L + 1;
        long t = Math.floorMod(w.getTime(), 24000L);
        String weather = w.isThundering() ? "雷雨" : w.hasStorm() ? "雨" : "晴れ";
        long minutes = ((t + 6000L) % 24000L) * 1440L / 24000L;
        List<String> players = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            players.add(p.getName() + "（" + dimension(p) + " " + p.getLocation().getBlockX() + " " + p.getLocation().getBlockY() + " " + p.getLocation().getBlockZ()
                    + "、" + p.getGameMode().name().toLowerCase(Locale.ROOT) + "、体力 " + fmt((float) p.getHealth()) + (p.isOp() ? "、OP" : "") + "）");
        }
        return "\n\n【いまのサーバーの様子】（質問に答えるときに使ってください）"
                + "\n時間（オーバーワールド）: " + day + "日目 " + String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60) + "、天気 " + weather
                + "\nオンラインのプレイヤー（" + players.size() + "人）: " + (players.isEmpty() ? "なし" : String.join("、", players));
    }

    /** コンソールとしてAIが実行できるコマンドの名前 */
    public static String commandListServer(MinecraftServer server) {
        if (Saver.on()) return "";
        Set<String> blocked = Console.unlimited() ? Set.of() : CommandRunner.blocked();
        Set<String> names = new TreeSet<>();
        for (Map.Entry<String, Command> e : Bukkit.getCommandMap().getKnownCommands().entrySet()) {
            String n = e.getKey();
            if (!n.contains(":") && !blocked.contains(n) && n.equalsIgnoreCase(e.getValue().getName())) names.add(n);
        }
        return "\n\n【使えるコマンドの一覧】\n" + String.join(", ", names);
    }
}
