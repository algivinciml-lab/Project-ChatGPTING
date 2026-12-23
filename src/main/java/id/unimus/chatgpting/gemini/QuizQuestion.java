package id.unimus.chatgpting.gemini;

import java.util.Map;

public record QuizQuestion(
        String question,
        Map<String, String> options,
        String correctAnswer,
        String explanation) {
}
