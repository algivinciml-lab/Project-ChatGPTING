package id.unimus.chatgpting.bot;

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
    final List<String> askedQuestions = new ArrayList<>();
    volatile InteractionHook hook;
    volatile ScheduledFuture<?> timeout;
    volatile int number;
    volatile int correctCount;
    // true selama bot sibuk (membuat soal / memproses jawaban), tombol diabaikan.
    volatile boolean busy = true;
    volatile String lastResult;

    QuizSession(String topic) {
        this.topic = topic;
    }

    void cancelTimeout() {
        ScheduledFuture<?> current = timeout;
        if (current != null) {
            current.cancel(false);
        }
    }
}
