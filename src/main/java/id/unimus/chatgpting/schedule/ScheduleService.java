package id.unimus.chatgpting.schedule;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

// Menjawab pertanyaan jadwal kuliah langsung dari file, tanpa lewat Gemini.
public final class ScheduleService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Jakarta");

    private final Path path;
    private final String ownerId;
    private final Clock clock;

    // Jadwal bersifat pribadi: hanya ownerId yang boleh melihat. ownerId kosong berarti ditolak semua.
    public ScheduleService(Path path, String ownerId) {
        this(path, ownerId, Clock.system(ZONE));
    }

    ScheduleService(Path path, String ownerId, Clock clock) {
        this.path = path;
        this.ownerId = ownerId == null ? "" : ownerId.trim();
        this.clock = clock;
    }

    // Kosong bila pesan bukan pertanyaan jadwal, supaya diteruskan ke Gemini.
    // Melempar IOException / IllegalArgumentException bila file jadwal tidak bisa dibaca.
    public Optional<ScheduleReply> answer(String message, long userId) throws IOException {
        Optional<ScheduleQuery.Request> request =
                ScheduleQuery.parse(message, LocalDate.now(clock.withZone(ZONE)));
        if (request.isEmpty()) {
            return Optional.empty();
        }
        if (ownerId.isEmpty()) {
            return Optional.of(ScheduleReply.notice(
                    "Fitur jadwal belum aktif. Pemilik bot perlu mengisi JADWAL_OWNER_ID."));
        }
        if (!ownerId.equals(Long.toString(userId))) {
            return Optional.of(ScheduleReply.notice("Jadwal kuliah ini bersifat pribadi."));
        }
        return Optional.of(build(Schedule.load(path), request.get().days()));
    }

    // requested kosong berarti seluruh minggu (hanya hari yang punya kuliah).
    static ScheduleReply build(Schedule schedule, Set<DayOfWeek> requested) {
        if (requested.isEmpty() && schedule.isEmpty()) {
            return ScheduleReply.notice("Jadwal kuliah belum diisi.");
        }
        Set<DayOfWeek> days = new TreeSet<>(requested.isEmpty() ? schedule.days() : requested);
        if (days.size() == 1 && schedule.forDay(days.iterator().next()).isEmpty()) {
            return ScheduleReply.notice("Tidak ada jadwal kuliah pada hari "
                    + DayNames.label(days.iterator().next()) + ".");
        }

        List<ScheduleReply.Day> result = new ArrayList<>();
        for (DayOfWeek day : days) {
            result.add(new ScheduleReply.Day(day, DayNames.label(day), schedule.forDay(day)));
        }
        return ScheduleReply.ofDays(result);
    }
}
