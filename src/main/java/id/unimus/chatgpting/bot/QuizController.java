package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.gemini.GeminiClient;
import id.unimus.chatgpting.gemini.Material;
import id.unimus.chatgpting.gemini.MaterialReader;
import id.unimus.chatgpting.gemini.QuizQuestion;
import id.unimus.chatgpting.storage.HistoryStore;
import id.unimus.chatgpting.storage.QuizStore;
import id.unimus.chatgpting.storage.UserStore;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.interactions.components.ActionRow;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

// Alur kuis: mulai lewat /kuis, jawab lewat tombol, berakhir otomatis jika diam 60 detik.
// Kecuali topik matematika: tanpa batas waktu, diakhiri lewat tombol Berhenti.
final class QuizController extends ListenerAdapter {
    private static final Logger LOG = LoggerFactory.getLogger(QuizController.class);
    private static final int ANSWER_TIMEOUT_SECONDS = 60;
    private static final int MIN_TOPIC_LENGTH = 2;
    private static final int MAX_TOPIC_LENGTH = 100;
    // Format ID tombol: kuis:<idSesi>:<nomorSoal>:<pilihan>
    private static final String BUTTON_PREFIX = "kuis";
    // Tombol pindah halaman rangkuman: hasil:<idSesi>:<halaman>
    private static final String PAGE_PREFIX = "hasil";
    // Isi tombol Berhenti (hanya untuk kuis tanpa batas waktu).
    private static final String STOP_KEY = "STOP";
    private static final int SUMMARY_KEEP_MINUTES = 30;

    private final UserStore users;
    private final QuizStore quizzes;
    private final GeminiClient gemini;
    private final HistoryStore history;
    private final ExecutorService worker;
    private final Map<Long, QuizSession> sessions = new ConcurrentHashMap<>();
    // Rangkuman kuis selesai, disimpan sementara supaya halamannya bisa dibuka.
    private final Map<String, Result> results = new ConcurrentHashMap<>();
    // Jawaban diproses di thread sendiri, supaya tidak antre di belakang chat atau pembuatan soal.
    private final ExecutorService answerWorker = Executors.newFixedThreadPool(2);
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();

    QuizController(UserStore users, QuizStore quizzes, GeminiClient gemini, ExecutorService worker,
                   HistoryStore history) {
        this.users = users;
        this.quizzes = quizzes;
        this.gemini = gemini;
        this.history = history;
        this.worker = worker;
    }

    private record Result(long userId, QuizSession session, String title, String note) {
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

        int total = event.getOption("jumlah").getAsInt();
        if (!QuizSession.QUESTION_CHOICES.contains(total)) {
            Replies.ephemeral(event, "Pilih jumlah soal 10, 20, 30, 40, atau 50.");
            return;
        }

        Message.Attachment attachment = event.getOption("materi", OptionMapping::getAsAttachment);
        if (attachment != null) {
            if (!MaterialReader.isSupported(attachment.getFileName())) {
                Replies.ephemeral(event, "Format materi harus PDF, DOCX, atau PPTX. "
                        + "File .doc atau .ppt lama simpan ulang dulu ke format baru.");
                return;
            }
            if (attachment.getSize() > MaterialReader.MAX_FILE_BYTES) {
                Replies.ephemeral(event, "Ukuran file materi maksimal 10 MB.");
                return;
            }
        }

        QuizSession session = new QuizSession(topic, total);
        session.attachment = attachment;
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
        if (parts.length == 3 && parts[0].equals(PAGE_PREFIX)) {
            showPage(event, parts[1], parts[2]);
            return;
        }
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
                        answerWorker.submit(() -> {
                            if (STOP_KEY.equals(parts[3])) {
                                stopQuiz(userId, session, hook);
                            } else {
                                processAnswer(userId, session, parts[3], hook);
                            }
                        });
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

        if (session.answers.size() >= session.total) {
            showSummary(userId, session, "🏁 Kuis selesai!", "");
            endSession(userId, session);
        } else {
            showQuestion(userId, session);
        }
    }

    // Pengguna menekan Berhenti. Jawaban benar yang sudah didapat tetap masuk skor.
    private void stopQuiz(long userId, QuizSession session, InteractionHook hook) {
        synchronized (session) {
            if (sessions.get(userId) != session) {
                return;
            }
            // Hook baru dipakai karena token interaksi lama bisa kedaluwarsa (15 menit).
            session.hook = hook;
        }
        showSummary(userId, session, "⏹️ Kuis dihentikan", "");
        discard(userId, session);
    }

    private void showSummary(long userId, QuizSession session, String title, String note) {
        Result result = new Result(userId, session, title, note);
        if (QuizEmbeds.summaryPages(session) > 1) {
            results.put(session.id, result);
            timer.schedule(() -> results.remove(session.id), SUMMARY_KEEP_MINUTES, TimeUnit.MINUTES);
        }
        session.hook.editOriginalEmbeds(QuizEmbeds.summary(session, title, note, 0))
                .setComponents(pageButtons(session, 0))
                .queue(null, failure -> LOG.warn("Gagal mengirim hasil: {}", failure.getMessage()));
        sendReview(userId, session);
    }

