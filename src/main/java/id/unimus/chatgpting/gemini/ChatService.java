package id.unimus.chatgpting.gemini;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Menyimpan riwayat singkat percakapan !chat di memori (per server + channel + user).
public final class ChatService {
    private static final int MAX_HISTORY_TURNS = 12;
    private static final int MAX_OUTPUT_TOKENS = 512;
    private static final long HISTORY_TTL_MILLIS = Duration.ofMinutes(30).toMillis();

    private final GeminiClient gemini;
    private final Map<String, Conversation> conversations = new ConcurrentHashMap<>();

    public ChatService(GeminiClient gemini) {
        this.gemini = gemini;
    }

    public String reply(String conversationId, String message) throws IOException, InterruptedException {
        long now = System.currentTimeMillis();
        conversations.entrySet().removeIf(
                entry -> now - entry.getValue().lastActivityMillis > HISTORY_TTL_MILLIS);
        Conversation conversation = conversations.computeIfAbsent(
                conversationId, ignored -> new Conversation());

        synchronized (conversation) {
            conversation.lastActivityMillis = now;
            List<Turn> turns = new ArrayList<>(conversation.history);
            turns.add(new Turn("user", message));

            String answer = gemini.chat(turns, MAX_OUTPUT_TOKENS);

            conversation.history.addLast(new Turn("user", message));
            conversation.history.addLast(new Turn("model", answer));
            while (conversation.history.size() > MAX_HISTORY_TURNS) {
                conversation.history.removeFirst();
            }
            conversation.lastActivityMillis = System.currentTimeMillis();
            return answer;
        }
    }

    private static final class Conversation {
        private final Deque<Turn> history = new ArrayDeque<>();
        private volatile long lastActivityMillis = System.currentTimeMillis();
    }
}
