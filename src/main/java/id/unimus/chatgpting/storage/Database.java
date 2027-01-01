package id.unimus.chatgpting.storage;

import org.sqlite.SQLiteConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

// Pemegang koneksi SQLite. Skema sama dengan versi lama, jadi quiz.db lama tetap bisa dipakai.
public final class Database {
    private final String jdbcUrl;
    private final Properties properties;

    public Database(Path databasePath) throws IOException {
        Path absolutePath = databasePath.toAbsolutePath();
        Path parent = absolutePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        jdbcUrl = "jdbc:sqlite:" + absolutePath;

        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(5000);
        properties = config.toProperties();
    }

    public Connection open() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, properties);
    }

    public void initialize() throws SQLException {
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS users (
                        discord_id TEXT PRIMARY KEY,
                        username TEXT NOT NULL,
                        verified_at TEXT NOT NULL,
                        score INTEGER NOT NULL DEFAULT 0
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS quiz_history (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        discord_id TEXT NOT NULL,
                        topic TEXT NOT NULL,
                        correct INTEGER NOT NULL,
                        answered INTEGER NOT NULL,
                        finished_at TEXT NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS active_quizzes (
                        discord_id TEXT PRIMARY KEY REFERENCES users(discord_id) ON DELETE CASCADE,
                        topic TEXT NOT NULL,
                        question TEXT NOT NULL,
                        option_a TEXT NOT NULL,
                        option_b TEXT NOT NULL,
                        option_c TEXT NOT NULL,
                        option_d TEXT NOT NULL,
                        correct_answer TEXT NOT NULL,
                        explanation TEXT NOT NULL,
                        created_at TEXT NOT NULL
                    )
                    """);
        }
    }
}
