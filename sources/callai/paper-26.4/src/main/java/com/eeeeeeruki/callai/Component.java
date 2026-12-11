package com.eeeeeeruki.callai;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.ArrayList;
import java.util.List;

/** バニラの Component の代わり（中身は Adventure の Component） */
public abstract class Component {
    protected net.kyori.adventure.text.Component adv;

    protected Component(net.kyori.adventure.text.Component adv) {
        this.adv = adv;
    }

    public static MutableComponent literal(String text) {
        return new MutableComponent(net.kyori.adventure.text.Component.text(text == null ? "" : text));
    }

    public static MutableComponent empty() {
        return new MutableComponent(net.kyori.adventure.text.Component.empty());
    }

    /** 翻訳キーの文（引数は Component か文字） */
    public static MutableComponent translatable(String key, Object... args) {
        List<net.kyori.adventure.text.ComponentLike> list = new ArrayList<>();
        for (Object a : args) {
            if (a instanceof Component c) list.add(c.adv);
            else list.add(net.kyori.adventure.text.Component.text(String.valueOf(a)));
        }
        return new MutableComponent(net.kyori.adventure.text.Component.translatable(key, list));
    }

    public static MutableComponent of(net.kyori.adventure.text.Component adv) {
        return new MutableComponent(adv);
    }

    public net.kyori.adventure.text.Component adv() {
        return adv;
    }

    public String getString() {
        return PlainTextComponentSerializer.plainText().serialize(adv);
    }
}
