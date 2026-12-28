//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.voice.VoiceServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 読み上げの通信。サーバーにこのmodがなくても入れるように、なくてもいい通信（optional）にしている。
 * サーバーへの1回の通信は 32KB までなので、音声は 30000 バイトずつに分けて送る。
 *
 * - Status: 「自分のPCのエンジンで声を作れる・測った速さはこれ」（プレイヤー → サーバー）
 * - Audio: 作った声の一部（担当のプレイヤー → サーバー）
 * - DictEdit: サーバーの辞書を変える（OP レベル3 以上だけ）
 * - Dict: サーバーの辞書（サーバー → プレイヤー。これが届いたら、このサーバーは読み上げの中継をしている）
 * - Role: 担当の知らせ（サーバー → プレイヤー）
 * - Relay: 担当が作った声の一部（サーバー → みんな）
 */
public final class VoiceNetwork {
    public static final int CHUNK = 30000;
    private static boolean registered;

    private VoiceNetwork() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, path);
    }

    public record Status(boolean ready, int ms) implements CustomPacketPayload {
        public static final Type<Status> TYPE = new Type<>(id("voice_status"));
        public static final StreamCodec<FriendlyByteBuf, Status> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeBoolean(p.ready);
                    buf.writeVarInt(p.ms);
                },
                buf -> new Status(buf.readBoolean(), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 声の一部。total が 0 なら「作れなかった」。rate が 0 なら WAV ファイルのまま、そうでなければ 16bit モノラルの PCM（どちらも圧縮してある）。 */
    public record Audio(String jobId, int index, int total, int rate, int normMs, byte[] data) implements CustomPacketPayload {
        public static final Type<Audio> TYPE = new Type<>(id("voice_audio"));
        public static final StreamCodec<FriendlyByteBuf, Audio> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.jobId, 40);
                    buf.writeVarInt(p.index);
                    buf.writeVarInt(p.total);
                    buf.writeVarInt(p.rate);
                    buf.writeVarInt(p.normMs);
                    buf.writeByteArray(p.data);
                },
                buf -> new Audio(buf.readUtf(40), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                        buf.readByteArray(CHUNK)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** サーバーが担当のとき、読む文を送る（プレイヤー → サーバー。送る役の1人だけ）。 */
    public record Line(String jobId, String text, int speaker) implements CustomPacketPayload {
        public static final Type<Line> TYPE = new Type<>(id("voice_line"));
        public static final StreamCodec<FriendlyByteBuf, Line> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.jobId, 40);
                    buf.writeUtf(p.text, 1200);
                    buf.writeVarInt(p.speaker);
                },
                buf -> new Line(buf.readUtf(40), buf.readUtf(1200), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 自分だけが読む文をサーバーのエンジンで声にしてもらう（プレイヤー → サーバー。サーバーのエンジンが使える時だけ）。 */
    public record OwnLine(String jobId, String text, int speaker) implements CustomPacketPayload {
        public static final Type<OwnLine> TYPE = new Type<>(id("voice_own_line"));
        public static final StreamCodec<FriendlyByteBuf, OwnLine> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.jobId, 40);
                    buf.writeUtf(p.text, 1200);
                    buf.writeVarInt(p.speaker);
                },
                buf -> new OwnLine(buf.readUtf(40), buf.readUtf(1200), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** op 0: 1つ登録（「語=読み」）、1: 1つ消す（語）、2: まとめて登録（「語=読み」を改行で）。 */
    public record DictEdit(int op, String text) implements CustomPacketPayload {
        public static final Type<DictEdit> TYPE = new Type<>(id("voice_dict_edit"));
        public static final StreamCodec<FriendlyByteBuf, DictEdit> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.op);
                    buf.writeUtf(p.text, 9000);
                },
                buf -> new DictEdit(buf.readVarInt(), buf.readUtf(9000)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** サーバーの辞書。json は {"edit": 変えてよいか, "dict": [["語","読み"], ...]}。 */
    public record Dict(String json) implements CustomPacketPayload {
        public static final Type<Dict> TYPE = new Type<>(id("voice_dict"));
        public static final StreamCodec<FriendlyByteBuf, Dict> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeUtf(p.json, 262144),
                buf -> new Dict(buf.readUtf(262144)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** state 0: 担当はいない（それぞれ自分で作る）、1: あなたが担当、2: ほかの人が担当、3: サーバーが担当（文を送る役）、4: サーバーが担当。 */
    public record Role(int state) implements CustomPacketPayload {
        public static final Type<Role> TYPE = new Type<>(id("voice_role"));
        public static final StreamCodec<FriendlyByteBuf, Role> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeVarInt(p.state),
                buf -> new Role(buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Relay(String jobId, int index, int total, int rate, byte[] data) implements CustomPacketPayload {
        public static final Type<Relay> TYPE = new Type<>(id("voice_relay"));
        public static final StreamCodec<FriendlyByteBuf, Relay> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.jobId, 40);
                    buf.writeVarInt(p.index);
                    buf.writeVarInt(p.total);
                    buf.writeVarInt(p.rate);
                    buf.writeByteArray(p.data);
                },
                buf -> new Relay(buf.readUtf(40), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(CHUNK)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void register(IEventBus modBus) {
        if (registered) {
            return;
        }
        registered = true;
        modBus.addListener(VoiceNetwork::onRegister);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                VoiceServer.onLogin(p);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                VoiceServer.onLogout(p);
            }
        });
    }

    private static void onRegister(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playToServer(Status.TYPE, Status.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                VoiceServer.onStatus(player, p.ready(), p.ms());
            }
        });
        registrar.playToServer(Audio.TYPE, Audio.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                VoiceServer.onAudio(player, p);
            }
        });
        registrar.playToServer(Line.TYPE, Line.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                VoiceServer.onLine(player, p.jobId(), p.text(), p.speaker());
            }
        });
        registrar.playToServer(OwnLine.TYPE, OwnLine.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                VoiceServer.onOwnLine(player, p.jobId(), p.text(), p.speaker());
            }
        });
        registrar.playToServer(DictEdit.TYPE, DictEdit.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                VoiceServer.onDictEdit(player, p.op(), p.text());
            }
        });
        registrar.playToClient(Dict.TYPE, Dict.CODEC, (p, ctx) -> ClientHook.onDict(p));
        registrar.playToClient(Role.TYPE, Role.CODEC, (p, ctx) -> ClientHook.onRole(p));
        registrar.playToClient(Relay.TYPE, Relay.CODEC, (p, ctx) -> ClientHook.onRelay(p));
    }

    /** クライアントだけで使うクラスは、ここを通して呼ぶ（サーバーでは読み込まれない）。 */
    private static final class ClientHook {
        static void onDict(Dict p) {
            com.eeeeeeruki.minecrafttweak.client.voice.VoiceRelay.onDict(p.json());
        }

        static void onRole(Role p) {
            com.eeeeeeruki.minecrafttweak.client.voice.VoiceRelay.onRole(p.state());
        }

        static void onRelay(Relay p) {
            com.eeeeeeruki.minecrafttweak.client.voice.VoiceRelay.onRelay(p.jobId(), p.index(), p.total(), p.rate(), p.data());
        }
    }

    // ---------------------------------------------------------------- 送る

    public static boolean canSend(net.minecraft.server.level.ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return player.connection.hasChannel(type);
    }

    public static void toPlayer(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection.hasChannel(payload.type())) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public static void toServer(CustomPacketPayload payload) {
        PacketDistributor.sendToServer(payload);
    }
}
