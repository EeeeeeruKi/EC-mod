package com.mcadminpanel.client;

import com.mcadminpanel.client.screen.AdminPanelScreen;
import com.mcadminpanel.data.ConfigEntryData;
import com.mcadminpanel.data.GameRuleEntry;
import com.mcadminpanel.data.ModFileState;
import com.mcadminpanel.data.PlayerSnapshot;
import com.mcadminpanel.network.C2SPayloads;
import com.mcadminpanel.network.S2CPayloads;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/** Client-side copy of what the server told us, plus helpers for talking to it. */
public final class ClientState {
    private static int requiredLevel = 2;
    private static int sensitiveLevel = 3;
    private static List<PlayerSnapshot> players = List.of();
    private static final Map<UUID, List<ItemStack>> INVENTORIES = new HashMap<>();
    @Nullable
    private static List<GameRuleEntry> gameRules;
    @Nullable
    private static List<ConfigEntryData> serverConfigs;
    private static boolean serverConfigsEditable;
    @Nullable
    private static List<ModFileState> serverModFiles;
    private static boolean serverModFilesEditable;
    @Nullable
    private static Component status;
    private static boolean statusOk = true;
    private static long statusTime;

    private ClientState() {
    }

    public static void reset() {
        requiredLevel = 2;
        sensitiveLevel = 3;
        players = List.of();
        INVENTORIES.clear();
        gameRules = null;
        serverConfigs = null;
        serverModFiles = null;
        status = null;
        AdminPanelScreen.clearSessionState();
    }

    public static void handle(CustomPacketPayload payload) {
        switch (payload) {
            case S2CPayloads.Hello h -> {
                requiredLevel = h.requiredLevel();
                sensitiveLevel = h.sensitiveLevel();
            }
            case S2CPayloads.Players p -> players = p.players();
            case S2CPayloads.Inventory i -> INVENTORIES.put(i.player(), i.items());
            case S2CPayloads.GameRules g -> gameRules = g.rules();
            case S2CPayloads.ServerConfigs c -> {
                serverConfigs = c.entries();
                serverConfigsEditable = c.editable();
            }
            case S2CPayloads.ModFiles f -> {
                serverModFiles = f.files();
                serverModFilesEditable = f.editable();
            }
            case S2CPayloads.Result r -> setStatus(r.message(), r.ok());
            default -> {
                return;
            }
        }
        if (Minecraft.getInstance().screen instanceof AdminPanelScreen screen) {
            screen.onDataChanged();
        }
    }

    // ---- connection & permissions ----

    @Nullable
    private static ClientPacketListener connection() {
        return Minecraft.getInstance().getConnection();
    }

    /** True if the server has this mod installed (so panel packets are understood). */
    public static boolean serverHasMod() {
        ClientPacketListener c = connection();
        return c != null && c.hasChannel(C2SPayloads.PanelState.TYPE);
    }

    /** True if the server understands this payload (it may run an older version of this mod). */
    public static boolean serverSupports(CustomPacketPayload.Type<?> type) {
        ClientPacketListener c = connection();
        return c != null && c.hasChannel(type);
    }

    public static boolean canUsePanel() {
        var player = Minecraft.getInstance().player;
        return player != null && player.hasPermissions(requiredLevel);
    }

    public static boolean canUseSensitive() {
        var player = Minecraft.getInstance().player;
        return canUsePanel() && player != null && player.hasPermissions(sensitiveLevel);
    }

    /** Sends a payload if the server understands it; otherwise shows a status message. */
    public static boolean send(CustomPacketPayload payload) {
        ClientPacketListener c = connection();
        if (c == null || !c.hasChannel(payload.type())) {
            setStatus(Component.translatable("mcadminpanel.error.server_missing_mod"), false);
            return false;
        }
        PacketDistributor.sendToServer(payload);
        return true;
    }

    public static void sendPanelState(boolean open, Optional<UUID> focus) {
        if (serverHasMod()) PacketDistributor.sendToServer(new C2SPayloads.PanelState(open, focus));
    }

    public static void request(C2SPayloads.RequestKind kind) {
        if (serverHasMod()) PacketDistributor.sendToServer(new C2SPayloads.Request(kind));
    }

    // ---- data ----

    public static List<PlayerSnapshot> players() {
        return players;
    }

    @Nullable
    public static List<ItemStack> inventory(UUID player) {
        return INVENTORIES.get(player);
    }

    @Nullable
    public static List<GameRuleEntry> gameRules() {
        return gameRules;
    }

    @Nullable
    public static List<ConfigEntryData> serverConfigs() {
        return serverConfigs;
    }

    public static boolean serverConfigsEditable() {
        return serverConfigsEditable;
    }

    /** Popular mods' config files on the server, or null if not received (yet). */
    @Nullable
    public static List<ModFileState> serverModFiles() {
        return serverModFiles;
    }

    public static boolean serverModFilesEditable() {
        return serverModFilesEditable;
    }

    // ---- status line ----

    public static void setStatus(Component message, boolean ok) {
        status = message;
        statusOk = ok;
        statusTime = System.currentTimeMillis();
        if (!(Minecraft.getInstance().screen instanceof AdminPanelScreen) && Minecraft.getInstance().player != null) {
            Minecraft.getInstance().player.displayClientMessage(message, true);
        }
    }

    @Nullable
    public static Component status() {
        return status != null && System.currentTimeMillis() - statusTime < 8000 ? status : null;
    }

    public static boolean statusOk() {
        return statusOk;
    }
}
