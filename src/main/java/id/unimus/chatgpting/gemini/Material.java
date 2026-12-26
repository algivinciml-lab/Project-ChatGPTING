package id.unimus.chatgpting.gemini;

// Materi kuis dari file pengguna: berisi teks (Word/PPT) atau isi PDF. Tidak disimpan ke disk.
public record Material(String text, byte[] pdf, boolean truncated) {
}
