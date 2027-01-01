//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureOption;
import com.eeeeeeruki.minecrafttweak.core.HostSettings;
import com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;

import java.nio.charset.StandardCharsets;

/**
 * OP（レベル3以上）が、設定画面からサーバーの twEEk の設定を変える（クライアント側）。
 * サーバーの設定に合わせている機能を、自分の設定の代わりにサーバーの設定として変える。
 */
public final class HostEditClient {
    private HostEditClient() {
    }

    /** いま入っているサーバーの設定を変えられるか（OP レベル3以上で、サーバーにこのMODがある）。 */
    public static boolean canEdit() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !HostSettings.onRemoteServer() || !HostSettings.active()) {
            return false;
        }
//#if MC>=260400
        return mc.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN);
//#elif MC>=12111
        return net.minecraft.commands.Commands.LEVEL_ADMINS.check(mc.player.permissions());
//#else
        return mc.player.hasPermissions(3);
//#endif
    }

    /** この機能を、ここでサーバーの設定として変えられるか。 */
    public static boolean editable(Feature feature) {
        return feature.followingHost() && HostSettings.enabled(feature.id()) != null && canEdit();
    }

    /** この詳細設定を、ここでサーバーの設定として変えられるか（文字の設定はサーバーから届かないので変えない）。 */
    public static boolean editable(FeatureOption option) {
        return !option.local() && !option.secret() && (option.isLimit() ? canEdit() : editable(option.feature()))
                && HostSettings.text(option.hostId(), option.id()) != null;
    }

    /** サーバーが許可するかを、ここで変えられるか。 */
    public static boolean limitEditable(Feature feature) {
        return canEdit() && HostSettings.enabled(feature.id() + HostSettings.LIMIT) != null;
    }

    public static void toggle(Feature feature) {
        toggle(feature.id());
    }

    public static void toggleLimit(Feature feature) {
        toggle(feature.id() + HostSettings.LIMIT);
    }

    private static void toggle(String id) {
        Boolean now = HostSettings.enabled(id);
        boolean next = now == null || !now;
        JsonObject o = new JsonObject();
        o.addProperty("f", id);
        o.addProperty("on", next);
        send(o);
        HostSettings.localSet(id, next);
    }

    public static void setOption(FeatureOption option, String value) {
        JsonObject o = new JsonObject();
        o.addProperty("f", option.hostId());
        o.addProperty("o", option.id());
        o.addProperty("v", value);
        send(o);
        HostSettings.localSetOption(option.hostId(), option.id(), value);
    }

    private static void send(JsonObject o) {
        ChatImageNetwork.sendUpload(0, 1, HostSettings.EDIT_CAPTION, o.toString().getBytes(StandardCharsets.UTF_8));
    }
}
