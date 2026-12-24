package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.gemini.QuizQuestion;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;

import java.util.List;

final class QuizEmbeds {
    static final List<String> ANSWER_KEYS = List.of("A", "B", "C", "D");
    private static final int COLOR = 0x5865F2;

    private QuizEmbeds() {
    }

    static MessageEmbed question(QuizSession session, QuizQuestion quiz) {
        EmbedBuilder embed = new EmbedBuilder()
                .setColor(COLOR)
                .setTitle("Soal " + session.number + "/" + QuizSession.TOTAL_QUESTIONS)
                .setDescription(shorten(quiz.question(), 2000));
        for (String key : ANSWER_KEYS) {
            embed.addField("Pilihan " + key, shorten(quiz.options().get(key), 500), false);
        }
        return embed.setFooter("Materi: " + shorten(session.topic, 100)).build();
    }

    // summary (rangkuman): semua jawaban benar/salah. Batas embed Discord 6000 karakter.
    static MessageEmbed summary(QuizSession session, String title, String note) {
        EmbedBuilder embed = new EmbedBuilder()
                .setColor(COLOR)
                .setTitle(title)
                .setDescription(note + "Benar **" + session.correctCount() + "** dari "
                        + session.answers.size() + " soal terjawab.")
                .setFooter("Materi: " + shorten(session.topic, 100));
        for (int i = 0; i < session.answers.size(); i++) {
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
