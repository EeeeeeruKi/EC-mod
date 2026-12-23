package com.example.recipecraft.server;

import com.example.recipecraft.network.ActionPacket;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 古い版のクライアントから届く「溜めておく」編集（defer）。まだファイルにも書いていないもの。
 * 「反映する」で一括して書き込む。すべてサーバースレッドから呼ばれる前提（排他制御なし）。
 */
public final class StagedEdits {
    private static final Map<ResourceLocation, StagedEdit> STAGED = new LinkedHashMap<>();

    /** json は SAVE のときだけ使う。 */
    public record StagedEdit(ActionPacket.Action action, JsonObject json) {
    }

    private StagedEdits() {
    }

    public static void put(ResourceLocation id, StagedEdit edit) {
        STAGED.remove(id); // 同じレシピを何度も編集したときは最後のものを使う
        STAGED.put(id, edit);
    }

    public static StagedEdit get(ResourceLocation id) {
        return STAGED.get(id);
    }

    public static void remove(ResourceLocation id) {
        STAGED.remove(id);
    }

    public static Map<ResourceLocation, StagedEdit> view() {
        return Collections.unmodifiableMap(STAGED);
    }

    public static void clear() {
        STAGED.clear();
    }

    /** 溜めている編集を data に書き加える。 */
    public static void mergeInto(RecipeStore.Data data) {
        STAGED.forEach((id, edit) -> edit(data, edit.action(), id, edit.json()));
    }

    /** SAVE / DELETE / RESTORE を data に書き加える。 */
    public static void edit(RecipeStore.Data data, ActionPacket.Action action, ResourceLocation id, JsonObject json) {
        data.overrides.remove(id);
        data.removed.remove(id);
        switch (action) {
            case SAVE -> data.overrides.put(id, json);
            case DELETE -> data.removed.add(id);
            default -> {
                // RESTORE: 編集を取り消すだけ
            }
        }
    }
}
