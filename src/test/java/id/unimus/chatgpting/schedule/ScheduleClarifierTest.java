package id.unimus.chatgpting.schedule;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduleClarifierTest {
    private final ScheduleClarifier clarifier = new ScheduleClarifier();

    @Test
    void asksWhenScheduleTypeIsMissing() {
        assertNotNull(clarifier.check(1L, "jadwal hari ini").question());
        assertNotNull(clarifier.check(2L, "Jadwalku besok dong?").question());
    }

    @Test
    void leavesSpecificQuestionsAlone() {
        assertNull(clarifier.check(1L, "jadwal kuliah hari ini").question());
        assertNull(clarifier.check(1L, "jadwal liga inggris hari ini").question());
        assertNull(clarifier.check(1L, "halo").question());
    }

    @Test
    void shortAnswerCompletesTheFirstQuestion() {
        clarifier.check(1L, "jadwalku besok");

        String prompt = clarifier.check(1L, "kuliah").prompt();

        assertEquals("jadwal besok kuliah", prompt);
        assertTrue(ScheduleQuery.parse(prompt, LocalDate.of(2026, 12, 14)).isPresent());
        // Hanya berlaku sekali.
        assertEquals("kuliah", clarifier.check(1L, "kuliah").prompt());
    }
}
