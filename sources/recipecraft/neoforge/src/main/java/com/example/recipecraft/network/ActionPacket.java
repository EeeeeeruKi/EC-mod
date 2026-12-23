package com.example.recipecraft.network;

import com.example.recipecraft.RecipeCraft;
import com.example.recipecraft.server.ServerActions;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * クライアント → サーバー。レシピの読み込み/保存/削除/復元/反映の依頼。
 * defer=true なら編集は溜めておき APPLY でまとめてファイルに書いて反映する。
 * saveOnly=true ならファイルには書くが、反映は APPLY まで行わない。
 */
public record ActionPacket(Action action, ResourceLocation id, String json, boolean defer, boolean saveOnly)
        implements CustomPacketPayload {
    /** BACKUP_* は後から末尾に足した（番号は変えない）。バックアップの番号は id の path に入れる。 */
    public enum Action {LOAD, SAVE, DELETE, RESTORE, APPLY, BACKUP_LIST, BACKUP_CREATE, BACKUP_LOAD, BACKUP_DELETE,
        BACKUP_EXPORT, BACKUP_IMPORT}

    public static final Type<ActionPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(RecipeCraft.MODID, "action"));

    /** サーバー宛てのパケットは大きすぎると切断されるので、文字数は余裕を持たせる。 */
    public static final int MAX_JSON_CHARS = 30000;

    public static final StreamCodec<RegistryFriendlyByteBuf, ActionPacket> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ActionPacket decode(RegistryFriendlyByteBuf buf) {
            Action action = buf.readEnum(Action.class);
            ResourceLocation id = buf.readResourceLocation();
            String json = buf.readUtf(MAX_JSON_CHARS);
            boolean defer = buf.readBoolean();
            boolean saveOnly = buf.readBoolean();
            return new ActionPacket(action, id, json, defer, saveOnly);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, ActionPacket packet) {
            buf.writeEnum(packet.action);
            buf.writeResourceLocation(packet.id);
            buf.writeUtf(packet.json, MAX_JSON_CHARS);
            buf.writeBoolean(packet.defer);
            buf.writeBoolean(packet.saveOnly);
        }
    };

    public ActionPacket(Action action, ResourceLocation id, String json, boolean defer) {
        this(action, id, json, defer, false);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ActionPacket packet, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            ServerActions.handle(player, packet);
        }
    }
}
