package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.gemini.GeminiClient;
import id.unimus.chatgpting.gemini.QuizQuestion;
import id.unimus.chatgpting.storage.QuizStore;
import id.unimus.chatgpting.storage.UserStore;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.interactions.components.ActionRow;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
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
    // Jawaban diproses di thread sendiri, supaya tidak antre di belakang chat atau pembuatan soal.
    private final ExecutorService answerWorker = Executors.newFixedThreadPool(2);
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
        answerWorker.shutdown();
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
            worker.submit(() -> prepareQuiz(userId, session));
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

        // Soal langsung dikunci dan timer dibatalkan saat tombol diklik,
        // supaya kuis tidak berakhir ketika jawaban masih menunggu diproses.
        boolean claimed = claim(userId, session, parts[2]);

        // Balas Discord dulu (batas 3 detik), baru proses jawaban. Ini mencegah error 10062.
        event.deferEdit().queue(
                hook -> {
                    if (claimed) {
                        answerWorker.submit(() -> processAnswer(userId, session, parts[3], hook));
                    }
                },
                exception -> {
                    LOG.warn("Gagal menerima klik tombol: {}", exception.getMessage());
                    if (claimed) {
                        release(userId, session);
                    }
                });
    }

    // Klik ganda (double click) atau soal lama ditolak.
    private boolean claim(long userId, QuizSession session, String number) {
        synchronized (session) {
            if (sessions.get(userId) != session || session.busy
                    || !number.equals(Integer.toString(session.number))) {
                return false;
            }
            session.busy = true;
            session.cancelTimeout();
            return true;
        }
    }

    // Membuka lagi soal yang jawabannya gagal diproses.
    private void release(long userId, QuizSession session) {
        synchronized (session) {
            session.busy = false;
        }
        startTimeout(userId, session, session.number);
    }

    private void processAnswer(long userId, QuizSession session, String answer, InteractionHook hook) {
        synchronized (session) {
            if (sessions.get(userId) != session) {
                return;
            }
            try {
                if (quizzes.submit(userId, answer).isEmpty()) {
                    endSession(userId, session);
                    hook.sendMessage("Kuis aktif tidak ditemukan. Mulai lagi dengan `/kuis`.")
                            .setEphemeral(true).queue();
                    return;
                }
            } catch (SQLException exception) {
                LOG.error("Gagal memeriksa jawaban", exception);
                hook.sendMessage("Jawaban belum dapat diproses. Silakan coba lagi.")
                        .setEphemeral(true).queue();
                release(userId, session);
                return;
            }
            session.answers.add(answer);
            session.hook = hook;
        }

        if (session.answers.size() >= QuizSession.TOTAL_QUESTIONS) {
            session.hook.editOriginalEmbeds(QuizEmbeds.summary(session, "🏁 Kuis selesai!", ""))
                    .setComponents()
                    .queue(null, failure -> LOG.warn("Gagal mengirim hasil: {}", failure.getMessage()));
            endSession(userId, session);
        } else {
            showQuestion(userId, session);
        }
    }

    // Membuat 10 soal sekaligus (all at once), supaya pindah soal cepat.
    private void prepareQuiz(long userId, QuizSession session) {
        try {
            session.questions = gemini.generateQuizSet(session.topic, QuizSession.TOTAL_QUESTIONS);
        } catch (Exception exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            fail(userId, session, exception);
            return;
        }
        showQuestion(userId, session);
    }

    private void showQuestion(long userId, QuizSession session) {
        try {
            QuizQuestion quiz = session.questions.get(session.answers.size());
            synchronized (session) {
                quizzes.save(userId, session.topic, quiz);
                session.number = session.answers.size() + 1;
                session.busy = false;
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
        } catch (SQLException exception) {
            fail(userId, session, exception);
        }
    }

    private void fail(long userId, QuizSession session, Exception exception) {
        LOG.error("Gagal membuat kuis", exception);
        session.hook.editOriginalEmbeds(QuizEmbeds.notice("Kuis dihentikan",
                        "Soal gagal dibuat. Benar: " + session.correctCount()
                                + " dari " + session.answers.size() + " soal."))
                .setComponents()
                .queue(null, failure -> LOG.warn("Gagal mengakhiri kuis: {}", failure.getMessage()));
        discard(userId, session);
    }

    private void startTimeout(long userId, QuizSession session, int number) {
        synchronized (session) {
            // busy berarti soal ini sudah dijawab, jadi timer tidak diperlukan.
            if (sessions.get(userId) != session || session.busy || session.number != number) {
                return;
            }
            session.cancelTimeout();
            session.timeout = timer.schedule(() -> {
                synchronized (session) {
                    if (sessions.get(userId) != session || session.busy || session.number != number) {
                        return;
                    }
                    session.busy = true;
                }
                session.hook.editOriginalEmbeds(QuizEmbeds.summary(session, "⏱️ Kuis berakhir",
                                "Tidak ada aktivitas selama " + ANSWER_TIMEOUT_SECONDS + " detik. "))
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
