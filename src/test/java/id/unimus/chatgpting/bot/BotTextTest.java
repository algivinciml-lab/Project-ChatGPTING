package id.unimus.chatgpting.bot;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BotTextTest {
    @Test
    void extractsChatMessageFromPrefixCommand() {
        assertEquals("Apa itu fotosintesis?", ChatListener.extractPrompt("!chat Apa itu fotosintesis?"));
    }

    @Test
    void acceptsCaseInsensitivePrefixAndEmptyPrompt() {
        assertEquals("Halo", ChatListener.extractPrompt("!CHAT Halo"));
        assertEquals("", ChatListener.extractPrompt("!chat"));
    }

    @Test
    void ignoresOtherCommandsAndWordsStartingWithPrefix() {
        assertNull(ChatListener.extractPrompt("/kuis topik:sains"));
        assertNull(ChatListener.extractPrompt("!chatgpt Halo"));
    }

    @Test
    void splitKeepsEveryChunkWithinLimitAndLosesNoWords() {
        String text = "kata ".repeat(1000).trim();

        List<String> chunks = DiscordText.split(text, 100);

        assertTrue(chunks.size() > 1);
        assertTrue(chunks.stream().allMatch(chunk -> chunk.length() <= 100));
        assertEquals(text, String.join(" ", chunks));
    }

    @Test
    void splitHandlesTextWithoutSpaces() {
        List<String> chunks = DiscordText.split("x".repeat(250), 100);

        assertEquals(List.of(100, 100, 50), chunks.stream().map(String::length).toList());
    }
}
