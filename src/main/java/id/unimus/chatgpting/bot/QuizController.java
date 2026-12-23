package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.gemini.GeminiClient;
import id.unimus.chatgpting.gemini.QuizQuestion;
import id.unimus.chatgpting.storage.QuizStore;
import id.unimus.chatgpting.storage.UserStore;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.components.ActionRow;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

// Alur kuis 10 soal: mulai lewat /kuis, jawab lewat tombol, berakhir otomatis jika diam 60 detik.
final class QuizController extends ListenerAdapter {
    private static final Logger LOG = LoggerFactory.getLogger(QuizController.class);
    private static final int ANSWER_TIMEOUT_SECONDS = 60;
    private static final int MIN_TOPIC_LENGTH = 2;
    private static final int MAX_TOPIC_LENGTH = 100;
    // Format ID tombol: kuis:<idSesi>:<nomorSoal>:<pilihan>
    private static final String BUTTON_PREFIX = "kuis";

    private final UserStore users;
    private final QuizStore quizzes;
    private final GeminiClient gemini;
    private final ExecutorService worker;
    private final Map<Long, QuizSession> sessions = new ConcurrentHashMap<>();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();

    QuizController(UserStore users, QuizStore quizzes, GeminiClient gemini, ExecutorService worker) {
        this.users = users;
        this.quizzes = quizzes;
        this.gemini = gemini;
        this.worker = worker;
    }

    boolean hasSession(long userId) {
        return sessions.containsKey(userId);
    }

    void shutdown() {
        timer.shutdownNow();
    }

    void start(SlashCommandInteractionEvent event) {
        long userId = event.getUser().getIdLong();
        String topic = event.getOption("topik").getAsString().trim();
        if (topic.length() < MIN_TOPIC_LENGTH || topic.length() > MAX_TOPIC_LENGTH) {
            Replies.ephemeral(event, "Topik harus terdiri dari 2 sampai 100 karakter.");
            return;
        }

        QuizSession session = new QuizSession(topic);
        try {
            if (!users.isVerified(userId)) {
                Replies.ephemeral(event, "Verifikasi dahulu dengan `/verifikasi`.");
                return;
            }
            if (sessions.putIfAbsent(userId, session) != null) {
                Replies.ephemeral(event, "Selesaikan kuis aktif Anda terlebih dahulu.");
                return;
            }
            // Sisa kuis lama (misalnya bot dimatikan di tengah kuis) dibuang.
            quizzes.discard(userId);
        } catch (SQLException exception) {
            sessions.remove(userId, session);
            LOG.error("Gagal memeriksa status user/kuis", exception);
            Replies.ephemeral(event, "Kuis belum dapat dibuat karena database bermasalah.");
            return;
        }

        event.deferReply().queue(hook -> {
            session.hook = hook;
            worker.submit(() -> sendNextQuestion(userId, session));
        }, exception -> {
            LOG.warn("Gagal memulai kuis: {}", exception.getMessage());
            sessions.remove(userId, session);
        });
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        String[] parts = event.getComponentId().split(":");
        if (parts.length != 4 || !parts[0].equals(BUTTON_PREFIX)) {
            return;
        }

        long userId = event.getUser().getIdLong();
        QuizSession session = sessions.get(userId);
        if (session == null || !session.id.equals(parts[1])) {
            Replies.ephemeral(event, "Kuis ini sudah berakhir atau bukan milik Anda.");
            return;
        }

        String answer = parts[3];
        synchronized (session) {
            if (sessions.get(userId) != session || session.busy
                    || !parts[2].equals(Integer.toString(session.number))) {
                Replies.ephemeral(event, "Soal ini sudah dijawab.");
                return;
            }

            try {
                Optional<QuizStore.Submission> submission = quizzes.submit(userId, answer);
                if (submission.isEmpty()) {
                    endSession(userId, session);
                    Replies.ephemeral(event, "Kuis aktif tidak ditemukan. Mulai lagi dengan `/kuis`.");
                    return;
                }

                QuizStore.Submission result = submission.get();
                session.busy = true;
                session.cancelTimeout();
                if (result.correct()) {
                    session.correctCount++;
                }
                session.lastResult = (result.correct() ? "✅ Benar!" : "❌ Belum tepat.")
                        + " Anda memilih **" + answer + "**, jawaban benar **"
                        + result.correctAnswer() + "**.\n" + result.explanation();
            } catch (SQLException exception) {
                LOG.error("Gagal memeriksa jawaban", exception);
                Replies.ephemeral(event, "Jawaban belum dapat diproses. Silakan coba lagi.");
                return;
            }
            session.hook = event.getHook();
        }

        boolean finished = session.number >= QuizSession.TOTAL_QUESTIONS;
        String status = finished ? "🏁 Kuis selesai!" : "⏳ Membuat soal berikutnya...";
        event.editMessageEmbeds(QuizEmbeds.result(session, status))
                .setComponents()
                .queue(hook -> {
                    if (finished) {
                        endSession(userId, session);
                    } else {
                        worker.submit(() -> sendNextQuestion(userId, session));
                    }
                }, exception -> {
                    LOG.warn("Gagal memperbarui pesan kuis: {}", exception.getMessage());
                    endSession(userId, session);
                });
    }

