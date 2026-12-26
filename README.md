# ChatGPTING

ChatGPTING adalah bot Discord berbahasa Indonesia yang menggabungkan latihan kuis, obrolan, dan beberapa fitur pendukung sehari-hari dalam satu server.

## Fitur

- **Kuis pilihan ganda.** Pilih topik apa saja, lalu jawab 10 soal lewat tombol. Setiap soal punya batas waktu 60 detik.
- **Skor.** Jumlah jawaban benar tersimpan dan bisa dilihat kapan saja.
- **Obrolan.** Tanya jawab lewat `!chat`, termasuk rumus matematika.
- **Baca gambar.** Lampirkan gambar di `!chat` untuk dijelaskan.
- **Informasi terbaru.** Bot dapat mencari informasi di internet dan menyertakan sumbernya.
- **Lirik otomatis.** Saat Jockie Music memutar lagu, liriknya muncul di channel yang sama.
- **Jadwal kuliah.** Khusus untuk pemilik bot.

## Perintah

| Perintah | Fungsi |
| --- | --- |
| `/verifikasi` | Mengaktifkan akses dengan kode dari pemilik bot |
| `/kuis` | Memulai kuis sesuai topik |
| `/skor` | Melihat skor |
| `/jawab` | Petunjuk cara menjawab kuis |
| `!chat <pesan>` | Mengobrol dengan bot |

Kuis, skor, dan `!chat` memerlukan verifikasi terlebih dahulu. Lirik otomatis tidak memerlukannya.

## Menjalankan

Dibutuhkan Java 21 dan Maven 3.9 atau lebih baru.

1. Salin `.env.example` menjadi `.env`, lalu isi nilainya.
2. Aktifkan **Message Content Intent** di Discord Developer Portal.
3. Undang bot dengan scope `bot` dan `applications.commands`.
4. Jalankan:

```powershell
mvn clean package
java -jar target\chatgpting-1.0.0.jar
```