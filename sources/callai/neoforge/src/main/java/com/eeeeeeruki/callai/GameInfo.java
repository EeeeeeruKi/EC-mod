package com.eeeeeeruki.callai;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * AIに渡す、いまのゲームの様子（話しかけたプレイヤーの状態・時間・ほかのプレイヤー・使えるコマンド）。
 */
public final class GameInfo {
    private GameInfo() {}

    /** systemPrompt の後ろに付ける、いまの様子（サーバーのスレッドで呼んでください） */
    public static String promptFor(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        String name = player.getGameProfile().getName();
        StringBuilder sb = new StringBuilder("\n\n【いまのゲームの様子】（質問に答えるときに使ってください）");

        // 話しかけたプレイヤー
        sb.append("\n").append(name).append("の状態: ")
                .append("ディメンション ").append(dimension(player))
                .append("、座標 ").append(player.getBlockX()).append(" ").append(player.getBlockY()).append(" ").append(player.getBlockZ())
                .append("、体力 ").append(fmt(player.getHealth())).append("/").append(fmt(player.getMaxHealth()))
                .append("、空腹度 ").append(player.getFoodData().getFoodLevel()).append("/20")
                .append("（隠し満腹度 ").append(fmt(player.getFoodData().getSaturationLevel())).append("）")
                .append("、経験値レベル ").append(player.experienceLevel)
                .append("、ゲームモード ").append(player.gameMode.getGameModeForPlayer().getName())
                .append("、権限レベル ").append(server.getProfilePermissions(player.getGameProfile()));
        sb.append("\n").append(name).append("のエフェクト: ").append(effects(player));

        // 時間と天気（そのプレイヤーのいるディメンション）
        ServerLevel level = player.serverLevel();
        long dayTime = level.getDayTime();
        long t = Math.floorMod(dayTime, 24000L);
        long minutes = ((t + 6000L) % 24000L) * 1440L / 24000L;
        String weather = level.isThundering() ? "雷雨" : level.isRaining() ? "雨" : "晴れ";
        sb.append("\n時間: ").append(dayTime / 24000L + 1).append("日目 ")
                .append(String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60))
                .append("（").append(t < 12000 ? "昼" : t < 13000 ? "夕方" : t < 23000 ? "夜" : "明け方").append("）")
                .append("、天気 ").append(weather);

