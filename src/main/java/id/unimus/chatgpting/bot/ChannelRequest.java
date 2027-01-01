package id.unimus.chatgpting.bot;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Mengenali perintah seperti "tolong kirim ... di channel umum" atau "kirim ke <#123>: Halo".
// Hanya dikenali bila kalimat diawali "kirim" atau "rangkum ... lalu kirim" (boleh didahului tolong/coba/dll).
// target = nama channel atau ID; text = tulisan setelah titik dua (kosong bila tidak ada).
record ChannelRequest(String target, String text) {
    private static final Pattern SEND = Pattern.compile(
            "(?i)^\\s*(?:(?:sekarang|ayo|tolong|coba|mohon|bisa)\\s+)*"
                    + "(?:(?:rangkum(?:kan)?|buat(?:kan)?\\s+rangkuman)\\b[^:?]*?\\b(?:lalu|terus|dan|kemudian)\\s+)?"
                    + "kirim(kan)?\\b");
    private static final Pattern TARGET = Pattern.compile(
            "(?i)\\b(?:ke|di)\\s+(?:(?:channel|saluran)\\s+(?:<#(\\d+)>|#?([\\p{L}\\p{N}_-]+))|<#(\\d+)>)\\s*(:)?");

    private static final Pattern RETRY = Pattern.compile(
            "(?i)^\\s*(?:(?:sekarang|ayo|tolong|coba|mohon|bisa)\\s+)*kirim(?:kan)?"
                    + "(?:\\s+(?:lagi|ulang|sekarang|dong|ya))*[\\s.!?]*$");

    // "sekarang coba kirim" atau "kirim ulang": mengulang permintaan kirim yang terakhir.
    static boolean isRetry(String message) {
        return RETRY.matcher(message).matches();
    }

    static Optional<ChannelRequest> parse(String message) {
        if (!SEND.matcher(message).find()) {
            return Optional.empty();
        }
        Matcher match = TARGET.matcher(message);
        if (!match.find()) {
            return Optional.empty();
        }
        String target = match.group(1) != null ? match.group(1)
                : match.group(2) != null ? match.group(2) : match.group(3);
        String text = match.group(4) == null ? "" : message.substring(match.end()).trim();
        return Optional.of(new ChannelRequest(target, text));
    }

    // Format gabungan dari Config: umum:123456,tugas:789012
    static Map<String, String> channels(String setting) {
        Map<String, String> channels = new LinkedHashMap<>();
        for (String pair : setting.split(",")) {
            String[] parts = pair.split(":", 2);
            if (parts.length == 2 && !parts[0].isBlank() && parts[1].trim().matches("\\d{15,20}")) {
                channels.put(parts[0].trim().toLowerCase(Locale.ROOT), parts[1].trim());
            }
        }
        return channels;
    }
}
