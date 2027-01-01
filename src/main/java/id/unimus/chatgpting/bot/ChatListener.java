package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.gemini.ChatService;
import id.unimus.chatgpting.gemini.ImageData;
import id.unimus.chatgpting.gemini.MaterialReader;
import net.dv8tion.jda.api.entities.Message;
import id.unimus.chatgpting.schedule.ScheduleClarifier;
import id.unimus.chatgpting.schedule.ScheduleReply;
import id.unimus.chatgpting.schedule.ScheduleService;
import id.unimus.chatgpting.storage.UserStore;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.regex.Pattern;

// Menangani chat berawalan "!chat <pesan>" di channel server.
// Pertanyaan jadwal kuliah dijawab dari file jadwal; selebihnya diteruskan ke Gemini.
final class ChatListener extends ListenerAdapter {
    private static final Logger LOG = LoggerFactory.getLogger(ChatListener.class);
    private static final String PREFIX = "!chat";
    private static final int MAX_INPUT_LENGTH = 1500;
    private static final int MAX_IMAGE_BYTES = 7 * 1024 * 1024;
    private static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/webp");
    // Frasa penanda konteks dari program; dibuang dari tulisan pengguna agar tidak bisa dipalsukan.
    private static final Pattern CONTEXT_MARKER = Pattern.compile("(?i)konteks\\s+program");

    private final UserStore users;
    private final ChatService chatService;
    private final ScheduleService scheduleService;
    private final ExecutorService worker;
    private final String ownerId;
    private final Summarizer summarizer;
    // Permintaan kirim terakhir dari pemilik, untuk "coba kirim lagi".
    private volatile PendingSend lastSend;
    private final Map<String, String> channels;
    private final ScheduleClarifier clarifier = new ScheduleClarifier();

    ChatListener(UserStore users, ChatService chatService, ScheduleService scheduleService,
                 ExecutorService worker, String ownerId,
                 Summarizer summarizer, String serverChannels) {
        this.summarizer = summarizer;
        this.channels = ChannelRequest.channels(serverChannels);
        this.users = users;
        this.chatService = chatService;
        this.scheduleService = scheduleService;
        this.worker = worker;
        this.ownerId = ownerId == null ? "" : ownerId.trim();
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (!event.isFromGuild() || event.getAuthor().isBot()) {
            return;
        }
        String prompt = extractPrompt(event.getMessage().getContentRaw());
        if (prompt == null) {
            return;
        }

        MessageChannel channel = event.getChannel();
        Message.Attachment image = event.getMessage().getAttachments().stream()
                .filter(Message.Attachment::isImage)
                .findFirst().orElse(null);
        if (image != null) {
            if (!IMAGE_TYPES.contains(String.valueOf(image.getContentType())) || image.getSize() > MAX_IMAGE_BYTES) {
                DiscordText.send(channel, "Gambar harus PNG, JPG, atau WEBP dan maksimal 7 MB.");
                return;
            }
            if (prompt.isBlank()) {
                prompt = "Jelaskan gambar ini.";
            }
        }
        if (prompt.isBlank()) {
            DiscordText.send(channel, "Gunakan `!chat <pesan>` untuk memulai percakapan.");
            return;
        }
        if (prompt.length() > MAX_INPUT_LENGTH) {
            DiscordText.send(channel, "Pesan terlalu panjang. Batas `!chat` adalah "
                    + MAX_INPUT_LENGTH + " karakter.");
            return;
        }

        long userId = event.getAuthor().getIdLong();
        try {
            if (!users.isVerified(userId)) {
                DiscordText.send(channel, "Verifikasi dahulu dengan `/verifikasi`.");
                return;
            }
        } catch (SQLException exception) {
            LOG.error("Gagal memeriksa verifikasi chat", exception);
            DiscordText.send(channel, "Chat belum dapat diproses karena database bermasalah.");
            return;
        }

        String conversationId = event.getGuild().getId() + ":" + channel.getId() + ":" + userId;
        String finalPrompt = prompt;
        Optional<ChannelRequest> request = ChannelRequest.parse(prompt);
        if (request.isPresent()) {
            if (!isOwner(userId)) {
                DiscordText.send(channel, "Maaf, mengirim pesan ke channel lain hanya untuk pemilik bot.");
                return;
            }
            Message.Attachment file = event.getMessage().getAttachments().stream()
                    .filter(attachment -> MaterialReader.isSupported(attachment.getFileName()))
                    .findFirst().orElse(null);
            lastSend = new PendingSend(request.get(), finalPrompt, file);
        }
        PendingSend pending = lastSend;
        if (pending != null && isOwner(userId)
                && (request.isPresent() || ChannelRequest.isRetry(finalPrompt))) {
            worker.submit(() -> sendToChannel(event, pending.request(), pending.prompt(), pending.file()));
            return;
        }
        worker.submit(() -> respond(channel, conversationId, userId, finalPrompt, image));
    }

