package com.eeeeeeruki.callai;

import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * minEcraft twEEk の「チャットの追加機能」（**太字** などが使える）が入っていてオンなら、
 * AI への指示の「マークダウンは使わない」の行を、twEEk の設定の文に置きかえます。
 */
final class TweakChatBridge {
    private static boolean checked;
    private static Method aiPrompt;
    /** 「- マークダウン（…）は使わず、…。」の行（箇条書きの形と、文の形の両方） */
    private static final Pattern LINE = Pattern.compile("(?m)^- マークダウン[^\\n]*$");
    private static final Pattern SENTENCE = Pattern.compile("マークダウン（[^）]*）は使わず、[^。]*。");

    private TweakChatBridge() {}

    private static String text() {
        if (!checked) {
            checked = true;
            if (ModList.get().isLoaded("minecrafttweak")) {
                try {
                    aiPrompt = Class.forName("com.eeeeeeruki.minecrafttweak.chat.api.ChatExtrasApi").getMethod("aiPrompt");
                } catch (Throwable t) {
                    aiPrompt = null; // その版の twEEk にチャットの追加機能が無いとき
                }
            }
        }
        if (aiPrompt == null) return null;
        try {
            Object s = aiPrompt.invoke(null);
            return s instanceof String str && !str.isBlank() ? str.strip() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** AI への指示を、twEEk の書き方に合わせる（twEEk が無いか、オフならそのまま）。 */
    static String apply(String prompt) {
        String text = text();
        if (text == null || prompt == null) return prompt;
        String line = text.startsWith("- ") ? text : "- " + text;
        Matcher m = LINE.matcher(prompt);
        if (m.find()) return m.replaceFirst(Matcher.quoteReplacement(line));
        m = SENTENCE.matcher(prompt);
        if (m.find()) return m.replaceFirst(Matcher.quoteReplacement(line.substring(2)));
        return prompt + "\n" + line.substring(2);
    }
}