    private void sendNextQuestion(long userId, QuizSession session) {
        try {
            QuizQuestion quiz = gemini.generateQuiz(session.topic, List.copyOf(session.askedQuestions));
            synchronized (session) {
                quizzes.save(userId, session.topic, quiz);
                session.askedQuestions.add(quiz.question());
                session.number++;
            }

            int number = session.number;
            List<Button> buttons = QuizEmbeds.ANSWER_KEYS.stream()
                    .map(key -> Button.primary(
                            BUTTON_PREFIX + ":" + session.id + ":" + number + ":" + key, key))
                    .toList();
            session.hook.editOriginalEmbeds(QuizEmbeds.question(session, quiz))
                    .setComponents(ActionRow.of(buttons))
                    .queue(message -> startTimeout(userId, session, number), exception -> {
                        LOG.warn("Gagal mengirim soal: {}", exception.getMessage());
                        discard(userId, session);
                    });
        } catch (Exception exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            LOG.error("Gagal membuat kuis", exception);
            session.hook.editOriginalEmbeds(QuizEmbeds.notice("Kuis dihentikan",
                            "Soal gagal dibuat. Benar: " + session.correctCount
                                    + " dari " + session.number + " soal."))
                    .setComponents()
                    .queue(null, failure -> LOG.warn("Gagal mengakhiri kuis: {}", failure.getMessage()));
            discard(userId, session);
        }
    }

    private void startTimeout(long userId, QuizSession session, int number) {
        synchronized (session) {
            if (sessions.get(userId) != session || session.number != number) {
                return;
            }
            session.busy = false;
            session.timeout = timer.schedule(() -> {
                synchronized (session) {
                    if (sessions.get(userId) != session || session.busy || session.number != number) {
                        return;
                    }
                    session.busy = true;
                }
                session.hook.editOriginalEmbeds(QuizEmbeds.notice("⏱️ Kuis berakhir",
                                "Tidak ada aktivitas selama " + ANSWER_TIMEOUT_SECONDS + " detik. Benar: "
                                        + session.correctCount + " dari " + (number - 1) + " soal terjawab."))
                        .setComponents()
                        .queue(null, failure -> LOG.warn("Gagal mengakhiri kuis: {}", failure.getMessage()));
                discard(userId, session);
            }, ANSWER_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
    }

    // Menghentikan kuis: soal aktif dibuang tanpa menambah skor.
    private void discard(long userId, QuizSession session) {
        if (sessions.get(userId) == session) {
            try {
                quizzes.discard(userId);
            } catch (SQLException exception) {
                LOG.error("Gagal menghapus kuis aktif", exception);
            }
        }
        endSession(userId, session);
    }

    private void endSession(long userId, QuizSession session) {
        session.cancelTimeout();
        sessions.remove(userId, session);
    }
}
