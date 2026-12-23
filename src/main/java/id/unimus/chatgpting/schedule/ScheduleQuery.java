package id.unimus.chatgpting.schedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

// Mengenali pertanyaan jadwal kuliah, mis. "jadwal kuliah saya dong" atau "jadwal kuliah hari ini".
public final class ScheduleQuery {
    private static final Pattern SCHEDULE_WORD = Pattern.compile("\\bjadwal\\b");
    private static final Pattern COLLEGE_WORD = Pattern.compile("\\bkuliah\\b");
    // Pertanyaan TENTANG fitur jadwal (siapa yang berhak, kenapa, cara pakai), bukan permintaan jadwal.
    // Pesan seperti ini diteruskan ke Gemini, yang tahu aturan fiturnya dari chatgpting-rules.txt.
    private static final Pattern ABOUT_FEATURE = Pattern.compile(
            "\\b(?:berhak|hak|akses|mengakses|diakses|izin|diizinkan|dibatasi|pemilik|rahasia|fitur|kenapa|mengapa)\\b"
                    + "|\\bsiapa\\s+(?:saja\\s+)?(?:yang\\s+)?(?:bisa|boleh|dapat|berhak)\\b"
                    + "|\\bcara\\s+(?:melihat|lihat|mengakses|memakai|pakai|menggunakan|mengecek|cek)\\b");
    private static final Pattern TODAY = Pattern.compile("\\bhari ini\\b");
    private static final Pattern TOMORROW = Pattern.compile("\\bbesok\\b");
    private static final Pattern DAY_AFTER_TOMORROW = Pattern.compile("\\blusa\\b");
    private static final Map<DayOfWeek, Pattern> DAY_PATTERNS = new EnumMap<>(DayOfWeek.class);

    static {
        DAY_PATTERNS.put(DayOfWeek.MONDAY, Pattern.compile("\\bsenin\\b"));
        DAY_PATTERNS.put(DayOfWeek.TUESDAY, Pattern.compile("\\bselasa\\b"));
        DAY_PATTERNS.put(DayOfWeek.WEDNESDAY, Pattern.compile("\\brabu\\b"));
        DAY_PATTERNS.put(DayOfWeek.THURSDAY, Pattern.compile("\\bkamis\\b"));
        DAY_PATTERNS.put(DayOfWeek.FRIDAY, Pattern.compile("\\bjum['’]?at\\b"));
        DAY_PATTERNS.put(DayOfWeek.SATURDAY, Pattern.compile("\\bsabtu\\b"));
        DAY_PATTERNS.put(DayOfWeek.SUNDAY, Pattern.compile("\\b(?:ahad|hari minggu)\\b"));
    }

    private ScheduleQuery() {
    }

    // days kosong berarti seluruh minggu.
    public record Request(Set<DayOfWeek> days) {
    }

    // Kosong bila pesan bukan permintaan jadwal kuliah. Nama hari eksplisit mengalahkan "hari ini".
    public static Optional<Request> parse(String message, LocalDate today) {
        String text = message.toLowerCase(Locale.ROOT);
        if (!SCHEDULE_WORD.matcher(text).find() || !COLLEGE_WORD.matcher(text).find()) {
            return Optional.empty();
        }
        if (ABOUT_FEATURE.matcher(text).find()) {
            return Optional.empty();
        }

        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        DAY_PATTERNS.forEach((day, pattern) -> {
            if (pattern.matcher(text).find()) {
                days.add(day);
            }
        });
        if (days.isEmpty()) {
            if (TODAY.matcher(text).find()) {
                days.add(today.getDayOfWeek());
            }
            if (TOMORROW.matcher(text).find()) {
                days.add(today.plusDays(1).getDayOfWeek());
            }
            if (DAY_AFTER_TOMORROW.matcher(text).find()) {
                days.add(today.plusDays(2).getDayOfWeek());
            }
        }
        return Optional.of(new Request(days));
    }
}