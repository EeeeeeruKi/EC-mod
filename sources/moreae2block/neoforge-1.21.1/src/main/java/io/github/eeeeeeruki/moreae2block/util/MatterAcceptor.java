package io.github.eeeeeeruki.moreae2block.util;

import net.minecraft.network.chat.Component;

/**
 * 物質を受け取って消すブロック。
 * 量は「ミリ単位」で数える: アイテム1個 = 1000、液体1mB = 1（1バケツ = 1000）。
 */
public interface MatterAcceptor {
    long UNIT = 1000L;
    /** 1回の搬入で扱う量の上限（掛け算であふれないようにするため） */
    long MAX_MILLI = 1_000_000_000L * UNIT;

    /** requested のうち、今受け取れる量を返す。 */
    long acceptable(long requested);

    /** acceptable で確かめた量を受け取る。 */
    void accept(long milli);

    Component matterName();

    default int acceptableItems(int count) {
        return (int) (acceptable(count * UNIT) / UNIT);
    }
}
