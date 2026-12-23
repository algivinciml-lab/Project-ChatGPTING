package id.unimus.chatgpting.bot;

import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;

final class Replies {
    private Replies() {
    }

    // Balasan yang hanya terlihat oleh pengguna yang menekan command atau tombol.
    static void ephemeral(IReplyCallback event, String message) {
        event.reply(message).setEphemeral(true).queue();
    }
}
