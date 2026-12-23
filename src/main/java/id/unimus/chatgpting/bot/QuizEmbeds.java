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
        if (session.lastResult != null) {
            embed.addField("Soal sebelumnya", shorten(session.lastResult, 1024), false);
        }
        return embed.setFooter("Materi: " + session.topic).build();
    }

    static MessageEmbed result(QuizSession session, String status) {
        return new EmbedBuilder()
                .setColor(COLOR)
                .setTitle(status)
                .setDescription(shorten(session.lastResult, 2000))
                .addField("Benar", session.correctCount + " dari " + session.number + " soal", false)
                .setFooter("Materi: " + session.topic)
                .build();
    }

    static MessageEmbed notice(String title, String description) {
        return new EmbedBuilder()
                .setColor(COLOR)
                .setTitle(title)
                .setDescription(description)
                .build();
    }

    private static String shorten(String text, int limit) {
        return text.length() <= limit ? text : text.substring(0, limit - 3) + "...";
    }
}
