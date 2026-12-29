package com.mcadminpanel.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PayloadLimitsTest {
    private static ConfigEntryData entry(int i, String comment) {
        return new ConfigEntryData("mod", "mod.json", "FILE", List.of("key" + i), ConfigEntryData.Kind.STRING,
                "x".repeat(100), "x".repeat(100), "", "", List.of(), comment, "", "NONE", true);
    }

    @Test
    void fitDropsCommentsThenEntries() {
        List<ConfigEntryData> list = new ArrayList<>();
        for (int i = 0; i < 100; i++) list.add(entry(i, "c".repeat(1000)));
        int full = PayloadLimits.size(list);
        assertEquals(list, PayloadLimits.fit(list, full));

        List<ConfigEntryData> noComments = PayloadLimits.fit(list, full / 2);
        assertEquals(100, noComments.size());
        assertTrue(noComments.stream().allMatch(e -> e.comment().isEmpty()));

        List<ConfigEntryData> fewer = PayloadLimits.fit(list, PayloadLimits.size(noComments) / 2);
        assertTrue(fewer.size() < 100 && fewer.size() > 0);
        assertTrue(PayloadLimits.size(fewer) <= PayloadLimits.size(noComments) / 2);
    }

    @Test
    void clipCutsLongText() {
        assertEquals(PayloadLimits.MAX_TEXT, PayloadLimits.clip("a".repeat(PayloadLimits.MAX_TEXT * 3)).length());
        assertEquals("short", PayloadLimits.clip("short"));
    }
}
