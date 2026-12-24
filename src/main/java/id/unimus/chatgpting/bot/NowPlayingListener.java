package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.lyrics.MusixmatchClient;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.RawGatewayEvent;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.utils.data.DataObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// Membaca pesan "Started playing" dari Jockie Music, lalu mengirim lirik dalam embed.
final class NowPlayingListener extends ListenerAdapter {
    private static final Logger LOG = LoggerFactory.getLogger(NowPlayingListener.class);
    private static final Pattern PLAYING = Pattern.compile("(?i)started playing\\s+([^\\n]+)");

    private final Set<String> jockieIds;
    private final MusixmatchClient musixmatch;
    private final ExecutorService worker;

    NowPlayingListener(String jockieBotIds, MusixmatchClient musixmatch, ExecutorService worker) {
        this.jockieIds = Arrays.stream(jockieBotIds.split(","))
                .map(String::trim).filter(id -> !id.isEmpty()).collect(Collectors.toSet());
        this.musixmatch = musixmatch;
        this.worker = worker;
        LOG.info("Fitur lirik: {}", jockieIds.isEmpty()
                ? "NONAKTIF (JOCKIE_BOT_IDS kosong)" : "AKTIF untuk " + jockieIds.size() + " ID Jockie");
    }

    record Song(String title, String artist) {
    }

    // Membaca data mentah (raw data) dari Discord, karena Jockie bisa memakai Components V2
    // yang belum dikenali JDA 5.2.2. Cara ini membaca teks biasa, embed, maupun komponen.
    @Override
    public void onRawGateway(RawGatewayEvent event) {
        if (!"MESSAGE_CREATE".equals(event.getType())) {
            return;
        }
        DataObject message = event.getPayload();
        String authorId = message.getObject("author").getString("id", "");
        // Hanya akun Jockie yang terdaftar, supaya pesan tiruan (fake message) tidak dianggap.
        if (message.isNull("guild_id") || !jockieIds.contains(authorId)) {
            return;
        }
        StringBuilder text = new StringBuilder();
        collectText(message.toMap(), text);
        Optional<Song> song = parse(text.toString());
        if (song.isEmpty()) {
            LOG.info("Pesan Jockie diterima, tetapi bukan format 'Started playing'.");
            return;
        }
        MessageChannel channel = event.getJDA()
                .getChannelById(MessageChannel.class, message.getString("channel_id"));
        if (channel == null) {
            LOG.warn("Channel pesan Jockie tidak ditemukan.");
            return;
        }
        LOG.info("Lagu terdeteksi: {} - {}", song.get().title(), song.get().artist());
        worker.submit(() -> sendLyrics(channel, song.get()));
    }

    // Mengumpulkan teks dari semua lapisan (nested layers) pesan.
    static void collectText(Object node, StringBuilder text) {
        if (node instanceof Map<?, ?> map) {
            map.forEach((key, value) -> {
                if (value instanceof String string
                        && ("content".equals(key) || "description".equals(key)
                        || "title".equals(key) || "name".equals(key))) {
                    text.append(string).append('\n');
                } else {
                    collectText(value, text);
                }
            });
        } else if (node instanceof List<?> list) {
            list.forEach(item -> collectText(item, text));
        }
    }

    static Optional<Song> parse(String text) {
        String clean = text.replaceAll("<a?:\\w+:\\d+>", "") // emoji
                .replaceAll("\\[((?:[^\\[\\]]|\\\\.)*)\\]\\([^)]*\\)", "$1") // [judul](link)
                .replace("**", "").replace("\\", "");
        Matcher matcher = PLAYING.matcher(clean);
        if (!matcher.find()) {
            return Optional.empty();
        }
        String line = matcher.group(1).trim();
        int by = line.lastIndexOf(" by ");
        return Optional.of(by < 0 ? new Song(line, "")
                : new Song(line.substring(0, by).trim(), line.substring(by + 4).trim()));
    }

    private void sendLyrics(MessageChannel channel, Song song) {
        try {
            MusixmatchClient.Lyrics lyrics = musixmatch.find(song.title(), song.artist());
            String header = "🎵 " + song.title() + (song.artist().isEmpty() ? "" : " — " + song.artist());
            EmbedBuilder embed = new EmbedBuilder()
                    .setColor(0x5865F2)
                    .setTitle(QuizEmbeds.shorten(header, 250))
                    .setDescription(lyrics.text().isEmpty()
                            ? "Lirik tidak tersedia di sini. Buka lewat link di bawah."
                            : QuizEmbeds.shorten(lyrics.text(), 3800))
                    .addField("Selengkapnya", "[Buka di Musixmatch](" + lyrics.url() + ")", false);
            if (!lyrics.copyright().isEmpty()) {
                embed.setFooter(QuizEmbeds.shorten(lyrics.copyright(), 500));
            }
            channel.sendMessageEmbeds(embed.build())
                    .setAllowedMentions(List.of())
                    .queue(null, exception -> LOG.warn("Gagal mengirim lirik: {}", exception.getMessage()));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            // Pesan error tidak memuat URL, supaya API key tidak tercetak.
            LOG.warn("Gagal mengambil lirik: {}", exception.getClass().getSimpleName());
        }
    }
}
