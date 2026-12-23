package id.unimus.chatgpting;

import id.unimus.chatgpting.bot.ChatGPTINGBot;
import id.unimus.chatgpting.storage.Database;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) throws Exception {
        Config config = Config.load();
        Database database = new Database(config.databasePath());
        database.initialize();

        ChatGPTINGBot bot = new ChatGPTINGBot(config, database);
        bot.start();
        Runtime.getRuntime().addShutdownHook(new Thread(bot::shutdown, "chatgpting-shutdown"));
    }
}
