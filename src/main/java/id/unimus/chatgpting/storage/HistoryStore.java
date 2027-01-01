package id.unimus.chatgpting.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

// Menyimpan riwayat (history) kuis yang sudah selesai.
public final class HistoryStore {
    private final Database database;

    public HistoryStore(Database database) {
        this.database = database;
    }

    public record Entry(String topic, int correct, int answered) {
    }

    public void add(long discordId, String topic, int correct, int answered) throws SQLException {
        String sql = "INSERT INTO quiz_history (discord_id, topic, correct, answered, finished_at) "
                + "VALUES (?, ?, ?, ?, ?)";
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, Long.toString(discordId));
            statement.setString(2, topic);
            statement.setInt(3, correct);
            statement.setInt(4, answered);
            statement.setString(5, Instant.now().toString());
            statement.executeUpdate();
        }
    }

    // Yang terbaru ada di urutan pertama.
    public List<Entry> latest(long discordId, int limit) throws SQLException {
        String sql = "SELECT topic, correct, answered FROM quiz_history "
                + "WHERE discord_id = ? ORDER BY id DESC LIMIT ?";
        List<Entry> entries = new ArrayList<>();
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, Long.toString(discordId));
            statement.setInt(2, limit);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    entries.add(new Entry(result.getString(1), result.getInt(2), result.getInt(3)));
                }
            }
        }
        return entries;
    }
}
