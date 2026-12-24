package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.gemini.QuizQuestion;
import net.dv8tion.jda.api.interactions.InteractionHook;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;

// Status satu kuis 10 soal milik satu pengguna (hanya di memori).
final class QuizSession {
    static final int TOTAL_QUESTIONS = 10;

    final String id = UUID.randomUUID().toString();
    final String topic;
    // Semua soal dibuat di awal (generated upfront), jawaban pengguna dicatat berurutan.
    volatile List<QuizQuestion> questions = List.of();
    final List<String> answers = new ArrayList<>();
    volatile InteractionHook hook;
    volatile ScheduledFuture<?> timeout;
    volatile int number;
    // true selama bot sibuk (membuat soal / memproses jawaban), tombol diabaikan.
    volatile boolean busy = true;

    QuizSession(String topic) {
        this.topic = topic;
    }

    int correctCount() {
        int correct = 0;
        for (int i = 0; i < answers.size(); i++) {
            if (answers.get(i).equals(questions.get(i).correctAnswer())) {
                correct++;
            }
        }
        return correct;
    }

    void cancelTimeout() {
        ScheduledFuture<?> current = timeout;
        if (current != null) {
            current.cancel(false);
        }
    }
}
