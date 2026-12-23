package id.unimus.chatgpting.storage;

import id.unimus.chatgpting.gemini.QuizQuestion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoreTest {
    private static final long DISCORD_ID = 123456789L;

    @TempDir
    Path temporaryDirectory;

    private UserStore users;
    private QuizStore quizzes;

    @BeforeEach
    void setUp() throws Exception {
        Database database = new Database(temporaryDirectory.resolve("quiz.db"));
        database.initialize();
        users = new UserStore(database);
        quizzes = new QuizStore(database);
        users.verify(DISCORD_ID, "quiz-user");
    }

    @Test
    void unknownUserIsNotVerified() throws Exception {
        assertTrue(users.isVerified(DISCORD_ID));
        assertFalse(users.isVerified(42L));
    }

    @Test
    void correctAnswerAddsScoreAndConsumesQuiz() throws Exception {
        quizzes.save(DISCORD_ID, "sains", sampleQuiz());

        QuizStore.Submission submission = quizzes.submit(DISCORD_ID, "B").orElseThrow();

        assertTrue(submission.correct());
        assertEquals("B", submission.correctAnswer());
        assertEquals(1, users.score(DISCORD_ID));
        assertFalse(quizzes.hasActive(DISCORD_ID));
        assertTrue(quizzes.submit(DISCORD_ID, "B").isEmpty());
    }

    @Test
    void incorrectAnswerConsumesQuizWithoutAddingScore() throws Exception {
        quizzes.save(DISCORD_ID, "sains", sampleQuiz());

        QuizStore.Submission submission = quizzes.submit(DISCORD_ID, "A").orElseThrow();

        assertFalse(submission.correct());
        assertEquals(0, users.score(DISCORD_ID));
        assertFalse(quizzes.hasActive(DISCORD_ID));
    }

    @Test
    void discardRemovesQuizWithoutScoring() throws Exception {
        quizzes.save(DISCORD_ID, "sains", sampleQuiz());

        quizzes.discard(DISCORD_ID);

        assertFalse(quizzes.hasActive(DISCORD_ID));
        assertEquals(0, users.score(DISCORD_ID));
    }

    @Test
    void savingAgainReplacesActiveQuiz() throws Exception {
        quizzes.save(DISCORD_ID, "sains", sampleQuiz());
        quizzes.save(DISCORD_ID, "sejarah", sampleQuiz());

        assertTrue(quizzes.hasActive(DISCORD_ID));
        assertTrue(quizzes.submit(DISCORD_ID, "B").orElseThrow().correct());
    }

    private static QuizQuestion sampleQuiz() {
        return new QuizQuestion(
                "Contoh soal?",
                Map.of("A", "A", "B", "B", "C", "C", "D", "D"),
                "B",
                "Contoh penjelasan.");
    }
}
