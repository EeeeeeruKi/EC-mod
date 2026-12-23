package com.example.recipecraft.network;

import com.example.recipecraft.server.ServerActions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** クライアント → サーバー。レシピの読み込み/保存/削除/復元/反映の依頼。defer=true なら編集は溜めておき APPLY でまとめてファイルに書いて反映する。saveOnly=true ならファイルには書くが、反映は APPLY まで行わない。 */
public record ActionPacket(Action action, ResourceLocation id, String json, boolean defer, boolean saveOnly) {
    /** 古い版と同じ形で作る用（saveOnly なし）。 */
    public ActionPacket(Action action, ResourceLocation id, String json, boolean defer) {
        this(action, id, json, defer, false);
    }

    /** BACKUP_* は後から末尾に足した（番号は変えない）。バックアップの番号は id の path に入れる。 */
    public enum Action {LOAD, SAVE, DELETE, RESTORE, APPLY, BACKUP_LIST, BACKUP_CREATE, BACKUP_LOAD, BACKUP_DELETE,
        BACKUP_EXPORT, BACKUP_IMPORT}

    /** サーバー宛てのパケットは約32KBまでなので、文字数は余裕を持たせる。 */
    public static final int MAX_JSON_CHARS = 30000;

    public static void encode(ActionPacket packet, FriendlyByteBuf buf) {
        buf.writeEnum(packet.action);
        buf.writeResourceLocation(packet.id);
        buf.writeUtf(packet.json, MAX_JSON_CHARS);
        buf.writeBoolean(packet.defer);
        buf.writeBoolean(packet.saveOnly); // 末尾に足したフィールド（古い版は読まずに無視する）
    }

    public static ActionPacket decode(FriendlyByteBuf buf) {
        Action action = buf.readEnum(Action.class);
        ResourceLocation id = buf.readResourceLocation();
        String json = buf.readUtf(MAX_JSON_CHARS);
        // defer は後から末尾に足したフィールド。古い版のパケットには無いので、無ければ false
        boolean defer = buf.isReadable() && buf.readBoolean();
        // saveOnly も後から末尾に足したフィールド。無ければ false
        boolean saveOnly = buf.isReadable() && buf.readBoolean();
        return new ActionPacket(action, id, json, defer, saveOnly);
    }

    public static void handle(ActionPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
                ServerActions.handle(player, packet);
            }
        });
        context.setPacketHandled(true);
    }
}
