//#file-if RESTART
package com.eeeeeeruki.minecrafttweak.server.restart;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.world.RestartNoticeFeature;
import com.eeeeeeruki.minecrafttweak.network.RestartNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 再起動の予告と停止（専用サーバーだけ）。1秒ごとに見て、決めた秒数の前になったら予告する。
 * 時間になったら、twEEk のある人には「いまから再起動」を送ってから切断し、サーバーを止める。
 * 立ち上げなおすのは lazymc（だれかが入りなおすとサーバーを起こす）や起動スクリプトの役目。
 */
public final class RestartScheduler {
    private static long target = -1;
    private static boolean byCommand;
    private static final Set<Integer> WARNED = new HashSet<>();
    private static String lastAuto = "";
    private static int ticks;
    private static boolean stopping;
    /** 再起動の何秒前に save-all をするか */
    private static final int SAVE_AT = 5;
    private static boolean saved;

    private RestartScheduler() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(RestartScheduler::onTick);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            target = -1;
            WARNED.clear();
            stopping = false;
            saved = false;
        });
    }

    private static void onTick(ServerTickEvent.Post event) {
        if (++ticks % 20 != 0) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (!server.isDedicatedServer() || stopping) {
            return;
        }
        if (!RestartNoticeFeature.on()) {
            if (target > 0) {
                cancel(server); // オフにしたら予告も止めて、取りやめを知らせる
            }
            return;
        }
        long now = System.currentTimeMillis();
        if (target < 0) {
            checkSchedule(server, now);
        }
        if (target > 0) {
            step(server, now);
        }
    }

    // ---------------------------------------------------------------- 時刻の指定

    private static void checkSchedule(MinecraftServer server, long now) {
        String spec = RestartNoticeFeature.get(RestartNoticeFeature.INSTANCE.times, "");
        if (spec == null || spec.isBlank()) {
            return;
        }
        long lead = (warnings().isEmpty() ? 60 : warnings().get(0)) * 1000L + 1000L;
        ZoneId zone = ZoneId.systemDefault();
        LocalDateTime nowTime = LocalDateTime.now(zone);
        for (String part : spec.split("[,、\\s]+")) {
            LocalTime t = parseTime(part);
            if (t == null) {
                continue;
            }
            LocalDateTime at = LocalDateTime.of(LocalDate.now(zone), t);
            if (!at.isAfter(nowTime)) {
                at = at.plusDays(1);
            }
            long ms = at.atZone(zone).toInstant().toEpochMilli();
            String key = at.toString();
            if (ms - now <= lead && !key.equals(lastAuto)) {
                lastAuto = key;
                start(server, ms, false);
                return;
            }
        }
    }

    private static LocalTime parseTime(String s) {
        try {
            String[] hm = s.trim().replace('：', ':').split(":");
            if (hm.length != 2) {
                return null;
            }
            return LocalTime.of(Integer.parseInt(hm[0].trim()), Integer.parseInt(hm[1].trim()));
        } catch (Exception e) {
            return null;
        }
    }

    /** 予告する秒数（大きい順）。 */
    private static List<Integer> warnings() {
        List<Integer> list = new ArrayList<>();
        String spec = RestartNoticeFeature.get(RestartNoticeFeature.INSTANCE.warnings, "600,300,60,30,10,5,3,2,1");
        for (String part : spec.split("[,、\\s]+")) {
            try {
                int v = Integer.parseInt(part.trim());
                if (v > 0 && !list.contains(v)) {
                    list.add(v);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        list.sort((a, b) -> b - a);
        return list;
    }

    // ---------------------------------------------------------------- 予告

    /** 再起動を予約する。command なら、すぐに一度予告する。 */
    public static void start(MinecraftServer server, long at, boolean command) {
        target = at;
        byCommand = command;
        saved = false;
        WARNED.clear();
        int remaining = remaining(System.currentTimeMillis());
        for (int w : warnings()) {
            if (w >= remaining) {
                WARNED.add(w);
            }
        }
        MinecraftTweak.LOGGER.info("[twEEk] Server restart scheduled in {} s", remaining);
        if (command) {
            announce(server, remaining);
        }
    }

    public static boolean cancel(MinecraftServer server) {
        if (target < 0) {
            return false;
        }
        target = -1;
        WARNED.clear();
        MinecraftTweak.LOGGER.info("[twEEk] Server restart cancelled");
        announce(server, -1);
        return true;
    }

    /** あと何秒か（予約がなければ -1）。 */
    public static int remaining() {
        return target < 0 ? -1 : remaining(System.currentTimeMillis());
    }

    private static int remaining(long now) {
        return (int) Math.max(0, Math.ceil((target - now) / 1000.0));
    }

    private static void step(MinecraftServer server, long now) {
        int remaining = remaining(now);
        if (remaining <= 0) {
            restartNow(server);
            return;
        }
        Integer due = null;
        for (int w : warnings()) {
            if (remaining <= w && !WARNED.contains(w)) {
                due = due == null ? w : Math.min(due, w);
                WARNED.add(w);
            }
        }
        if (due != null) {
            announce(server, due);
        }
        // 予告を出してから保存する（保存で一瞬止まっても、予告が遅れないように）
        if (remaining <= SAVE_AT && !saved) {
            saved = true;
            MinecraftTweak.LOGGER.info("[twEEk] Running save-all before the restart");
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "save-all");
        }
    }

    private static void announce(MinecraftServer server, int seconds) {
        for (ServerPlayer p : new ArrayList<>(server.getPlayerList().getPlayers())) {
            if (RestartNetwork.canSend(p)) {
                RestartNetwork.send(p, seconds);
            } else {
                String text = seconds < 0 ? "サーバーの再起動は取りやめになりました。" : "サーバーは" + jp(seconds) + "後に再起動します。";
                p.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.YELLOW));
            }
        }
        if (seconds > 0) {
            MinecraftTweak.LOGGER.info("[twEEk] Server restarts in {} s", seconds);
        }
    }

    /** twEEk のない人やコンソール向けの、時間の書き方。 */
    public static String jp(int seconds) {
        int m = seconds / 60;
        int s = seconds % 60;
        if (m > 0 && s > 0) {
            return m + "分" + s + "秒";
        }
        return m > 0 ? m + "分" : s + "秒";
    }

    // ---------------------------------------------------------------- 停止

    private static void restartNow(MinecraftServer server) {
        stopping = true;
        target = -1;
        MinecraftTweak.LOGGER.info("[twEEk] Restarting the server (stopping now; lazymc or the start script starts it again)");
        Component kick = Component.translatableWithFallback("minecrafttweak.restart.kick",
                "サーバーを再起動しています。少しあとで入りなおしてください。");
        for (ServerPlayer p : new ArrayList<>(server.getPlayerList().getPlayers())) {
            if (RestartNetwork.canSend(p)) {
                RestartNetwork.send(p, 0);
            }
            p.connection.disconnect(kick);
        }
        server.halt(false);
    }
}
