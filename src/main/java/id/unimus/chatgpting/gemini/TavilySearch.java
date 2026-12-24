package id.unimus.chatgpting.gemini;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

// Web search (pencarian web) lewat Tavily, untuk informasi terbaru.
public final class TavilySearch {
    private static final String ENDPOINT = "https://api.tavily.com/search";
    private static final int MAX_RESULTS = 4;
    private static final int MAX_CONTENT_LENGTH = 800;

    private final String apiKey;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    public TavilySearch(String apiKey) {
        this.apiKey = apiKey;
    }

    // result (hasil): content (isi) untuk dibaca model, url (alamat) untuk sumber.
    record Result(String content, String url) {
    }

    boolean isEnabled() {
        return apiKey != null && !apiKey.isBlank();
    }

    List<Result> search(String query) throws IOException, InterruptedException {
        JsonObject body = new JsonObject();
        body.addProperty("query", query);
        body.addProperty("max_results", MAX_RESULTS);
        body.addProperty("search_depth", "basic"); // basic (dasar) = 1 kredit

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(ENDPOINT))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Tavily mengembalikan HTTP " + response.statusCode() + ".");
        }
        try {
            List<Result> results = new ArrayList<>();
            for (JsonElement element : JsonParser.parseString(response.body())
                    .getAsJsonObject().getAsJsonArray("results")) {
                JsonObject item = element.getAsJsonObject();
                String content = item.get("title").getAsString() + ": " + item.get("content").getAsString();
                results.add(new Result(
                        content.substring(0, Math.min(content.length(), MAX_CONTENT_LENGTH)),
                        item.get("url").getAsString()));
            }
            return results;
        } catch (RuntimeException exception) {
            throw new IOException("Respons Tavily tidak valid.", exception);
        }
    }
}
