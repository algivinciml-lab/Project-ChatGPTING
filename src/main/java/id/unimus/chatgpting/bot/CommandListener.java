package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.Config;
import id.unimus.chatgpting.storage.UserStore;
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
import java.sql.SQLException;
import java.util.List;

final class CommandListener extends ListenerAdapter {
    private static final Logger LOG = LoggerFactory.getLogger(CommandListener.class);

    private final Config config;
    private final UserStore users;
    private final QuizController quizController;

    CommandListener(Config config, UserStore users, QuizController quizController) {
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
            users.verify(user.getIdLong(), user.getName());
            Replies.ephemeral(event, "Verifikasi berhasil. Selamat datang, " + user.getName() + "!");
        } catch (SQLException exception) {
            LOG.error("Gagal menyimpan verifikasi", exception);
            Replies.ephemeral(event, "Verifikasi gagal disimpan. Silakan coba lagi nanti.");
        }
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
