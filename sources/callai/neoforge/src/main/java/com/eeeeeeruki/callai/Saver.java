package com.eeeeeeruki.callai;

import java.util.List;

/** トークンの節約。オンの時は、AIに送る会話・記録・検索結果を減らします（会話そのものは消しません） */
final class Saver {
    /** 節約モードで送る会話の往復数 */
    private static final int TURNS = 4;

    private Saver() {}

    static boolean on() {
        return GeminiConfig.SAVE_TOKENS.get();
    }

    /** 送る会話を、最近の分だけにします */
    static void trim(List<GeminiClient.Turn> turns) {
        while (on() && turns.size() > TURNS * 2) turns.remove(0);
    }

    static int searchResults() {
        int n = GeminiConfig.SEARCH_MAX_RESULTS.get();
        return on() ? Math.min(n, 3) : n;
    }

    static int searchLimit() {
        int n = GeminiConfig.SEARCH_MAX_PER_MESSAGE.get();
        return on() ? Math.min(n, 2) : n;
    }

    static int snippet() {
        return on() ? 200 : 300;
    }

    static int records() {
        return on() ? 2 : 5;
    }

    /** 前に実行したことの記録を短くします。いちばん新しい話しかけの分だけ、結果を長めに残します */
    static String records(List<String> records) {
        int from = Math.max(0, records.size() - records());
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < records.size(); i++) {
            int max = i == records.size() - 1 ? 220 : 90;
            int lines = 0;
            for (String line : records.get(i).split("\n")) {
                if (++lines > 9) {
                    sb.append("\n  - …（ほかは省略）");
                    break;
                }
                if (sb.length() > 0) sb.append("\n");
                sb.append(line.length() > max ? line.substring(0, max) + "…" : line);
            }
        }
        return sb.toString();
    }
}
