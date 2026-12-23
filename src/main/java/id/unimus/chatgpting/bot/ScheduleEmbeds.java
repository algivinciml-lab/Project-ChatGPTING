package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.schedule.ScheduleEntry;
import id.unimus.chatgpting.schedule.ScheduleReply;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;

import java.util.ArrayList;
import java.util.List;

// Mengubah jadwal menjadi satu kartu (embed) per hari, tiap kuliah berupa satu baris rapi.
final class ScheduleEmbeds {
    // Warna per hari, urut Senin sampai Minggu.
    private static final int[] DAY_COLORS =
            {0x5865F2, 0x57F287, 0xFEE75C, 0xEB459E, 0xED4245, 0xF47B67, 0x9B59B6};
    private static final int FIELD_VALUE_LIMIT = 1024;

    private ScheduleEmbeds() {
    }

    static List<MessageEmbed> build(ScheduleReply reply) {
        List<MessageEmbed> embeds = new ArrayList<>();
        for (ScheduleReply.Day day : reply.days()) {
            EmbedBuilder embed = new EmbedBuilder()
                    .setColor(DAY_COLORS[day.day().getValue() - 1])
                    .setTitle("📅 " + day.label());
            if (day.entries().isEmpty()) {
                embed.setDescription("Tidak ada jadwal kuliah.");
            }
            for (ScheduleEntry entry : day.entries()) {
                embed.addField(fieldName(entry), fieldValue(entry), false);
            }
            if (!day.entries().isEmpty()) {
                embed.setFooter(day.entries().size() + " mata kuliah");
            }
            embeds.add(embed.build());
        }
        return embeds;
    }

    private static String fieldName(ScheduleEntry entry) {
        String icon = "Praktik".equalsIgnoreCase(entry.type()) ? "🧪" : "📘";
        String name = icon + " " + entry.time().replace("-", " – ");
        return entry.type().isEmpty() ? name : name + " · " + entry.type();
    }

    private static String fieldValue(ScheduleEntry entry) {
        StringBuilder value = new StringBuilder("**" + entry.course() + "**");
        if (!entry.room().isEmpty()) {
            value.append("\n📍 ").append(entry.room());
        }
        if (!entry.lecturer().isEmpty()) {
            value.append("\n👤 ").append(entry.lecturer());
        }
        String text = value.toString();
        return text.length() <= FIELD_VALUE_LIMIT ? text : text.substring(0, FIELD_VALUE_LIMIT - 3) + "...";
    }
}