package id.unimus.chatgpting.storage;

import id.unimus.chatgpting.gemini.QuizQuestion;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;

public final class QuizStore {
    private final Database database;

    public QuizStore(Database database) {
        this.database = database;
    }

    public void save(long discordId, String topic, QuizQuestion quiz) throws SQLException {
        String sql = """
                INSERT INTO active_quizzes (
                    discord_id, topic, question, option_a, option_b, option_c, option_d,
                    correct_answer, explanation, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(discord_id) DO UPDATE SET
                    topic = excluded.topic,
                    question = excluded.question,
                    option_a = excluded.option_a,
                    option_b = excluded.option_b,
                    option_c = excluded.option_c,
                    option_d = excluded.option_d,
                    correct_answer = excluded.correct_answer,
                    explanation = excluded.explanation,
                    created_at = excluded.created_at
                """;
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, Long.toString(discordId));
            statement.setString(2, topic);
            statement.setString(3, quiz.question());
            statement.setString(4, quiz.options().get("A"));
            statement.setString(5, quiz.options().get("B"));
            statement.setString(6, quiz.options().get("C"));
            statement.setString(7, quiz.options().get("D"));
            statement.setString(8, quiz.correctAnswer());
            statement.setString(9, quiz.explanation());
            statement.setString(10, Instant.now().toString());
            statement.executeUpdate();
        }
    }

    public boolean hasActive(long discordId) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT 1 FROM active_quizzes WHERE discord_id = ?")) {
            statement.setString(1, Long.toString(discordId));
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    // Membuang soal aktif tanpa menilai jawaban dan tanpa mengubah skor.
    public void discard(long discordId) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM active_quizzes WHERE discord_id = ?")) {
            statement.setString(1, Long.toString(discordId));
            statement.executeUpdate();
        }
    }

    // Menilai jawaban, menghapus soal aktif, dan menambah skor bila benar, dalam satu transaksi.
    public Optional<Submission> submit(long discordId, String answer) throws SQLException {
        String id = Long.toString(discordId);
        try (Connection connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                String correctAnswer;
                String explanation;
                try (PreparedStatement select = connection.prepareStatement(
                        "SELECT correct_answer, explanation FROM active_quizzes WHERE discord_id = ?")) {
                    select.setString(1, id);
                    try (ResultSet result = select.executeQuery()) {
                        if (!result.next()) {
                            connection.commit();
                            return Optional.empty();
                        }
                        correctAnswer = result.getString("correct_answer");
                        explanation = result.getString("explanation");
                    }
                }

                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM active_quizzes WHERE discord_id = ?")) {
                    delete.setString(1, id);
                    if (delete.executeUpdate() != 1) {
                        throw new SQLException("Kuis aktif berubah sebelum jawaban diproses.");
                    }
                }

                boolean correct = correctAnswer.equals(answer);
                if (correct) {
                    try (PreparedStatement update = connection.prepareStatement(
                            "UPDATE users SET score = score + 1 WHERE discord_id = ?")) {
                        update.setString(1, id);
                        if (update.executeUpdate() != 1) {
                            throw new SQLException("User terverifikasi tidak ditemukan saat menambah skor.");
                        }
                    }
                }
                connection.commit();
                return Optional.of(new Submission(correct, correctAnswer, explanation));
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public record Submission(boolean correct, String correctAnswer, String explanation) {
    }
}
