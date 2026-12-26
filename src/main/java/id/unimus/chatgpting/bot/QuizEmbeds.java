package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.gemini.QuizQuestion;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;

import java.util.List;

final class QuizEmbeds {
    static final List<String> ANSWER_KEYS = List.of("A", "B", "C", "D");
    private static final int COLOR = 0x5865F2;
    static final int SUMMARY_PAGE_SIZE = 10;

    private QuizEmbeds() {
    }

    static MessageEmbed question(QuizSession session, QuizQuestion quiz) {
        EmbedBuilder embed = new EmbedBuilder()
                .setColor(COLOR)
                .setTitle("Soal " + session.number + "/" + session.total)
                .setDescription(shorten(quiz.question(), 2000));
        for (String key : ANSWER_KEYS) {
            embed.addField("Pilihan " + key, shorten(quiz.options().get(key), 500), false);
        }
        return embed.setFooter("Materi: " + shorten(session.topic, 100)).build();
    }

    static int summaryPages(QuizSession session) {
        return Math.max(1, (session.answers.size() + SUMMARY_PAGE_SIZE - 1) / SUMMARY_PAGE_SIZE);
    }

    // summary (rangkuman): jawaban benar/salah, 10 soal per halaman karena batas embed Discord.
    static MessageEmbed summary(QuizSession session, String title, String note, int page) {
        EmbedBuilder embed = new EmbedBuilder()
                .setColor(COLOR)
                .setTitle(title)
                .setDescription(note + "Benar **" + session.correctCount() + "** dari "
                        + session.answers.size() + " soal terjawab.")
                .setFooter("Materi: " + shorten(session.topic, 100)
                        + " · Halaman " + (page + 1) + "/" + summaryPages(session));
        int first = page * SUMMARY_PAGE_SIZE;
        int end = Math.min(first + SUMMARY_PAGE_SIZE, session.answers.size());
        for (int i = first; i < end; i++) {
            QuizQuestion quiz = session.questions.get(i);
            String chosen = session.answers.get(i);
            boolean correct = chosen.equals(quiz.correctAnswer());
            String value = shorten(quiz.question(), 140)
                    + "\nJawabanmu: **" + chosen + ".** " + shorten(quiz.options().get(chosen), 60)
                    + (correct ? "" : "\nBenar: **" + quiz.correctAnswer() + ".** "
                            + shorten(quiz.options().get(quiz.correctAnswer()), 60))
                    + "\n_" + shorten(quiz.explanation(), 120) + "_";
            embed.addField((correct ? "✅" : "❌") + " Soal " + (i + 1), value, false);
        }
        return embed.build();
    }

    static MessageEmbed notice(String title, String description) {
        return new EmbedBuilder()
                .setColor(COLOR)
                .setTitle(title)
                .setDescription(description)
                .build();
    }

    static String shorten(String text, int limit) {
        return text.length() <= limit ? text : text.substring(0, limit - 3) + "...";
    }
}
