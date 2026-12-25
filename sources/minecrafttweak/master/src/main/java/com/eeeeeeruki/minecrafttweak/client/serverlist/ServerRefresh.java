//#file-if LISTREFRESH
package com.eeeeeeruki.minecrafttweak.client.serverlist;

import com.eeeeeeruki.minecrafttweak.core.Workers;
import com.eeeeeeruki.minecrafttweak.feature.client.ServerListRefreshFeature;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.net.UnknownHostException;
import java.util.concurrent.ExecutorService;

/**
 * マルチプレイの一覧の自動更新（見えている行だけ）。
 * 写し（ServerData の別のもの）に対して問い合わせて、結果が出てから元の行へ写す。
 * だから「応答待ち」の表示にはならず、結果だけが入れかわる。
 */
public final class ServerRefresh {
    /** つながらないサーバーは、1件あたり最大30秒ほどスレッドを使う */
    private static final ExecutorService WORKER = Workers.pool("minEcraft twEEk server list", 8);
    /** つながったのに返事がないとき、あきらめるまで */
    private static final long NO_ANSWER_MS = 15_000;
    /** 名前が見つからないなどで失敗したとき、次に試すまで（毎回ログにエラーが出るので、間をあける） */
    private static final long FAILED_WAIT_MS = 30_000;

    private ServerRefresh() {
    }

    /** 1行ごとの状態。ゲームのスレッドだけで使う（volatile のものを除く）。 */
    public static final class Slot {
        private long next = -1;
        private Try running;
    }

    /** 1回の問い合わせ */
    private static final class Try {
        final ServerData copy;
        volatile boolean answered, iconChanged;
        volatile Component error;
        volatile long asked;
        long failedAt;

        Try(ServerData from) {
            copy = new ServerData(from.name, from.ip, from.type());
            copy.setIconBytes(from.getIconBytes());
            copy.status = null; // 返事か失敗が来ると入る
        }
    }

    /** 行を描くたびに呼ばれる。 */
    public static void onRender(Slot slot, JoinMultiplayerScreen screen, ServerData data, Runnable refresh, Runnable save) {
        long now = Util.getMillis();
        if (slot.running != null) {
            finish(slot, data, now, refresh, save);
            return;
        }
        if (!ServerListRefreshFeature.on() || data.state() == ServerData.State.INITIAL) {
            slot.next = -1;
            return;
        }
        if (slot.next < 0) {
            // はじめの1回はゲーム本体の問い合わせ。応答待ちのまま止まっている行も、しばらくしたら試す
            slot.next = now + (data.state() == ServerData.State.PINGING ? NO_ANSWER_MS : ServerListRefreshFeature.intervalMs());
            return;
        }
        if (data.state() != ServerData.State.PINGING) {
            slot.next = Math.min(slot.next, now + Math.max(ServerListRefreshFeature.intervalMs(), FAILED_WAIT_MS));
        }
        if (now < slot.next) {
            return;
        }
        Try t = new Try(data);
        slot.running = t;
        WORKER.execute(() -> {
            try {
                screen.getPinger().pingServer(t.copy, () -> t.iconChanged = true, () -> t.answered = true);
            } catch (UnknownHostException e) {
                t.error = Component.translatable("multiplayer.status.cannot_resolve").withColor(-65536);
            } catch (Exception e) {
                t.error = Component.translatable("multiplayer.status.cannot_connect").withColor(-65536);
            }
            t.asked = Util.getMillis();
        });
    }

    private static void finish(Slot slot, ServerData data, long now, Runnable refresh, Runnable save) {
        Try t = slot.running;
        ServerData c = t.copy;
        long wait = ServerListRefreshFeature.intervalMs();
        if (t.answered) {
            data.setState(c.protocol == SharedConstants.getCurrentVersion().getProtocolVersion()
                    ? ServerData.State.SUCCESSFUL : ServerData.State.INCOMPATIBLE);
            data.ping = c.ping;
            data.playerList = c.playerList;
            copy(c, data);
            if (t.iconChanged) {
                data.setIconBytes(c.getIconBytes());
                save.run();
            }
        } else if (c.state() == ServerData.State.INCOMPATIBLE) {
            // とても古いサーバーからの返事
            data.setState(ServerData.State.INCOMPATIBLE);
            data.playerList = c.playerList;
            copy(c, data);
        } else if (t.error != null) {
            down(data, t.error);
        } else if (t.asked != 0 && c.status == CommonComponents.EMPTY) {
            // 失敗。古いサーバーとしての返事を、少しだけ待つ
            if (t.failedAt == 0) {
                t.failedAt = now;
            }
            if (now - t.failedAt < 2000) {
                return;
            }
            down(data, c.motd);
            wait = Math.max(wait, FAILED_WAIT_MS);
        } else if (t.asked != 0 && now - t.asked > NO_ANSWER_MS) {
            down(data, Component.translatable("multiplayer.status.cannot_connect").withColor(-65536));
        } else {
            return; // まだ待っている（前の結果を出したまま）
        }
        slot.running = null;
        slot.next = now + wait;
        refresh.run();
    }

    private static void copy(ServerData from, ServerData to) {
        to.motd = from.motd;
        to.status = from.status == null ? CommonComponents.EMPTY : from.status;
        to.players = from.players;
        to.version = from.version;
        to.protocol = from.protocol;
        if (from.neoForgeData != null) {
            to.neoForgeData = from.neoForgeData;
        }
    }

    private static void down(ServerData data, Component why) {
        data.setState(ServerData.State.UNREACHABLE);
        data.motd = why;
        data.status = CommonComponents.EMPTY;
        data.players = null;
        data.playerList = java.util.List.of();
    }
}