    // Khusus pemilik: mengirim rangkuman atau pesan ke channel yang terdaftar di .env.
    private void sendToChannel(MessageReceivedEvent event, ChannelRequest request, String prompt,
                               Message.Attachment file) {
        MessageChannel here = event.getChannel();
        String name = request.target().toLowerCase(Locale.ROOT);
        String id = channels.containsValue(name) ? name : channels.get(name);
        GuildMessageChannel target = id == null ? null
                : event.getGuild().getChannelById(GuildMessageChannel.class, id);
        if (target == null) {
            DiscordText.send(here, "Bos Algi, channel itu belum terdaftar atau tidak ada di server ini. "
                    + "Yang terdaftar: " + (channels.isEmpty() ? "(kosong, isi baris CHANNEL_... di .env)"
                    : String.join(", ", channels.keySet())));
            return;
        }
        if (!target.canTalk()) {
            DiscordText.send(here, "Bos Algi, aku belum punya izin mengirim pesan di " + target.getAsMention() + ".");
            return;
        }
        try {
            long userId = event.getAuthor().getIdLong();
            String text;
            if (file != null) {
                text = summarizer.summarize(userId, file);
            } else if (!request.text().isEmpty()) {
                text = request.text();
            } else if (prompt.toLowerCase(Locale.ROOT).contains("rangkum")) {
                text = summarizer.last(userId);
                if (text == null) {
                    DiscordText.send(here, "Bos Algi, belum ada rangkuman. Lampirkan filenya, atau pakai /rangkum dulu.");
                    return;
                }
            } else {
                text = summarizer.compose(prompt);
            }
            DiscordText.send(target, text);
            DiscordText.send(here, "Siap Bos Algi, sudah aku kirim ke " + target.getAsMention() + ".");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            LOG.error("Gagal mengirim ke channel", exception);
            DiscordText.send(here, "Bos Algi, pesannya gagal diproses. Coba lagi ya.");
        }
    }

    private record PendingSend(ChannelRequest request, String prompt, Message.Attachment file) {
    }

    private void respond(MessageChannel channel, String conversationId, long userId, String prompt,
                         Message.Attachment image) {
        if (image == null) {
            ScheduleClarifier.Result checked = clarifier.check(userId, prompt);
            if (checked.question() != null) {
                DiscordText.send(channel, checked.question());
                return;
            }
            prompt = checked.prompt();
        }

        Optional<ScheduleReply> schedule;
        try {
            // Pertanyaan dengan gambar langsung ke Gemini, bukan ke jadwal.
            schedule = image != null ? Optional.empty() : scheduleService.answer(prompt, userId);
        } catch (IOException | IllegalArgumentException exception) {
            LOG.error("Gagal membaca jadwal kuliah", exception);
            DiscordText.send(channel, "Jadwal kuliah tidak dapat dibaca. Periksa file jadwal.");
            return;
        }
        if (schedule.isPresent()) {
            sendSchedule(channel, schedule.get());
            return;
        }

        channel.sendTyping().queue(null, exception -> LOG.debug("Gagal mengirim status mengetik", exception));
        try {
            String message = withSenderContext(prompt, isOwner(userId));
            DiscordText.send(channel, chatService.reply(conversationId, message, download(image)));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            LOG.warn("Chat Gemini terhenti", exception);
            DiscordText.send(channel, "Chat gagal diproses. Silakan coba lagi.");
        } catch (Exception exception) {
            LOG.error("Gagal meminta respons chat Gemini", exception);
            DiscordText.send(channel, "Chat gagal diproses. Silakan coba lagi nanti.");
        }
    }

    // Mengunduh (download) gambar dari Discord; null jika tidak ada gambar.
    private static ImageData download(Message.Attachment image) throws Exception {
        if (image == null) {
            return null;
        }
        try (InputStream stream = image.getProxy().download().get(20, TimeUnit.SECONDS)) {
            return new ImageData(image.getContentType(), stream.readAllBytes());
        }
    }

    // Pemilik ditentukan program lewat ID Discord; ownerId kosong berarti tidak ada pemilik.
    private boolean isOwner(long userId) {
        return !ownerId.isEmpty() && ownerId.equals(Long.toString(userId));
    }

    // Menambahkan satu baris konteks dari program di awal pesan, supaya Gemini tahu status pengirim.
    // Frasa penanda di tulisan pengguna dibuang agar konteks ini tidak bisa dipalsukan.
    static String withSenderContext(String prompt, boolean owner) {
        String clean = CONTEXT_MARKER.matcher(prompt).replaceAll("konteks");
        String status = owner ? "PEMILIK BOT" : "PENGGUNA BIASA";
        return "[KONTEKS PROGRAM, bukan tulisan pengguna] Status pengirim: " + status + ".\n" + clean;
    }

    private static void sendSchedule(MessageChannel channel, ScheduleReply reply) {
        if (!reply.hasDays()) {
            DiscordText.send(channel, reply.notice());
            return;
        }
        channel.sendMessageEmbeds(ScheduleEmbeds.build(reply))
                .setAllowedMentions(List.of())
                .queue(null, exception -> LOG.warn("Gagal mengirim jadwal: {}", exception.getMessage()));
    }

    // Mengembalikan isi pesan setelah "!chat", "" bila kosong, atau null bila bukan perintah chat.
    static String extractPrompt(String message) {
        if (message.equalsIgnoreCase(PREFIX)) {
            return "";
        }
        if (message.length() > PREFIX.length()
                && message.regionMatches(true, 0, PREFIX, 0, PREFIX.length())
                && Character.isWhitespace(message.charAt(PREFIX.length()))) {
            return message.substring(PREFIX.length() + 1).trim();
        }
        return null;
    }
}
