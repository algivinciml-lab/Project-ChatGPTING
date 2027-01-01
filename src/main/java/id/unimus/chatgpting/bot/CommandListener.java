package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.Config;
import id.unimus.chatgpting.storage.UserStore;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.ExecutorService;

final class CommandListener extends ListenerAdapter {
    private static final Logger LOG = LoggerFactory.getLogger(CommandListener.class);

    private final Config config;
    private final UserStore users;
    private final QuizController quizController;

    private final Summarizer summarizer;
    private final ExecutorService worker;

    CommandListener(Config config, UserStore users, QuizController quizController,
                    Summarizer summarizer, ExecutorService worker) {
        this.summarizer = summarizer;
        this.worker = worker;
        this.config = config;
        this.users = users;
        this.quizController = quizController;
    }

    static List<CommandData> definitions() {
        OptionData answerOption = new OptionData(OptionType.STRING, "pilihan",
                "Pilih jawaban A, B, C, atau D.", true)
                .addChoice("A", "A")
                .addChoice("B", "B")
                .addChoice("C", "C")
                .addChoice("D", "D");

        return List.of(
                Commands.slash("verifikasi", "Verifikasi akun untuk menggunakan kuis.")
                        .addOption(OptionType.STRING, "kode", "Kode verifikasi.", true),
                Commands.slash("kuis", "Mulai kuis pilihan ganda (10-50 soal).")
                        .addOption(OptionType.STRING, "topik", "Topik atau nama materi (2-100 karakter).", true)
                        .addOptions(questionCountOption())
                        .addOption(OptionType.ATTACHMENT, "materi",
                                "Opsional: file PDF, DOCX, atau PPTX (maks. 10 MB).", false),
                Commands.slash("rangkum", "Rangkum file materi.")
                        .addOption(OptionType.ATTACHMENT, "file", "PDF, DOCX, atau PPTX (maks. 10 MB).", true),
                Commands.slash("jawab", "Kirim jawaban untuk kuis aktif.")
                        .addOptions(answerOption),
                Commands.slash("skor", "Lihat skor kuis Anda."));
    }

    private static OptionData questionCountOption() {
        OptionData option = new OptionData(OptionType.INTEGER, "jumlah", "Jumlah soal.", true);
        QuizSession.QUESTION_CHOICES.forEach(count -> option.addChoice(count + " soal", (long) count));
        return option;
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        switch (event.getName()) {
            case "verifikasi" -> verify(event);
            case "kuis" -> quizController.start(event);
            case "rangkum" -> summarize(event);
            case "jawab" -> answer(event);
            case "skor" -> showScore(event);
            default -> Replies.ephemeral(event, "Perintah tidak dikenal.");
        }
    }

    private void verify(SlashCommandInteractionEvent event) {
        byte[] expected = config.verificationCode().getBytes(StandardCharsets.UTF_8);
        byte[] submitted = event.getOption("kode").getAsString().getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, submitted)) {
            Replies.ephemeral(event, "Kode verifikasi salah.");
            return;
        }

        try {
            User user = event.getUser();
            boolean newUser = !users.isVerified(user.getIdLong());
            users.verify(user.getIdLong(), user.getName());
            String success = "Verifikasi berhasil. Selamat datang, " + user.getName() + "!";
            if (!newUser) {
                Replies.ephemeral(event, success);
                return;
            }
            event.reply(success).setEphemeral(true).queue(hook -> welcome(event, user));
        } catch (SQLException exception) {
            LOG.error("Gagal menyimpan verifikasi", exception);
            Replies.ephemeral(event, "Verifikasi gagal disimpan. Silakan coba lagi nanti.");
        }
    }

    // Perkenalan untuk user baru. Terlihat di channel, dan developer benar-benar di-tag.
    private void welcome(SlashCommandInteractionEvent event, User user) {
        String ownerId = config.scheduleOwnerId();
        boolean hasOwner = ownerId.matches("\\d{15,20}");
        String developer = hasOwner ? "<@" + ownerId + ">" : "(belum diatur)";
        String text = user.getAsMention() + " Halo, selamat menikmati pelayanan ChatGPTING, anda bisa menggunakan "
                + "beberapa fitur umum yang tersedia, jika membutuhkan layanan premium anda bisa mendapat lisensi "
                + "dengan menghubungi developer " + developer;
        var message = event.getHook().sendMessage(text).setEphemeral(false).setAllowedMentions(List.of())
                .mentionUsers(user.getId());
        if (hasOwner) {
            message.mentionUsers(ownerId);
        }
        message.queue(null, failure -> LOG.warn("Gagal mengirim perkenalan: {}", failure.getMessage()));
    }

    private void summarize(SlashCommandInteractionEvent event) {
        long userId = event.getUser().getIdLong();
        try {
            if (!users.isVerified(userId)) {
                Replies.ephemeral(event, "Verifikasi dahulu dengan `/verifikasi`.");
                return;
            }
        } catch (SQLException exception) {
            LOG.error("Gagal memeriksa verifikasi", exception);
            Replies.ephemeral(event, "Rangkuman belum dapat diproses. Silakan coba lagi nanti.");
            return;
        }
        Message.Attachment file = event.getOption("file").getAsAttachment();
        event.deferReply().queue();
        worker.submit(() -> {
            String result;
            try {
                result = summarizer.summarize(userId, file);
            } catch (Exception exception) {
                if (exception instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                LOG.warn("Gagal merangkum: {}", exception.toString());
                result = "Gagal merangkum. Pastikan file PDF, DOCX, atau PPTX (maks. 10 MB), lalu coba lagi.";
            }
            for (String chunk : DiscordText.split(result, DiscordText.MESSAGE_LIMIT)) {
                event.getHook().sendMessage(chunk).setAllowedMentions(List.of())
                        .queue(null, failure -> LOG.warn("Gagal mengirim rangkuman: {}", failure.getMessage()));
            }
        });
    }

    private void answer(SlashCommandInteractionEvent event) {
        if (quizController.hasSession(event.getUser().getIdLong())) {
            Replies.ephemeral(event, "Jawab dengan menekan tombol di bawah soal.");
        } else {
            Replies.ephemeral(event, "Anda tidak memiliki kuis aktif. Gunakan `/kuis` untuk memulai.");
        }
    }

    private void showScore(SlashCommandInteractionEvent event) {
        long userId = event.getUser().getIdLong();
        try {
            if (!users.isVerified(userId)) {
                Replies.ephemeral(event, "Verifikasi dahulu dengan `/verifikasi`.");
                return;
            }
            Replies.ephemeral(event, "Skor Anda: **" + users.score(userId) + "** poin.");
        } catch (SQLException exception) {
            LOG.error("Gagal membaca skor", exception);
            Replies.ephemeral(event, "Skor belum dapat dibaca. Silakan coba lagi nanti.");
        }
    }
}
