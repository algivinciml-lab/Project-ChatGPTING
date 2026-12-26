package id.unimus.chatgpting.schedule;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// Bertanya balik bila pengguna menanyakan "jadwal" tanpa menyebut jadwal apa.
public final class ScheduleClarifier {
    private static final Duration WAIT = Duration.ofMinutes(2);
    private static final int MAX_REPLY_WORDS = 4;
    private static final Set<String> SCHEDULE_WORDS = Set.of("jadwal", "jadwalku", "jadwalnya");
    // Kata yang tidak menjelaskan jenis jadwal. Ada kata lain (liga, salat, film) berarti sudah spesifik.
    private static final Set<String> FILLER_WORDS = Set.of(
            "hari", "ini", "besok", "lusa", "senin", "selasa", "rabu", "kamis", "jumat", "sabtu",
            "minggu", "ahad", "depan", "sekarang", "saya", "aku", "ku", "gue", "gw", "apa", "ada",
            "aja", "saja", "gimana", "bagaimana", "cek", "lihat", "liat", "minta", "tolong", "kasih",
            "tau", "tahu", "dong", "donk", "nih", "ya", "yah", "deh", "kak", "bro", "min", "buat", "untuk");

    // question terisi: kirim pertanyaan itu. Kalau null: proses prompt seperti biasa.
    public record Result(String question, String prompt) {
    }

    private record Pending(String original, Instant at) {
    }

    private final Map<Long, Pending> pending = new ConcurrentHashMap<>();
    private final Clock clock;

    public ScheduleClarifier() {
        this(Clock.systemUTC());
    }

    ScheduleClarifier(Clock clock) {
        this.clock = clock;
    }

    public Result check(long userId, String message) {
        Instant now = clock.instant();
        Pending previous = pending.remove(userId);
        List<String> words = words(message);

        if (isVague(words)) {
            pending.put(userId, new Pending(String.join(" ", words), now));
            return new Result("Jadwal yang mana nih? Jadwal kuliah, atau jadwal lain seperti "
                    + "pertandingan, salat, atau acara tertentu? Balas pakai `!chat`, "
                    + "misalnya `!chat kuliah`.", message);
        }
        // Jawaban singkat atas pertanyaan balik digabung dengan pertanyaan awalnya.
        if (previous != null && !words.isEmpty() && words.size() <= MAX_REPLY_WORDS
                && Duration.between(previous.at(), now).compareTo(WAIT) <= 0) {
            String original = previous.original().replaceAll("\\bjadwal(?:ku|nya)\\b", "jadwal");
            return new Result(null, original + " " + message);
        }
        return new Result(null, message);
    }

    private static boolean isVague(List<String> words) {
        return words.stream().anyMatch(SCHEDULE_WORDS::contains)
                && words.stream().allMatch(word -> SCHEDULE_WORDS.contains(word) || FILLER_WORDS.contains(word));
    }

    private static List<String> words(String message) {
        String clean = message.toLowerCase(Locale.ROOT)
                .replaceAll("['’]", "")
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim();
        return clean.isEmpty() ? List.of() : Arrays.asList(clean.split(" "));
    }
}
