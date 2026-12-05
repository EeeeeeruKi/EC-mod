//#file-if MENTION and NEOFORGE
package com.eeeeeeruki.minecrafttweak.mention.network;

import com.eeeeeeruki.minecrafttweak.mention.client.ClientMentionHandler;
import com.eeeeeeruki.minecrafttweak.mention.client.ReplyClient;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

/** 専用サーバーでクライアント用クラスを読み込まないための中継 */
final class ClientBridge {
    private ClientBridge() {}

    static void handle(MentionPayload payload) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientMentionHandler.onMention(payload.sender(), payload.message(), payload.kind());
        }
    }

    static void handleAi(AiStatusPayload payload) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ReplyClient.setAiStatus(payload.name(), payload.state());
        }
    }

    static void handleFeatures(FeaturesPayload payload) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            com.eeeeeeruki.minecrafttweak.mention.client.MentionSuggestions.setServerAi(payload.ai());
        }
    }

    static void handleStatus(ReplyStatusPayload payload) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ReplyClient.setRemoteReplying(payload.player(), payload.replying());
        }
    }
}
