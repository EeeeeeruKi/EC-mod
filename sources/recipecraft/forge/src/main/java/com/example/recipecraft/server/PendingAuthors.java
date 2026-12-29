package com.example.recipecraft.server;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * 反映待ちの編集を、だれが入れたか。バックアップを読み込むと反映待ちは消えるので、ほかの人の分があるかを確かめるのに使う。
 * 反映待ちはサーバーの起動時に反映されて無くなるので、ファイルには残さない。すべてサーバースレッドから呼ばれる前提。
 */
final class PendingAuthors {
    private record Author(UUID id, String name) {
    }

    /** 消えてしまう、ほかの人の反映待ち。token は、確認した内容と今の内容が同じかを確かめるためのもの。 */
    record Others(int count, String names, String token) {
    }

    /** 確認の文章に出す名前の数。 */
    private static final int MAX_NAMES = 3;

    private static final Map<ResourceLocation, Author> AUTHORS = new HashMap<>();

    private PendingAuthors() {
    }

    static void put(ResourceLocation id, ServerPlayer player) {
        AUTHORS.put(id, new Author(player.getUUID(), player.getGameProfile().getName()));
    }

    /** 反映待ちが、すべてこの人が入れたものになったとき（バックアップの読み込み）。 */
    static void replaceAll(Collection<ResourceLocation> ids, ServerPlayer player) {
        AUTHORS.clear();
        ids.forEach(id -> put(id, player));
    }

    static void clear() {
        AUTHORS.clear();
    }

    /**
     * now（反映待ちも含む今の編集）を next に入れ替えたときに消える、player 以外の人の反映待ち。無ければ null。
     * だれのものか分からない反映待ち（ファイルを直接書き換えたものなど）も、ほかの人のものとして数える。
     */
    @Nullable
    static Others lost(ServerPlayer player, RecipeStore.Data now, RecipeStore.Data next) {
        Set<ResourceLocation> pending = RecipeStore.diff(RecipeStore.applied(), now);
        AUTHORS.keySet().retainAll(pending);
        pending.retainAll(RecipeStore.diff(now, next)); // バックアップにも同じ内容があるものは消えない
        int count = 0;
        int hash = 1;
        Set<String> names = new LinkedHashSet<>();
        for (ResourceLocation id : new TreeSet<>(pending)) {
            Author author = AUTHORS.get(id);
            if (author != null && author.id().equals(player.getUUID())) {
                continue;
            }
            count++;
            names.add(author == null ? "?" : author.name());
            hash = 31 * hash + Objects.hash(id, now.overrides.get(id), now.removed.contains(id), author);
        }
        if (count == 0) {
            return null;
        }
        String shown = String.join(", ", names.stream().limit(MAX_NAMES).toList());
        return new Others(count, names.size() > MAX_NAMES ? shown + ", …" : shown,
                "confirm:" + Integer.toHexString(hash));
    }
}
