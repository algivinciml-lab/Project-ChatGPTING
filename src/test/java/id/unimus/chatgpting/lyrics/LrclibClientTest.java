package id.unimus.chatgpting.lyrics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LrclibClientTest {
    private static LrclibClient.Lyrics song(String title, String artist) {
        return new LrclibClient.Lyrics(title, artist, "", "x", "", false, 1);
    }

    @Test
    void rejectsUnrelatedResults() {
        assertTrue(LrclibClient.matches(song("Judul Lagu", "Band A"), "judul lagu", "Band A"));
        assertFalse(LrclibClient.matches(song("Lain Sekali", "Band A"), "Judul Lagu", "Band A"));
        assertFalse(LrclibClient.matches(song("Judul Lagu", "Penyanyi Lain"), "Judul Lagu", "Band A"));
        assertFalse(LrclibClient.matches(song("", ""), "Judul Lagu", ""));
    }

    @Test
    void stripsVideoLabels() {
        assertEquals("Judul Lagu", LrclibClient.stripExtras("Judul Lagu (Official Video)"));
    }
}
