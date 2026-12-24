package id.unimus.chatgpting.lyrics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.util.Optional;

/**
 * Client untuk mencari lirik melalui LRCLIB.
 * Tidak membutuhkan API key.
 */
public final class LrclibClient {
    private static final String API_BASE = "https://lrclib.net/api";
    private static final String USER_AGENT = "ChatGPTING/1.0 (Discord lyrics integration)";

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /**
     * Mencari lagu berdasarkan judul dan artis.
     * syncedLyrics diprioritaskan; plainLyrics menjadi fallback.
     */
    public Optional<Lyrics> find(String title, String artist)
            throws IOException, InterruptedException {
        String cleanTitle = title == null ? "" : title.trim();
        String cleanArtist = artist == null ? "" : artist.trim();

        if (cleanTitle.isBlank()) {
            return Optional.empty();
        }

        String parameters;
        if (cleanArtist.isBlank()) {
            parameters = "q=" + encode(cleanTitle);
        } else {
            parameters = "track_name=" + encode(cleanTitle)
                    + "&artist_name=" + encode(cleanArtist);
        }

        Optional<Lyrics> result = search(parameters, cleanTitle, cleanArtist);
        if (result.isPresent()) {
            return result;
        }

        // Pencarian umum sebagai fallback jika pencarian judul/artis tidak menemukan hasil.
        String query = cleanTitle + (cleanArtist.isBlank() ? "" : " " + cleanArtist);
        return search("q=" + encode(query), cleanTitle, cleanArtist);
    }

    private Optional<Lyrics> search(String parameters, String requestedTitle, String requestedArtist)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(API_BASE + "/search?" + parameters))
                .timeout(Duration.ofSeconds(25))
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();

        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() == 429) {
            String retryAfter = response.headers().firstValue("Retry-After").orElse("beberapa saat");
            throw new IOException("LRCLIB membatasi permintaan. Coba lagi setelah " + retryAfter + ".");
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("LRCLIB mengembalikan HTTP " + response.statusCode() + ".");
        }

        JsonElement parsed;
        try {
            parsed = JsonParser.parseString(response.body());
        } catch (RuntimeException exception) {
            throw new IOException("Respons LRCLIB bukan JSON yang valid.", exception);
        }

        if (!parsed.isJsonArray()) {
            return Optional.empty();
        }

        JsonArray results = parsed.getAsJsonArray();
        Lyrics best = null;
        int bestScore = Integer.MIN_VALUE;

        for (JsonElement element : results) {
            if (!element.isJsonObject()) {
                continue;
            }

            Lyrics candidate = parseLyrics(element.getAsJsonObject());
            int score = score(candidate, requestedTitle, requestedArtist);

            if (best == null || score > bestScore) {
                best = candidate;
                bestScore = score;
            }
        }

        return Optional.ofNullable(best);
    }

    private static Lyrics parseLyrics(JsonObject object) {
        return new Lyrics(
                readString(object, "trackName"),
                readString(object, "artistName"),
                readString(object, "albumName"),
                readString(object, "plainLyrics"),
                readString(object, "syncedLyrics"),
                readBoolean(object, "instrumental"),
                readLong(object, "id")
        );
    }

    private static int score(Lyrics lyrics, String requestedTitle, String requestedArtist) {
        String actualTitle = normalize(lyrics.trackName());
        String wantedTitle = normalize(requestedTitle);
        String actualArtist = normalize(lyrics.artistName());
        String wantedArtist = normalize(requestedArtist);

        int score = 0;

        if (!wantedTitle.isBlank() && actualTitle.equals(wantedTitle)) {
            score += 100;
        } else if (!wantedTitle.isBlank()
                && (actualTitle.contains(wantedTitle) || wantedTitle.contains(actualTitle))) {
            score += 45;
        }

        if (!wantedArtist.isBlank() && actualArtist.equals(wantedArtist)) {
            score += 60;
        } else if (!wantedArtist.isBlank()
                && (actualArtist.contains(wantedArtist) || wantedArtist.contains(actualArtist))) {
            score += 25;
        }

        if (!lyrics.syncedLyrics().isBlank()) {
            score += 15;
        } else if (!lyrics.plainLyrics().isBlank()) {
            score += 10;
        }

        return score;
    }

    private static String readString(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value == null || value.isJsonNull() ? "" : value.getAsString();
    }

    private static boolean readBoolean(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && !value.isJsonNull() && value.getAsBoolean();
    }

    private static long readLong(JsonObject object, String key) {
        JsonElement value = object.get(key);
        try {
            return value == null || value.isJsonNull() ? 0L : value.getAsLong();
        } catch (RuntimeException ignored) {
            return 0L;
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "")
                .toLowerCase()
                .replaceAll("[^a-z0-9]+", " ")
                .trim()
                .replaceAll("\\s+", " ");
    }

    public record Lyrics(
            String trackName,
            String artistName,
            String albumName,
            String plainLyrics,
            String syncedLyrics,
            boolean instrumental,
            long id
    ) {
        public String text() {
            return !syncedLyrics.isBlank() ? syncedLyrics : plainLyrics;
        }

        public boolean isSynced() {
            return !syncedLyrics.isBlank();
        }
    }
}
