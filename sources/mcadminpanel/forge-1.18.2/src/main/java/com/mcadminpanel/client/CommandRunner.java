package com.mcadminpanel.client;

import com.mcadminpanel.Txt;
import com.mcadminpanel.config.ClientConfig;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Sends commands as the local player (so vanilla permission checks apply) and keeps history/favorites. */
public final class CommandRunner {
    private static final int HISTORY_SIZE = 20;
    private static final Deque<String> HISTORY = new ArrayDeque<>();

    private CommandRunner() {
    }

    public static String normalize(String command) {
        String c = command.trim();
        while (c.startsWith("/")) c = c.substring(1);
        return c;
    }

    public static boolean run(String command) {
        String c = normalize(command);
        var mc = Minecraft.getInstance();
        if (c.isEmpty() || mc.player == null) return false;
        mc.player.chat("/" + c);
        HISTORY.remove(c);
        HISTORY.addFirst(c);
        while (HISTORY.size() > HISTORY_SIZE) HISTORY.removeLast();
        ClientState.setStatus(Txt.translatable("mcadminpanel.command.sent", "/" + c), true);
        return true;
    }

    public static List<String> history() {
        return List.copyOf(HISTORY);
    }

    public static List<String> favorites() {
        return ClientConfig.FAVORITES.get().stream().map(String::valueOf).toList();
    }

    public static boolean isFavorite(String command) {
        return favorites().contains(normalize(command));
    }

    public static void toggleFavorite(String command) {
        String c = normalize(command);
        if (c.isEmpty()) return;
        List<String> list = new ArrayList<>(favorites());
        if (!list.remove(c)) list.add(c);
        ClientConfig.setAndSave(ClientConfig.FAVORITES, list);
    }

    public static String customSlot(int index) {
        return ClientConfig.CUSTOM_SLOTS.get(index).get();
    }

    public static void setCustomSlot(int index, String command) {
        ClientConfig.setAndSave(ClientConfig.CUSTOM_SLOTS.get(index), normalize(command));
    }
}
