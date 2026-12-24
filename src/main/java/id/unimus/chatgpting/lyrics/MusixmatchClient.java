package id.unimus.chatgpting.lyrics;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

// Lirik dari Musixmatch (berlisensi). Paket gratis hanya memberi cuplikan (preview).
public final class MusixmatchClient {
    private static final String ENDPOINT = "https://api.musixmatch.com/ws/1.1/";

    private final String apiKey;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public MusixmatchClient(String apiKey) {
        this.apiKey = apiKey;
    }

    // text (lirik), copyright (hak cipta), url (halaman lagu). text kosong jika tidak tersedia.
    public record Lyrics(String text, String copyright, String url) {
    }

    public Lyrics find(String title, String artist) throws IOException, InterruptedException {
        String searchUrl = "https://www.musixmatch.com/search?query=" + encode(title + " " + artist);
        if (apiKey == null || apiKey.isBlank()) {
            return new Lyrics("", "", searchUrl);
        }
        String query = "?q_track=" + encode(title) + "&q_artist=" + encode(artist) + "&apikey=" + encode(apiKey);

        JsonObject track = body("matcher.track.get" + query);
        String url = track != null && track.has("track")
                ? text(track.getAsJsonObject("track"), "track_share_url") : "";
        JsonObject found = body("matcher.lyrics.get" + query);
        JsonObject lyrics = found != null && found.has("lyrics") ? found.getAsJsonObject("lyrics") : null;
        return new Lyrics(
                lyrics == null ? "" : text(lyrics, "lyrics_body"),
                lyrics == null ? "" : text(lyrics, "lyrics_copyright"),
                url.isEmpty() ? searchUrl : url);
    }

    // Mengembalikan "body" dari respons, atau null jika lagu tidak ditemukan.
    private JsonObject body(String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(ENDPOINT + path))
                .timeout(Duration.ofSeconds(15))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        try {
            JsonObject message = JsonParser.parseString(response.body())
                    .getAsJsonObject().getAsJsonObject("message");
            int status = message.getAsJsonObject("header").get("status_code").getAsInt();
            if (status == 404) {
                return null;
            }
            if (status != 200) {
                throw new IOException("Musixmatch mengembalikan status " + status + ".");
            }
            return message.get("body").isJsonObject() ? message.getAsJsonObject("body") : null;
        } catch (RuntimeException exception) {
            throw new IOException("Respons Musixmatch tidak valid.", exception);
        }
    }

    private static String text(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString().trim() : "";
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
