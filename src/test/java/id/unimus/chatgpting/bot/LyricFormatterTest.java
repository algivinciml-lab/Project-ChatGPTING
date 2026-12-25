package id.unimus.chatgpting.bot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LyricFormatterTest {
    @Test
    void removesTimestampsAndSplitsStanzas() {
        String result = LyricFormatter.format("[00:05.53] baris satu\n[00:11.00] \n[01:02.10] baris dua", 1000);

        assertEquals("🎙️\n*baris satu*\n\n🎙️\n*baris dua*", result);
    }

    @Test
    void highlightsRepeatedStanza() {
        String result = LyricFormatter.format("ulang\n\nbeda\n\nulang", 1000);

        assertTrue(result.startsWith("✨\n***ulang***"));
        assertTrue(result.contains("🎙️\n*beda*"));
    }

    @Test
    void staysWithinLimitAndCutsAtStanza() {
        String result = LyricFormatter.format("contoh baris panjang\n".repeat(200), 500);

        assertTrue(result.length() <= 500);
        assertTrue(result.endsWith("*… lirik dipotong*"));
    }

    @Test
    void repeatedSongIsOnlyDuplicateForAShortWhile() {
        assertTrue(NowPlayingListener.isDuplicate("a", 0, "a", 1_000));
        assertFalse(NowPlayingListener.isDuplicate("a", 0, "a", 600_000));
    }
}
