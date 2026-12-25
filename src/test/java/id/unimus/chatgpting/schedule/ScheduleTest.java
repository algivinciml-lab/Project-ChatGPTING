package id.unimus.chatgpting.schedule;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduleTest {
    // 2026-12-14 adalah hari Senin.
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 14);
    private static final String SAMPLE = """
            # komentar
            Senin | 08.40-10.20 | Organisasi dan Arsitektur Komputer | Teori | Lab IoT | Pak A
            Senin | 13.00-15.30 | Logika Matematika | Teori | B.408 | Bu B
            Selasa | 07.50-09.30 | Pengenalan Pemrograman | Praktik | | Bu C
            """;

    @TempDir
    Path temporaryDirectory;

    @Test
    void generalQuestionMeansWholeWeek() {
        ScheduleQuery.Request request =
                ScheduleQuery.parse("Jadwal kuliah saya dong", MONDAY).orElseThrow();

        assertTrue(request.days().isEmpty());
    }

    @Test
    void todayUsesCurrentDay() {
        ScheduleQuery.Request request =
                ScheduleQuery.parse("jadwal kuliah hari ini", MONDAY).orElseThrow();

        assertEquals(Set.of(DayOfWeek.MONDAY), request.days());
    }

    @Test
    void explicitDayOverridesToday() {
        ScheduleQuery.Request request =
                ScheduleQuery.parse("jadwal kuliah hari ini(senin)", MONDAY.plusDays(1)).orElseThrow();

        assertEquals(Set.of(DayOfWeek.MONDAY), request.days());
    }

    @Test
    void tomorrowAndNamedDays() {
        assertEquals(Set.of(DayOfWeek.TUESDAY),
                ScheduleQuery.parse("jadwal kuliah besok", MONDAY).orElseThrow().days());
        assertEquals(Set.of(DayOfWeek.FRIDAY),
                ScheduleQuery.parse("Jadwal kuliah hari Jum'at?", MONDAY).orElseThrow().days());
    }

    @Test
    void unrelatedMessagesAreIgnored() {
        assertTrue(ScheduleQuery.parse("apa itu fotosintesis?", MONDAY).isEmpty());
        assertTrue(ScheduleQuery.parse("jadwal sholat hari ini", MONDAY).isEmpty());
    }

    @Test
    void aboutFeatureQuestionsAreNotScheduleRequests() {
        assertTrue(ScheduleQuery.parse("apakah ada identitas yang berhak lihat jadwal kuliah?", MONDAY).isEmpty());
        assertTrue(ScheduleQuery.parse("siapa yang berhak mengakses jadwal kuliah?", MONDAY).isEmpty());
        assertTrue(ScheduleQuery.parse("siapa saja yang bisa melihat jadwal kuliah", MONDAY).isEmpty());
        assertTrue(ScheduleQuery.parse("kenapa jadwal kuliah tidak muncul untuk saya?", MONDAY).isEmpty());
        assertTrue(ScheduleQuery.parse("bagaimana cara melihat jadwal kuliah?", MONDAY).isEmpty());
        assertTrue(ScheduleQuery.parse("fitur jadwal kuliah itu apa?", MONDAY).isEmpty());
    }

    @Test
    void normalRequestsStillWork() {
        assertTrue(ScheduleQuery.parse("tolong kasih jadwal kuliah besok", MONDAY).isPresent());
        assertEquals(Set.of(DayOfWeek.MONDAY),
                ScheduleQuery.parse("siapa dosen di jadwal kuliah senin?", MONDAY).orElseThrow().days());
    }

    @Test
    void parsesFileAndRejectsBadLines() {
        Schedule schedule = Schedule.parse(SAMPLE.lines().toList());

        assertEquals(2, schedule.forDay(DayOfWeek.MONDAY).size());
        assertEquals(Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY), schedule.days());
        assertThrows(IllegalArgumentException.class, () -> Schedule.parse(List.of("Senin | 08.00 | X")));
        assertThrows(IllegalArgumentException.class,
                () -> Schedule.parse(List.of("Hari | 08.00 | X | Teori | R | D")));
    }

    @Test
    void buildsSingleDay() {
        Schedule schedule = Schedule.parse(SAMPLE.lines().toList());

        ScheduleReply reply = ScheduleService.build(schedule, Set.of(DayOfWeek.MONDAY));

        assertTrue(reply.hasDays());
        assertEquals(1, reply.days().size());
        assertEquals("Senin", reply.days().get(0).label());
        assertEquals(2, reply.days().get(0).entries().size());
        assertEquals("Organisasi dan Arsitektur Komputer", reply.days().get(0).entries().get(0).course());
    }

    @Test
    void buildsWholeWeekOnlyWithClasses() {
        Schedule schedule = Schedule.parse(SAMPLE.lines().toList());

        ScheduleReply reply = ScheduleService.build(schedule, Set.of());

        assertEquals(List.of("Senin", "Selasa"), reply.days().stream().map(ScheduleReply.Day::label).toList());
    }

    @Test
    void reportsFreeDay() {
        Schedule schedule = Schedule.parse(SAMPLE.lines().toList());

        ScheduleReply reply = ScheduleService.build(schedule, Set.of(DayOfWeek.WEDNESDAY));

        assertFalse(reply.hasDays());
        assertEquals("Tidak ada jadwal kuliah pada hari Rabu.", reply.notice());
    }

    @Test
    void serviceAnswersFromFileAndRestrictsToOwner() throws Exception {
        Path file = temporaryDirectory.resolve("jadwal.txt");
        Files.writeString(file, SAMPLE);
        Clock clock = Clock.fixed(Instant.parse("2026-12-14T03:00:00Z"), ZoneId.of("UTC"));

        ScheduleService open = new ScheduleService(file, "1", clock);
        assertEquals("Senin", open.answer("jadwal kuliah hari ini", 1L).orElseThrow().days().get(0).label());
        assertEquals(Optional.empty(), open.answer("halo", 1L));
        assertEquals(Optional.empty(), open.answer("siapa yang berhak mengakses jadwal kuliah?", 1L));

        ScheduleService unset = new ScheduleService(file, "", clock);
        assertFalse(unset.answer("jadwal kuliah", 1L).orElseThrow().hasDays());

        ScheduleService restricted = new ScheduleService(file, "42", clock);
        ScheduleReply denied = restricted.answer("jadwal kuliah", 1L).orElseThrow();
        assertFalse(denied.hasDays());
        assertEquals("Jadwal kuliah ini bersifat pribadi.", denied.notice());
        assertEquals(2, restricted.answer("jadwal kuliah", 42L).orElseThrow().days().size());
    }

    @Test
    void missingFileMeansNotFilledYet() throws Exception {
        ScheduleService service = new ScheduleService(temporaryDirectory.resolve("tidak-ada.txt"), "1");

        assertEquals("Jadwal kuliah belum diisi.", service.answer("jadwal kuliah", 1L).orElseThrow().notice());
    }
}
