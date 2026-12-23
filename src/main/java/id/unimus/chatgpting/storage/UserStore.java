package id.unimus.chatgpting.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;

public final class UserStore {
    private final Database database;

    public UserStore(Database database) {
        this.database = database;
    }

    public void verify(long discordId, String username) throws SQLException {
        String sql = """
                INSERT INTO users (discord_id, username, verified_at)
                VALUES (?, ?, ?)
                ON CONFLICT(discord_id) DO UPDATE SET
                    username = excluded.username,
                    verified_at = excluded.verified_at
                """;
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, Long.toString(discordId));
            statement.setString(2, username);
            statement.setString(3, Instant.now().toString());
            statement.executeUpdate();
        }
    }

    public boolean isVerified(long discordId) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT 1 FROM users WHERE discord_id = ?")) {
            statement.setString(1, Long.toString(discordId));
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    public long score(long discordId) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT score FROM users WHERE discord_id = ?")) {
            statement.setString(1, Long.toString(discordId));
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new SQLException("User terverifikasi tidak ditemukan saat membaca skor.");
                }
                return result.getLong("score");
            }
        }
    }
}
