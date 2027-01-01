package id.unimus.chatgpting.bot;

import id.unimus.chatgpting.Config;
import id.unimus.chatgpting.gemini.ChatService;
import id.unimus.chatgpting.gemini.GeminiClient;
import id.unimus.chatgpting.gemini.TavilySearch;
import id.unimus.chatgpting.lyrics.LrclibClient;
import id.unimus.chatgpting.schedule.ScheduleService;
import id.unimus.chatgpting.storage.Database;
import id.unimus.chatgpting.storage.HistoryStore;
import id.unimus.chatgpting.storage.QuizStore;
import id.unimus.chatgpting.storage.UserStore;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.Activity;
import net.dv8tion.jda.api.requests.GatewayIntent;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ChatGPTINGBot {
    private final Config config;
    private final ExecutorService worker = Executors.newFixedThreadPool(4);
    private final QuizController quizController;
    private final CommandListener commandListener;
    private final ChatListener chatListener;
    private volatile JDA jda;

    public ChatGPTINGBot(Config config, Database database) throws IOException {
        this.config = config;
        UserStore users = new UserStore(database);
        QuizStore quizzes = new QuizStore(database);
        GeminiClient gemini = new GeminiClient(config.geminiApiKey(), config.geminiModel());
        ScheduleService schedule = new ScheduleService(config.schedulePath(), config.scheduleOwnerId());

        Summarizer summarizer = new Summarizer(gemini);
        quizController = new QuizController(users, quizzes, gemini, worker, new HistoryStore(database));
        commandListener = new CommandListener(config, users, quizController, summarizer, worker);
        chatListener = new ChatListener(
                users,
                new ChatService(gemini, new TavilySearch(config.tavilyApiKey())),
                schedule,
                worker,
                config.scheduleOwnerId(),
                summarizer,
                config.serverChannels()
        );
    }

    public void start() throws InterruptedException {
        JDA instance = JDABuilder.createDefault(config.discordBotToken())
                .enableIntents(GatewayIntent.GUILD_MESSAGES, GatewayIntent.MESSAGE_CONTENT)
                .setActivity(Activity.playing("/kuis | !chat"))
                .setRawEventsEnabled(true)
                .addEventListeners(
                        commandListener,
                        quizController,
                        chatListener,
                        new NowPlayingListener(config.jockieBotIds(), new LrclibClient(), worker)
                )
                .build()
                .awaitReady();

        if (!instance.getSelfUser().getId().equals(config.discordBotId())) {
            instance.shutdownNow();
            worker.shutdownNow();
            quizController.shutdown();
            throw new IllegalStateException("DISCORD_BOT_ID tidak cocok dengan bot token.");
        }

        instance.updateCommands().addCommands(CommandListener.definitions()).complete();
        jda = instance;
        System.out.println("ChatGPTING siap sebagai " + instance.getSelfUser().getName() + ".");
    }

    public void shutdown() {
        JDA instance = jda;
        if (instance != null) {
            instance.shutdown();
        }
        quizController.shutdown();
        worker.shutdown();
    }
}