        // オンラインのプレイヤー
        List<String> others = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            others.add(p.getGameProfile().getName() + "（" + dimension(p) + "）");
        }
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
        int level = canRun ? CommandRunner.levelFor(player)
                : player.getServer().getProfilePermissions(player.getGameProfile());
        CommandSourceStack src = player.createCommandSourceStack().withPermission(level).withSuppressedOutput();
        Set<String> blocked = CommandRunner.blocked();
        List<String> names = new ArrayList<>();
        player.getServer().getCommands().getDispatcher().getRoot().getChildren().forEach(node -> {
            String n = node.getName();
            // 同じコマンドの別名（tell と msg など）は送らない
            if (n.contains(":") || blocked.contains(n) || node.getRedirect() != null) return;
            if (node.canUse(src)) names.add(n);
        });
        names.sort(String::compareTo);
        return (canRun ? "あなたが実行できるコマンド（権限レベル " + level + "）: "
                : "このプレイヤーが使えるコマンド（あなたは実行できません）: ")
                + String.join(", ", names);
    }

    private static String effects(ServerPlayer player) {
        List<String> list = new ArrayList<>();
        for (MobEffectInstance e : player.getActiveEffects()) {
            String dur = e.isInfiniteDuration() ? "無限" : (e.getDuration() / 20) + "秒";
            list.add(effectName(e) + " " + (e.getAmplifier() + 1) + "（残り" + dur + "）");
        }
        return list.isEmpty() ? "なし" : String.join("、", list);
    }

    private static String effectName(MobEffectInstance e) {
        return e.getEffect().value().getDisplayName().getString();
    }

    private static String dimension(ServerPlayer p) {
        return p.level().dimension().location().toString();
    }

    private static String fmt(float v) {
        return v == Math.floor(v) ? String.valueOf((int) v) : String.format(Locale.ROOT, "%.1f", v);
    }

    /** かんたんモード用の、短い様子 */
    public static String liteStatus(ServerPlayer player) {
        net.minecraft.server.level.ServerLevel ow = player.getServer().overworld();
        long t = Math.floorMod(ow.getDayTime(), 24000L);
        long minutes = ((t + 6000L) % 24000L) * 1440L / 24000L;
        String dim = dimension(player);
        String dimJa = dim.equals("minecraft:overworld") ? "オーバーワールド"
                : dim.equals("minecraft:the_nether") ? "ネザー"
                : dim.equals("minecraft:the_end") ? "エンド" : dim;
        List<String> others = new ArrayList<>();
        for (ServerPlayer p : player.getServer().getPlayerList().getPlayers()) others.add(p.getGameProfile().getName());
        return "- いる場所: " + dimJa + "（x " + player.getBlockX() + ", y " + player.getBlockY() + ", z " + player.getBlockZ() + "）\n"
                + "- 体力 " + fmt(player.getHealth()) + "/" + fmt(player.getMaxHealth())
                + "、空腹度 " + player.getFoodData().getFoodLevel() + "/20、レベル " + player.experienceLevel + "\n"
                + "- エフェクト: " + effects(player) + "\n"
                + "- 時間: " + (t < 12000 ? "昼" : t < 13000 ? "夕方" : t < 23000 ? "夜" : "明け方")
                + String.format(Locale.ROOT, "（%02d:%02d）", minutes / 60, minutes % 60)
                + "、天気: " + (ow.isThundering() ? "雷雨" : ow.isRaining() ? "雨" : "晴れ") + "\n"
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
        CommandSourceStack src = player.createCommandSourceStack().withPermission(level).withSuppressedOutput();
        Set<String> blocked = CommandRunner.blocked();
        List<String> names = new ArrayList<>();
        for (String n : LITE_COMMANDS) {
            if (blocked.contains(n)) continue;
            var node = player.getServer().getCommands().getDispatcher().getRoot().getChild(n);
            if (node != null && node.canUse(src)) names.add("/" + n);
        }
        return names.isEmpty() ? "（使えるコマンドがありません）" : String.join(" ", names);
    }

    /** コンソール（管理者）と話す時の、サーバーの様子 */
    public static String promptForServer(MinecraftServer server) {
        ServerLevel w = server.overworld();
        long day = w.getDayTime() / 24000L + 1;
        long t = Math.floorMod(w.getDayTime(), 24000L);
        String weather = w.isThundering() ? "雷雨" : w.isRaining() ? "雨" : "晴れ";
        long minutes = ((t + 6000L) % 24000L) * 1440L / 24000L;
        List<String> players = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            players.add(p.getGameProfile().getName() + "（" + dimension(p) + " " + p.getBlockX() + " " + p.getBlockY() + " " + p.getBlockZ()
                    + "、" + p.gameMode.getGameModeForPlayer().getName() + "、体力 " + fmt(p.getHealth())
                    + "、権限レベル " + server.getProfilePermissions(p.getGameProfile()) + "）");
        }
        return "\n\n【いまのサーバーの様子】（質問に答えるときに使ってください）"
                + "\n時間（オーバーワールド）: " + day + "日目 " + String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60) + "、天気 " + weather
                + "\nオンラインのプレイヤー（" + players.size() + "人）: " + (players.isEmpty() ? "なし" : String.join("、", players));
    }

    /** コンソールとしてAIが実行できるコマンドの名前 */
    public static String commandListServer(MinecraftServer server) {
        if (Saver.on()) return "";
        Set<String> blocked = Console.unlimited() ? Set.of() : CommandRunner.blocked();
        CommandSourceStack src = server.createCommandSourceStack().withPermission(CommandRunner.consoleLevel()).withSuppressedOutput();
        Set<String> names = new java.util.TreeSet<>();
        server.getCommands().getDispatcher().getRoot().getChildren().forEach(node -> {
            String n = node.getName();
            if (!n.contains(":") && !blocked.contains(n) && node.getRedirect() == null && node.canUse(src)) names.add(n);
        });
        return "\n\n【使えるコマンドの一覧】\n" + String.join(", ", names);
    }
}
