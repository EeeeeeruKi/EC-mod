package com.eeeeeeruki.callai;

import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;

public final class SharedSuggestionProvider {
    private SharedSuggestionProvider() {}

    public static CompletableFuture<Suggestions> suggest(Iterable<String> values, SuggestionsBuilder builder) {
        String rem = builder.getRemaining().toLowerCase(Locale.ROOT);
        for (String v : values) {
            if (v.toLowerCase(Locale.ROOT).startsWith(rem)) builder.suggest(v);
        }
        return builder.buildFuture();
    }

    public static CompletableFuture<Suggestions> suggest(String[] values, SuggestionsBuilder builder) {
        return suggest(java.util.Arrays.asList(values), builder);
    }
}
