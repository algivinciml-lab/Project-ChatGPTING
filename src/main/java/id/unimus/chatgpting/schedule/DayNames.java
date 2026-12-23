package id.unimus.chatgpting.schedule;

import java.time.DayOfWeek;
import java.util.Locale;

final class DayNames {
    private static final String[] LABELS =
            {"Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu"};

    private DayNames() {
    }

    static String label(DayOfWeek day) {
        return LABELS[day.getValue() - 1];
    }

    // Menerima nama hari bahasa Indonesia, termasuk "Jum'at" dan "Ahad".
    static DayOfWeek parse(String text) {
        String name = text.trim().toLowerCase(Locale.ROOT).replace("'", "").replace("’", "");
        return switch (name) {
            case "senin" -> DayOfWeek.MONDAY;
            case "selasa" -> DayOfWeek.TUESDAY;
            case "rabu" -> DayOfWeek.WEDNESDAY;
            case "kamis" -> DayOfWeek.THURSDAY;
            case "jumat" -> DayOfWeek.FRIDAY;
            case "sabtu" -> DayOfWeek.SATURDAY;
            case "minggu", "ahad" -> DayOfWeek.SUNDAY;
            default -> throw new IllegalArgumentException("Nama hari tidak dikenal: " + text.trim());
        };
    }
}