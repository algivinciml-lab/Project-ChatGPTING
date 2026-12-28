# ChatGPTING

ChatGPTING adalah bot Discord berbahasa Indonesia yang menggabungkan latihan kuis, obrolan, dan beberapa fitur pendukung sehari-hari dalam satu server.

## Fitur

- **Kuis pilihan ganda.** Pilih topik apa saja, pilih jumlah soal (10, 20, 30, 40, atau 50), lalu jawab lewat tombol. Soal juga bisa dibuat dari file materi PDF, DOCX, atau PPTX. Setiap soal punya batas waktu 60 detik, kecuali kuis bertopik matematika (tanpa batas waktu, bisa diakhiri lewat tombol Berhenti).
- **Skor.** Jumlah jawaban benar tersimpan dan bisa dilihat kapan saja.
- **Obrolan.** Tanya jawab lewat `!chat`, termasuk rumus matematika.
- **Baca gambar.** Lampirkan gambar di `!chat` untuk dijelaskan.
- **Informasi terbaru.** Bot dapat mencari informasi di internet dan menyertakan sumbernya.
- **Lirik otomatis.** Saat Jockie Music memutar lagu, liriknya muncul di channel yang sama.
- **Jadwal kuliah.** Khusus untuk pemilik bot(ID Discord saya, Muhammad Hudzaif Alghifari).

## Perintah

| Perintah | Fungsi |
| --- | --- |
| `/verifikasi` | Mengaktifkan akses dengan kode dari pemilik bot |
| `/kuis` | Memulai kuis sesuai topik |
| `/skor` | Melihat skor |
| `/jawab` | Petunjuk cara menjawab kuis |
| `!chat <pesan>` | Mengobrol dengan bot |

Kuis, skor, dan `!chat` memerlukan verifikasi terlebih dahulu. Lirik otomatis tidak memerlukannya.

## About Project

Saya membangun project ini utamanya karena kebutuhan tugas akhir semester, kenapa memilih project ini? karena saya sudah memiliki pengalaman membangun project serupa menggunakan python dan beberapa LLM dalam satu program.

Di project ini saya menggunakan 1 LLM yaitu Gemini-3.5-flash-lite, saya memilih model ini karena gratis dan memiliki tools yang kompatibel dengan kebutuhan project saya, model ini di lengkapi dengan tools Google Search Grounding, namun karena tools ini memiliki batas token harian saya menambahkan library mesin pencarian lain untuk backup ketika Gemini kehabisan token untuk tools Google Search Grounding, saya menambahkan TavilySearch sebagai backup.

Untuk database saya menggunakan SQLite dengan alasan mudah di injek menggunakan SQL Injection, kenapa harus mudah di inject?, saya memahami prinsip solution before problem, ketika ada user yang melakukan verif dan lupa password, atau ada beberapa history penting yang hilang di anatar muka tetapi data itu sangat penting, saya bisa mencari data nya menggunakan SQL Injection yaitu DB Browser SQLite, APK ini menampilkan tabel-tabel data riwayat saat bot berjalan dan menyimpan data-data user yang verifikasi.

Saya juga menambahkan sebuah fitur lyric, karena di kala belajar pastinya sesekali merasa bosan dan ingin cari hiburan. Di Discord server saya ada beberapa bot yang fungsinya berbeda-beda, beberapa bot buatan saya, dan beberapa adalah bot pihak freemium seperti Jockie music, bot ini menyediakan fitur pemutaran music lewat discord voice channel, dengan promt m!p (Judul Music) maka Jockie akan masuk ke Voice channel akun pemaninggil dan memutar music yang sesuai. Di sini ChatGPTING bekerja, ketika jockie memutar music A maka ChatGPTING akan memberikan lyrics text di channel tempat jockie memutar lagu itu.


## Menjalankan

Dibutuhkan Java 21 dan Maven 3.9 atau lebih baru.

1. File `.env.example` hanya sebagai contoh duplikasi dari env. untuk di tampilkan di github. Tidak berisi kredensial aslinya, saya simpan di env.
2. Aktifkan **Message Content Intent** di Discord Developer Portal.
3. Undang bot dengan scope `bot` dan `applications.commands`.
4. Jalankan:

## Run Program

(For powershell)

mvn clean package
java -jar target\chatgpting-1.0.0.jar


(For Netbeans)

Tools Run dari netbeans