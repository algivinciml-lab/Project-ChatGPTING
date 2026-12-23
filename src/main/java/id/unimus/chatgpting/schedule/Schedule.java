package id.unimus.chatgpting.schedule;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

// Jadwal kuliah yang dibaca dari file teks: hari | jam | mata kuliah | jenis | ruang | dosen.
public final class Schedule {
    private static final int COLUMNS = 6;

    private final List<ScheduleEntry> entries;

    private Schedule(List<ScheduleEntry> entries) {
        this.entries = List.copyOf(entries);
    }

    // File yang belum ada dianggap jadwal kosong. Format salah melempar IllegalArgumentException.
    public static Schedule load(Path path) throws IOException {
        if (!Files.isRegularFile(path)) {
            return new Schedule(List.of());
        }
        return parse(Files.readAllLines(path, StandardCharsets.UTF_8));
    }

    public static Schedule parse(List<String> lines) {
        List<ScheduleEntry> entries = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).replace("﻿", "").trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] fields = line.split("\\|", -1);
            if (fields.length != COLUMNS) {
                throw new IllegalArgumentException("Baris " + (i + 1)
                        + ": harus ada " + COLUMNS + " kolom dipisah tanda |.");
            }
            DayOfWeek day;
            try {
                day = DayNames.parse(fields[0]);
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("Baris " + (i + 1) + ": " + exception.getMessage());
            }
            String course = fields[2].trim();
            if (course.isEmpty()) {
                throw new IllegalArgumentException("Baris " + (i + 1) + ": mata kuliah kosong.");
            }
            entries.add(new ScheduleEntry(day, fields[1].trim(), course,
                    fields[3].trim(), fields[4].trim(), fields[5].trim()));
        }
        return new Schedule(entries);
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    // Kuliah pada satu hari, urutan sama dengan urutan di file.
    public List<ScheduleEntry> forDay(DayOfWeek day) {
        return entries.stream().filter(entry -> entry.day() == day).toList();
    }

    // Hari yang punya kuliah, berurutan Senin sampai Minggu.
    public Set<DayOfWeek> days() {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (ScheduleEntry entry : entries) {
            days.add(entry.day());
        }
        return days;
    }
}