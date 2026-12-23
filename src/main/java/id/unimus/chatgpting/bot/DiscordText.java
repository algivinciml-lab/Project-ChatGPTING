package id.unimus.chatgpting.bot;

import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

final class DiscordText {
    static final int MESSAGE_LIMIT = 1900;
    private static final Logger LOG = LoggerFactory.getLogger(DiscordText.class);

    private DiscordText() {
    }

    // Mengirim teks panjang sebagai beberapa pesan. Mention (@everyone, @user, dll.) dimatikan.
    static void send(MessageChannel channel, String text) {
        for (String chunk : split(text, MESSAGE_LIMIT)) {
            channel.sendMessage(chunk)
                    .setAllowedMentions(List.of())
                    .queue(null, exception -> LOG.warn("Gagal mengirim pesan: {}", exception.getMessage()));
        }
    }

    // Memotong teks per batas karakter, sebisanya di baris baru atau spasi.
    static List<String> split(String text, int limit) {
        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + limit, text.length());
            if (end < text.length()) {
                int breakAt = Math.max(text.lastIndexOf('\n', end), text.lastIndexOf(' ', end));
                if (breakAt > start) {
                    end = breakAt;
                }
            }
            String chunk = text.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            start = end;
            while (start < text.length() && Character.isWhitespace(text.charAt(start))) {
                start++;
            }
        }
        return chunks;
    }
}