    // Ulasan (review) dan riwayat, dikirim otomatis setiap kuis selesai.
    private void sendReview(long userId, QuizSession session) {
        if (session.answers.isEmpty()) {
            return;
        }
        List<HistoryStore.Entry> latest = List.of();
        try {
            history.add(userId, session.topic, session.correctCount(), session.answers.size());
            latest = history.latest(userId, 5);
        } catch (SQLException exception) {
            LOG.error("Gagal menyimpan riwayat kuis", exception);
        }
        session.hook.sendMessageEmbeds(QuizEmbeds.review(session, latest))
                .queue(null, failure -> LOG.warn("Gagal mengirim ulasan: {}", failure.getMessage()));
    }

    private static List<ActionRow> pageButtons(QuizSession session, int page) {
        int pages = QuizEmbeds.summaryPages(session);
        if (pages <= 1) {
            return List.of();
        }
        String prefix = PAGE_PREFIX + ":" + session.id + ":";
        return List.of(ActionRow.of(
                Button.secondary(prefix + (page - 1), "◀ Sebelumnya").withDisabled(page == 0),
                Button.secondary(prefix + (page + 1), "Berikutnya ▶").withDisabled(page == pages - 1)));
    }

    private void showPage(ButtonInteractionEvent event, String sessionId, String pageText) {
        Result result = results.get(sessionId);
        if (result == null) {
            Replies.ephemeral(event, "Rangkuman ini sudah kedaluwarsa.");
            return;
        }
        if (result.userId() != event.getUser().getIdLong()) {
            Replies.ephemeral(event, "Rangkuman ini bukan milik Anda.");
            return;
        }
        int page = Integer.parseInt(pageText);
        event.editMessageEmbeds(QuizEmbeds.summary(result.session(), result.title(), result.note(), page))
                .setComponents(pageButtons(result.session(), page))
                .queue(null, failure -> LOG.warn("Gagal pindah halaman: {}", failure.getMessage()));
    }

    // Membuat semua soal di awal, supaya pindah soal cepat.
    private void prepareQuiz(long userId, QuizSession session) {
        if (session.attachment != null) {
            try {
                session.material = readMaterial(session.attachment);
            } catch (Exception exception) {
                if (exception instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                LOG.warn("Gagal membaca materi: {}", exception.toString());
                String reason = exception instanceof IOException
                        ? exception.getMessage() : "File gagal diunduh. Silakan coba lagi.";
                session.hook.editOriginalEmbeds(QuizEmbeds.notice("Materi tidak bisa dipakai", reason))
                        .queue();
                discard(userId, session);
                return;
            }
        }
        boolean apiFailed;
        try {
            GeminiClient.QuizSet quizSet = gemini.generateQuizSet(session.topic, session.total, session.material,
                    ready -> showProgress(session, ready));
            session.questions = quizSet.questions();
            apiFailed = quizSet.apiFailed();
        } catch (Exception exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            fail(userId, session, exception);
            return;
        }
        if (session.material != null && session.material.truncated()) {
            session.hook.sendMessage("Materi sangat panjang, hanya bagian awalnya yang dipakai.")
                    .setEphemeral(true).queue();
        }
        session.material = null;
        if (session.questions.size() < session.total) {
            String reason = apiFailed
                    ? " soal yang berhasil dibuat karena ada gangguan saat menghubungi Gemini."
                    : " soal unik yang bisa dibuat, supaya tidak ada soal dobel.";
            session.hook.sendMessage("Hanya " + session.questions.size() + " dari " + session.total + reason)
                    .setEphemeral(true).queue();
            session.total = session.questions.size();
        }
        showQuestion(userId, session);
    }

    static Material readMaterial(Message.Attachment attachment) throws Exception {
        try (InputStream stream = attachment.getProxy().download().get(30, TimeUnit.SECONDS)) {
            return MaterialReader.read(attachment.getFileName(),
                    stream.readNBytes(MaterialReader.MAX_FILE_BYTES + 1));
        }
    }

    private void showProgress(QuizSession session, int ready) {
        if (ready < session.total) {
            session.hook.editOriginal("⏳ Menyiapkan soal " + ready + "/" + session.total + "...")
                    .queue(null, failure -> LOG.warn("Gagal mengirim progres: {}", failure.getMessage()));
        }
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
            List<ActionRow> rows = new ArrayList<>();
            rows.add(ActionRow.of(buttons));
            if (QuizSession.isMathTopic(session.topic)) {
                rows.add(ActionRow.of(Button.danger(
                        BUTTON_PREFIX + ":" + session.id + ":" + number + ":" + STOP_KEY, "Berhenti")));
            }
            // setContent("") menghapus teks progres pembuatan soal.
            session.hook.editOriginalEmbeds(QuizEmbeds.question(session, quiz))
                    .setContent("")
                    .setComponents(rows)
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
                .setContent("")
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
            if (QuizSession.isMathTopic(session.topic)) {
                return;
            }
            session.timeout = timer.schedule(() -> {
                synchronized (session) {
                    if (sessions.get(userId) != session || session.busy || session.number != number) {
                        return;
                    }
                    session.busy = true;
                }
                showSummary(userId, session, "⏱️ Kuis berakhir",
                        "Tidak ada aktivitas selama " + ANSWER_TIMEOUT_SECONDS + " detik. ");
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