//#file-if TOAST
package com.eeeeeeruki.minecrafttweak.client.toast;

/** コンパクト表示で「実績達成！」「クエスト完了！」などの見出しを出すかどうか。 */
public enum HeaderMode {
    /** すべてのトーストで見出しを出す。 */
    ALL,
    /** 進捗（実績）以外のトーストで見出しを出す。 */
    EXCEPT_ADVANCEMENTS,
    /** 見出しを出さない。 */
    NONE;

    public boolean show(boolean advancement) {
        return this == ALL || (this == EXCEPT_ADVANCEMENTS && !advancement);
    }

    public static HeaderMode of(int index) {
        HeaderMode[] v = values();
        return v[Math.max(0, Math.min(v.length - 1, index))];
    }
}
