package id.unimus.chatgpting.bot;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Menjaga pengetahuan bot tetap sejalan dengan fiturnya.
class RulesTest {
    private static String rules() throws IOException {
        try (InputStream stream = RulesTest.class.getResourceAsStream("/chatgpting-rules.txt")) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void knowsEveryCommandAndFeature() throws IOException {
        String rules = rules();

        CommandListener.definitions().forEach(command ->
                assertTrue(rules.contains("/" + command.getName()), command.getName()));
        assertTrue(rules.contains("!chat"));
        assertTrue(rules.contains("Lirik lagu otomatis"));
    }

    @Test
    void containsNoInternalTechnologyNames() throws IOException {
        String rules = rules().toLowerCase();

        for (String name : List.of("gemini", "google", "lrclib", "tavily", "sqlite", "jda", "maven")) {
            assertFalse(rules.contains(name), name);
        }
    }
}
