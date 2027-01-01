package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.gemini.GeminiClient;
import id.unimus.chatgpting.gemini.Material;
import net.dv8tion.jda.api.entities.Message;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Merangkum file materi, dan mengingat rangkuman terakhir tiap user (hilang saat bot restart).
final class Summarizer {
    private final GeminiClient gemini;
    private final Map<Long, String> last = new ConcurrentHashMap<>();

    Summarizer(GeminiClient gemini) {
        this.gemini = gemini;
    }

    // IOException dari pembacaan file berisi pesan yang aman ditampilkan.
    String summarize(long userId, Message.Attachment attachment) throws Exception {
        Material material = QuizController.readMaterial(attachment);
        String summary = "**Rangkuman: " + attachment.getFileName() + "**\n" + gemini.summarize(material);
        if (material.truncated()) {
            summary += "\n\n_Materinya sangat panjang, jadi hanya bagian awal yang dirangkum._";
        }
        last.put(userId, summary);
        return summary;
    }

    String compose(String request) throws Exception {
        return gemini.compose(request);
    }

    String last(long userId) {
        return last.get(userId);
    }
}
