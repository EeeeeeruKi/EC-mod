package com.eeeeeeruki.callai;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;

import java.util.regex.Pattern;

/**
 * Paper はプレイヤーが打ったコマンドをログに書くので、/ai のAPIキーを設定するコマンドの行を消します。
 */
final class KeyLogFilter extends AbstractFilter {
    private static final Pattern KEY_COMMAND = Pattern.compile(
            "(?i)issued server command: /(?:callai:)?(?:ai|callai)\\s.*\\b(?:key|default_key)\\b");

    private KeyLogFilter() {}

    static void install() {
        try {
            ((Logger) LogManager.getRootLogger()).addFilter(new KeyLogFilter());
        } catch (Throwable t) {
            CallAI.LOGGER.warn("[Call AI] APIキーをログから隠す設定ができませんでした: {}", t.toString());
        }
    }

    @Override
    public Result filter(LogEvent event) {
        if (event == null || event.getMessage() == null) return Result.NEUTRAL;
        String m = event.getMessage().getFormattedMessage();
        return m != null && KEY_COMMAND.matcher(m).find() ? Result.DENY : Result.NEUTRAL;
    }
}
