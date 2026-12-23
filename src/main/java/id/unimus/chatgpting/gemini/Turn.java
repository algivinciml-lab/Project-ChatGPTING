package id.unimus.chatgpting.gemini;

// Satu giliran percakapan. Role Gemini hanya "user" atau "model".
public record Turn(String role, String text) {
}
