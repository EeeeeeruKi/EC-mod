package com.example.recipecraft.network;

import com.example.recipecraft.RecipeCraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class NetworkHandler {
    /**
     * 通信バージョン。これを変えると古い版のmodとは接続できなくなるので、変えないこと
     * （パケットの追加・末尾へのフィールド追加は、この番号を変えずに互換を保ってやる）。
     */
    private static final String PROTOCOL = "4";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RecipeCraft.MODID, "main"),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals);

    /**
     * 機能の確認用チャンネル（パケットは無い）。相手がこのチャンネルを持っていれば、バックアップ機能に対応している。
     * 相手に無くても接続はできる（古い版とも互換。上の通信番号も変えていない）。
     */
    public static final SimpleChannel FEATURES = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RecipeCraft.MODID, "features"),
            () -> "1",
            NetworkRegistry.acceptMissingOr("1"),
            NetworkRegistry.acceptMissingOr("1"));

    /** 「RecipeCrafterによるレシピ」の表示用（{@link MarksPacket}）。相手に無くても接続できる。 */
    public static final SimpleChannel MARKS = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RecipeCraft.MODID, "marks"),
            () -> "1",
            NetworkRegistry.acceptMissingOr("1"),
            NetworkRegistry.acceptMissingOr("1"));

    private NetworkHandler() {
    }

    public static void register() {
        int id = 0;
        CHANNEL.registerMessage(id++, ActionPacket.class,
                ActionPacket::encode, ActionPacket::decode, ActionPacket::handle);
        CHANNEL.registerMessage(id++, ResultPacket.class,
                ResultPacket::encode, ResultPacket::decode, ResultPacket::handle);
        CHANNEL.registerMessage(id++, EditorStatePacket.class,
                EditorStatePacket::encode, EditorStatePacket::decode, EditorStatePacket::handle);
        CHANNEL.registerMessage(id++, RecipeSyncPacket.class,
                RecipeSyncPacket::encode, RecipeSyncPacket::decode, RecipeSyncPacket::handle);
        MARKS.registerMessage(0, MarksPacket.class, MarksPacket::encode, MarksPacket::decode, MarksPacket::handle);
    }
}
