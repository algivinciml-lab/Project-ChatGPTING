package id.unimus.chatgpting.schedule;

import java.time.DayOfWeek;

public record ScheduleEntry(
        DayOfWeek day,
        String time,
        String course,
        String type,
        String room,
        String lecturer) {
}