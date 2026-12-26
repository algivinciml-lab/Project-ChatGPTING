package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.gemini.QuizQuestion;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuizSummaryTest {
    @Test
    void fiftyQuestionsFitDiscordLimitsAcrossPages() {
        String longText = "x".repeat(600);
        QuizQuestion quiz = new QuizQuestion(longText,
                Map.of("A", longText, "B", longText, "C", longText, "D", longText), "A", longText);
        QuizSession session = new QuizSession(longText, 50);
        session.questions = Collections.nCopies(50, quiz);
        session.answers.addAll(Collections.nCopies(50, "B"));

        assertEquals(5, QuizEmbeds.summaryPages(session));
        for (int page = 0; page < 5; page++) {
            var embed = QuizEmbeds.summary(session, "Kuis selesai", "", page);
            assertEquals(10, embed.getFields().size());
            assertTrue(embed.getLength() <= 6000);
        }
    }

    @Test
    void offersChoicesUpToFifty() {
        assertEquals(List.of(10, 20, 30, 40, 50), QuizSession.QUESTION_CHOICES);
    }
}
