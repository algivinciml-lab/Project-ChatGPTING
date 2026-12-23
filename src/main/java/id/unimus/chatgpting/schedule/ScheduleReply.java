package id.unimus.chatgpting.schedule;

import java.time.DayOfWeek;
import java.util.List;

// Hasil jawaban jadwal: kumpulan hari berisi kuliah, atau satu kalimat pemberitahuan.
public record ScheduleReply(String notice, List<Day> days) {

    public record Day(DayOfWeek day, String label, List<ScheduleEntry> entries) {
    }

    static ScheduleReply notice(String message) {
        return new ScheduleReply(message, List.of());
    }

    static ScheduleReply ofDays(List<Day> days) {
        return new ScheduleReply("", List.copyOf(days));
    }

    public boolean hasDays() {
        return !days.isEmpty();
    }
}