package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.gemini.Material;
import id.unimus.chatgpting.gemini.QuizQuestion;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.interactions.InteractionHook;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.regex.Pattern;

// Status satu kuis milik satu pengguna (hanya di memori).
final class QuizSession {
    // Pilihan jumlah soal pada /kuis (maksimal 50).
    static final List<Integer> QUESTION_CHOICES = List.of(10, 20, 30, 40, 50);

    final String id = UUID.randomUUID().toString();
    final String topic;
    // Kata kunci topik matematika. Kuis dengan topik ini tidak diberi batas waktu.
    private static final Pattern MATH_TOPIC = Pattern.compile("(?i)\\b(matematika|math|mtk|matdis|kalkulus|"
            + "aljabar|geometri|trigonometri|statistika|probabilitas|aritmatika|aritmetika|integral|"
            + "matriks|logaritma)\\b");

    static boolean isMathTopic(String topic) {
        return MATH_TOPIC.matcher(topic).find();
    }
    // Bisa dikurangi bila soal unik yang tersedia lebih sedikit dari permintaan.
    volatile int total;
    // File materi dari pengguna (null bila tidak ada); dilepas setelah soal jadi.
    volatile Message.Attachment attachment;
    volatile Material material;
    // Semua soal dibuat di awal (generated upfront), jawaban pengguna dicatat berurutan.
    volatile List<QuizQuestion> questions = List.of();
    final List<String> answers = new ArrayList<>();
    volatile InteractionHook hook;
    volatile ScheduledFuture<?> timeout;
    volatile int number;
    // true selama bot sibuk (membuat soal / memproses jawaban), tombol diabaikan.
    volatile boolean busy = true;

    QuizSession(String topic, int total) {
        this.topic = topic;
        this.total = total;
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