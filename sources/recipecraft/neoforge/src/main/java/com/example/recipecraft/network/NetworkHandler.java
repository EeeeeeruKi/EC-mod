package com.example.recipecraft.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class NetworkHandler {
    /** 通信バージョン。パケットの形を変えたら上げる（違うバージョン同士は接続時にはじかれる）。 */
    private static final String PROTOCOL = "1";

    private NetworkHandler() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL);
        registrar.playToServer(ActionPacket.TYPE, ActionPacket.STREAM_CODEC, ActionPacket::handle);
        registrar.playToClient(ResultPacket.TYPE, ResultPacket.STREAM_CODEC, ResultPacket::handle);
        registrar.playToServer(EditorStatePacket.TYPE, EditorStatePacket.STREAM_CODEC, EditorStatePacket::handle);
        registrar.playToClient(RecipeSyncPacket.TYPE, RecipeSyncPacket.STREAM_CODEC, RecipeSyncPacket::handle);
        // 無くても接続できるパケット（古い版との互換のため、必ず optional にする）
        event.registrar(PROTOCOL).optional().playToClient(MarksPacket.TYPE, MarksPacket.STREAM_CODEC, MarksPacket::handle);
    }
}
