package com.eeeeeeruki.minecrafttweak.paper;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.format.TextColor;

/** twEEk を入れている人にはその人の言語で、入れていない人には日本語で出す文。 */
final class Msg {
    private Msg() {
    }

    static Component t(String key, String fallback, TextColor color, ComponentLike... args) {
        return Component.translatable().key(key).fallback(fallback).color(color).arguments(args).build();
    }
}
