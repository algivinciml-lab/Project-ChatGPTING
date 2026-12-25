# ChatGPTING

Bot Discord berbahasa Indonesia dengan kuis pilihan ganda 10 soal dari Gemini, verifikasi pengguna, chat `!chat`, dan penyimpanan SQLite.

## Kebutuhan

- Java 21
- Maven 3.9+
- Token bot Discord dan API key Gemini

## Konfigurasi

Salin `.env.example` menjadi `.env` di folder project, lalu isi. Environment variable sistem diprioritaskan.

| Nama | Wajib | Keterangan |
| --- | --- | --- |
| `DISCORD_BOT_TOKEN` | Ya | Token bot Discord. |
| `DISCORD_BOT_ID` | Ya | ID user bot; dicocokkan saat bot mulai. |
| `GEMINI_API_KEY` | Ya | API key Google Gemini. |
| `QUIZ_VERIFICATION_CODE` | Ya | Kode untuk `/verifikasi`. |
| `GEMINI_MODEL` | Tidak | Default `gemini-3.5-flash-lite`. |
| `DATABASE_PATH` | Tidak | Default `data/quiz.db`. |
| `JADWAL_PATH` | Tidak | Default `data/jadwal.txt`. |
| `JADWAL_OWNER_ID` | Tidak | ID Discord pemilik. Kosong = fitur jadwal nonaktif. |
| `TAVILY_API_KEY` | Tidak | Mengaktifkan pencarian web di `!chat`. |
| `JOCKIE_BOT_IDS` | Tidak | ID bot Jockie (pisahkan koma) untuk fitur lirik. |

Jangan commit `.env` (sudah ada di `.gitignore`).

## Menjalankan

```powershell
mvn clean package
java -jar target\chatgpting-1.0.0.jar
```

Undang bot dengan scope `bot` dan `applications.commands`, dan aktifkan **Message Content Intent** di Discord Developer Portal.

## Perintah

- `/verifikasi kode:<kode>` — mengaktifkan akses.
- `/kuis topik:<topik>` — kuis 10 soal, jawab dengan tombol. Berakhir otomatis setelah 60 detik tanpa jawaban.
- `/skor` — melihat jumlah jawaban benar.
- `/jawab` — petunjuk bahwa jawaban diberikan lewat tombol.
- `!chat <pesan>` — chat dengan ChatGPTING (butuh verifikasi; riwayat singkat disimpan di memori 30 menit).

## Struktur

```
src/main/java/id/unimus/chatgpting/
  Main.java, Config.java
  bot/      ChatGPTINGBot, CommandListener, QuizController, ChatListener, QuizSession, QuizEmbeds, DiscordText, Replies,
            NowPlayingListener, LyricFormatter, ScheduleEmbeds
  gemini/   GeminiClient, ChatService, TavilySearch, MathText, ImageData, QuizQuestion, Turn
  lyrics/   LrclibClient
  schedule/ Schedule, ScheduleService, ScheduleQuery, ScheduleReply, ScheduleEntry, DayNames
  storage/  Database, UserStore, QuizStore
src/main/resources/chatgpting-rules.txt   (system instruction untuk Gemini)
```

`quiz.db` dari versi lama kompatibel: salin ke `data/quiz.db` agar skor dan verifikasi tetap ada.
