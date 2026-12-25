package id.unimus.chatgpting.bot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// Mengubah lirik mentah LRCLIB menjadi teks embed: tanpa waktu, dibagi per bait,
// baris yang berulang (biasanya reff) ditonjolkan.
final class LyricFormatter {
    private static final Pattern TIMESTAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:]\\d{1,3})?]");
    // Tag info LRC seperti [ar:Nama] atau [offset:+100].
    private static final Pattern META_TAG = Pattern.compile("(?i)^\\[(?:ar|ti|al|by|au|length|offset|re|ve):.*]$");
    private static final Pattern MARKDOWN = Pattern.compile("([\\\\*_~`|>#\\[\\]-])");
    private static final int LINES_PER_STANZA = 4;
    private static final String VERSE_ICON = "🎙️";
    private static final String CHORUS_ICON = "✨";
    private static final String CUT_NOTE = "*… lirik dipotong*";

    private LyricFormatter() {
    }

    static String format(String raw, int limit) {
        List<List<String>> stanzas = stanzas(raw);
        Map<String, Long> counts = stanzas.stream()
                .flatMap(List::stream)
                .collect(Collectors.groupingBy(LyricFormatter::key, Collectors.counting()));
        Function<String, Boolean> repeated = line -> counts.get(key(line)) > 1;

        StringBuilder result = new StringBuilder();
        for (List<String> stanza : stanzas) {
            long repeatedLines = stanza.stream().filter(repeated::apply).count();
            boolean chorus = repeatedLines * 2 > stanza.size();

            StringBuilder block = new StringBuilder(chorus ? CHORUS_ICON : VERSE_ICON);
            for (String line : stanza) {
                String safe = MARKDOWN.matcher(line).replaceAll("\\\\$1");
                String style = chorus ? "***" : "*";
                block.append('\n').append(style).append(safe).append(style);
            }

            int separator = result.isEmpty() ? 0 : 2;
            // Dipotong per bait, supaya format Markdown tidak rusak di tengah baris.
            if (result.length() + separator + block.length() > limit - CUT_NOTE.length() - 2) {
                result.append(result.isEmpty() ? "" : "\n\n").append(CUT_NOTE);
                break;
            }
            if (separator > 0) {
                result.append("\n\n");
            }
            result.append(block);
        }
        return result.toString();
    }

    // Baris kosong (atau baris yang hanya berisi waktu) menandai bait baru.
    private static List<List<String>> stanzas(String raw) {
        List<List<String>> stanzas = new ArrayList<>();
        List<String> current = new ArrayList<>();
        for (String source : raw.split("\\R")) {
            if (META_TAG.matcher(source.trim()).matches()) {
                continue;
            }
            Matcher matcher = TIMESTAMP.matcher(source);
            String line = matcher.replaceAll("").trim();
            if (!line.isEmpty()) {
                current.add(line);
            }
            if (line.isEmpty() || current.size() == LINES_PER_STANZA) {
                if (!current.isEmpty()) {
                    stanzas.add(current);
                    current = new ArrayList<>();
                }
            }
        }
        if (!current.isEmpty()) {
            stanzas.add(current);
        }
        return stanzas;
    }

    private static String key(String line) {
        return line.toLowerCase().replaceAll("[^\\p{L}\\p{N}]+", "");
    }
}
