package id.unimus.chatgpting;

import io.github.cdimascio.dotenv.Dotenv;

import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Collectors;

public record Config(
        String discordBotToken,
        String discordBotId,
        String geminiApiKey,
        String verificationCode,
        String geminiModel,
        Path databasePath,
        Path schedulePath,
        String scheduleOwnerId,
        String tavilyApiKey,
        String jockieBotIds,
        String serverChannels) {

    private static final String DEFAULT_MODEL = "gemini-3.5-flash-lite";
    private static final String DEFAULT_DATABASE = "data/quiz.db";
    private static final String DEFAULT_SCHEDULE = "data/jadwal.txt";

    // Environment variable sistem diprioritaskan, lalu isi file .env.
    public static Config load() {
        Dotenv dotenv = Dotenv.configure()
                .ignoreIfMissing()
                .load();
        return new Config(
                required(dotenv, "DISCORD_BOT_TOKEN"),
                required(dotenv, "DISCORD_BOT_ID"),
                required(dotenv, "GEMINI_API_KEY"),
                required(dotenv, "QUIZ_VERIFICATION_CODE"),
                optional(dotenv, "GEMINI_MODEL", DEFAULT_MODEL),
                Path.of(optional(dotenv, "DATABASE_PATH", DEFAULT_DATABASE)),
                Path.of(optional(dotenv, "JADWAL_PATH", DEFAULT_SCHEDULE)),
                optional(dotenv, "JADWAL_OWNER_ID", ""),
                optional(dotenv, "TAVILY_API_KEY", ""),
                optional(dotenv, "JOCKIE_BOT_IDS", ""),
                channels(dotenv));
    }

    // Membaca semua baris CHANNEL_NAMA=ID, contoh CHANNEL_MY_PROJECT menjadi "my-project".
    private static String channels(Dotenv dotenv) {
        return dotenv.entries().stream()
                .filter(entry -> entry.getKey().startsWith("CHANNEL_"))
                .map(entry -> entry.getKey().substring("CHANNEL_".length())
                        .toLowerCase(Locale.ROOT).replace('_', '-') + ":" + entry.getValue().trim())
                .sorted()
                .collect(Collectors.joining(","));
    }

    private static String required(Dotenv dotenv, String name) {
        String value = dotenv.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Environment variable " + name + " wajib diisi.");
        }
        return value.trim();
    }

    private static String optional(Dotenv dotenv, String name, String defaultValue) {
        String value = dotenv.get(name);
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }
}