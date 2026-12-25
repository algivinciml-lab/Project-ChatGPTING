package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.lyrics.LrclibClient;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.RawGatewayEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.utils.data.DataObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Memantau pesan pengumuman lagu dari Jockie Music.
 * ChatGPTING hanya membaca pesan Jockie; tidak mengontrol playback atau masuk voice channel.
 */
final class NowPlayingListener extends ListenerAdapter {
    private static final Logger LOG = LoggerFactory.getLogger(NowPlayingListener.class);
    private static final Pattern PLAYING = Pattern.compile("(?i)started playing\\s+([^\\n]+)");
    private static final int EMBED_COLOR = 0x5865F2;
    private static final int LYRICS_LIMIT = 3800;
    // Pengumuman lagu yang sama dalam jeda ini dianggap duplikat.
    private static final long DUPLICATE_WINDOW_MILLIS = Duration.ofMinutes(2).toMillis();

    private final Set<String> jockieIds;
    private final LrclibClient lrclib;
    private final ExecutorService worker;

    // Lagu terakhir per channel, beserta waktu terdeteksinya.
    private final Map<String, Detection> lastTrackByChannel = new ConcurrentHashMap<>();

    NowPlayingListener(String jockieBotIds, LrclibClient lrclib, ExecutorService worker) {
        this.jockieIds = Arrays.stream((jockieBotIds == null ? "" : jockieBotIds).split(","))
                .map(String::trim)
                .filter(id -> !id.isEmpty())
                .collect(Collectors.toSet());
        this.lrclib = lrclib;
        this.worker = worker;

        LOG.info("Fitur lirik LRCLIB: {}", jockieIds.isEmpty()
                ? "NONAKTIF (JOCKIE_BOT_IDS kosong)"
                : "AKTIF untuk " + jockieIds.size() + " ID Jockie");
    }

    record Song(String title, String artist) {
    }

    private record Detection(String trackKey, long atMillis) {
    }

    static boolean isDuplicate(String previousKey, long previousMillis, String key, long nowMillis) {
        return key.equals(previousKey) && nowMillis - previousMillis < DUPLICATE_WINDOW_MILLIS;
    }

    @Override
    public void onRawGateway(RawGatewayEvent event) {
        if (!"MESSAGE_CREATE".equals(event.getType())) {
            return;
        }

        DataObject message = event.getPayload();
        String authorId = message.getObject("author").getString("id", "");

        // Hanya pesan dari ID Jockie yang telah dikonfigurasi.
        if (message.isNull("guild_id") || !jockieIds.contains(authorId)) {
            return;
        }

        StringBuilder text = new StringBuilder();
        collectText(message.toMap(), text);

        Optional<Song> parsedSong = parse(text.toString());
        if (parsedSong.isEmpty()) {
            return;
        }

        String guildId = message.getString("guild_id");
        String channelId = message.getString("channel_id");
        MessageChannel channel = event.getJDA().getChannelById(MessageChannel.class, channelId);

        if (channel == null) {
            LOG.warn("Channel pesan Jockie tidak ditemukan.");
            return;
        }

        Song song = parsedSong.get();
        String channelKey = guildId + ":" + channelId;
        String trackKey = normalize(song.title()) + "|" + normalize(song.artist());

        Detection detection = new Detection(trackKey, System.currentTimeMillis());
        Detection previous = lastTrackByChannel.get(channelKey);
        if (previous != null && isDuplicate(previous.trackKey(), previous.atMillis(),
                trackKey, detection.atMillis())) {
            LOG.debug("Pengumuman ganda; Embed duplikat diabaikan: {}", song.title());
            return;
        }

        LOG.info("Lagu baru terdeteksi dari Jockie: {} - {}",
                song.title(), song.artist().isBlank() ? "Artis tidak diketahui" : song.artist());

        lastTrackByChannel.put(channelKey, detection);
        worker.submit(() -> sendLyrics(channel, song, channelKey, detection));
    }

    /**
     * Mengumpulkan teks dari semua lapisan payload Discord, termasuk embed dan komponen.
     */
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
        String clean = text.replaceAll("<a?:\\w+:\\d+>", "")
                .replaceAll("\\[((?:[^\\[\\]]|\\\\.)*)\\]\\([^)]*\\)", "$1")
                .replace("**", "")
                .replace("\\", "");

        Matcher matcher = PLAYING.matcher(clean);
        if (!matcher.find()) {
            return Optional.empty();
        }

        String line = matcher.group(1).trim();
        int by = line.lastIndexOf(" by ");

        return Optional.of(by < 0
                ? new Song(line, "")
                : new Song(line.substring(0, by).trim(), line.substring(by + 4).trim()));
    }

    private void sendLyrics(MessageChannel channel, Song song, String channelKey, Detection detection) {
        try {
            Optional<LrclibClient.Lyrics> result = lrclib.find(song.title(), song.artist());

            // Abaikan hasil lagu lama jika Jockie sudah mengumumkan lagu berikutnya.
            if (lastTrackByChannel.get(channelKey) != detection) {
                return;
            }

            MessageEmbed embed = buildEmbed(song, result);
            channel.sendMessageEmbeds(embed)
                    .setAllowedMentions(List.of())
                    .queue(
                            ignored -> LOG.info("Embed lirik LRCLIB dikirim untuk: {}", song.title()),
                            exception -> {
                                lastTrackByChannel.remove(channelKey, detection);
                                LOG.warn("Gagal mengirim Embed lirik: {}", exception.getMessage());
                            }
                    );
        } catch (InterruptedException exception) {
            lastTrackByChannel.remove(channelKey, detection);
            Thread.currentThread().interrupt();
            LOG.warn("Pencarian lirik LRCLIB terhenti.");
        } catch (Exception exception) {
            lastTrackByChannel.remove(channelKey, detection);
            // Hindari mencetak URL atau detail request yang berpotensi sensitif.
            LOG.warn("Gagal mengambil lirik LRCLIB: {}", exception.getClass().getSimpleName());
        }
    }

    private static MessageEmbed buildEmbed(Song song, Optional<LrclibClient.Lyrics> result) {
        String header = "🎵 " + song.title()
                + (song.artist().isBlank() ? "" : " — " + song.artist());

        EmbedBuilder embed = new EmbedBuilder()
                .setColor(EMBED_COLOR)
                .setTitle(QuizEmbeds.shorten(header, 250));

        if (result.isEmpty()) {
            embed.setDescription("Lirik lagu ini belum ditemukan di LRCLIB.");
            embed.setFooter("Sumber lirik: LRCLIB");
            return embed.build();
        }

        LrclibClient.Lyrics lyrics = result.get();

        if (lyrics.instrumental() && lyrics.text().isBlank()) {
            embed.setDescription("Lagu ini terdeteksi sebagai instrumental. Tidak ada lirik untuk ditampilkan.");
        } else if (lyrics.text().isBlank()) {
            embed.setDescription("Data lagu ditemukan, tetapi liriknya belum tersedia di LRCLIB.");
        } else {
            embed.setDescription(LyricFormatter.format(lyrics.text(), LYRICS_LIMIT));
        }

        if (!lyrics.albumName().isBlank()) {
            embed.addField("Album", QuizEmbeds.shorten(lyrics.albumName(), 250), true);
        }

        embed.addField("Sumber", "[LRCLIB](https://lrclib.net)", true);
        embed.setFooter("✨ = bagian yang berulang · Sumber lirik: LRCLIB");

        return embed.build();
    }

    private static String normalize(String value) {
        return value == null
                ? ""
                : value.toLowerCase().replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
}
