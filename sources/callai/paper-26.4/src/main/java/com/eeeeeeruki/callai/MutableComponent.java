package com.eeeeeeruki.callai;

import net.kyori.adventure.text.format.TextDecoration;

public final class MutableComponent extends Component {
    MutableComponent(net.kyori.adventure.text.Component adv) {
        super(adv);
    }

    public MutableComponent withStyle(ChatFormatting... formats) {
        for (ChatFormatting f : formats) {
            if (f == ChatFormatting.RESET) continue;
            if (f.color != null) adv = adv.color(f.color);
            if (f.decoration != null) adv = adv.decoration(f.decoration, TextDecoration.State.TRUE);
        }
        return this;
    }

    public MutableComponent append(Component other) {
        adv = adv.append(other.adv());
        return this;
    }

    public MutableComponent append(String text) {
        adv = adv.append(net.kyori.adventure.text.Component.text(text));
        return this;
    }
}
