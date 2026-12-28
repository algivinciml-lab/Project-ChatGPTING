package id.unimus.chatgpting.gemini;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Penyaring soal dobel: soal yang sama, hasil parafrase, atau menguji fakta/jawaban yang sama.
final class QuizDeduplicator {
    // Kata, angka, atau simbol hitung. Tanda - dan / hanya dihitung bila di antara angka.
    private static final Pattern TOKEN = Pattern.compile(
            "[\\p{L}\\p{N}]+|--|-=|[+×÷*^=<>≤≥√∫∑−&|!~%#]|(?<=\\d\\s{0,3})[-/](?=\\s{0,3}\\d)");
    // Kata umum yang tidak membedakan isi soal.
    private static final Set<String> STOPWORDS = Set.of(
            "apa", "yang", "di", "dalam", "ke", "dari", "untuk", "pada", "ini", "itu", "tersebut",
            "adalah", "berapa", "mana", "manakah", "bagaimana", "siapa", "kapan", "dimana", "dengan",
            "dan", "atau", "sebagai", "oleh", "digunakan", "dipakai", "project", "proyek", "berikut");
    // Jawaban generik boleh muncul di soal yang berbeda.
    private static final Set<String> GENERIC_ANSWERS = Set.of(
            "benar", "salah", "ya", "tidak", "tidak ada", "semua benar", "semua salah",
            "semua jawaban benar", "semua jawaban salah");

    private static final double SAME_QUESTION = 0.7;
    private static final double RELATED_QUESTION = 0.3;
    private static final double SAME_ANSWER_WORDS = 0.6;

    private QuizDeduplicator() {
    }

    static boolean isDuplicate(QuizQuestion candidate, List<QuizQuestion> accepted) {
        return accepted.stream().anyMatch(existing -> same(candidate, existing));
    }

    private static boolean same(QuizQuestion first, QuizQuestion second) {
        List<String> firstTokens = tokens(first.question());
        List<String> secondTokens = tokens(second.question());
        if (firstTokens.equals(secondTokens)) {
            return true;
        }
        // Soal hitungan dengan angka/operator berbeda (2+3 dan 2×3) adalah soal berbeda.
        List<String> firstMath = math(firstTokens);
        List<String> secondMath = math(secondTokens);
        if (!firstMath.isEmpty() && !secondMath.isEmpty() && !firstMath.equals(secondMath)) {
            return false;
        }

        double question = similarity(content(firstTokens), content(secondTokens));
        // Dua soal yang saling menukar kata (add/remove, int/float) menanyakan hal berbeda.
        Set<String> firstWords = content(firstTokens);
        Set<String> secondWords = content(secondTokens);
        boolean swappedWord = !secondWords.containsAll(firstWords) && !firstWords.containsAll(secondWords);

        String firstAnswer = answer(first);
        String secondAnswer = answer(second);
        if (firstAnswer.equals(secondAnswer)) {
            // Angka, simbol, dan "benar/salah" bisa sama secara kebetulan.
            boolean loose = GENERIC_ANSWERS.contains(firstAnswer)
                    || !Character.isLetter(firstAnswer.charAt(0));
            return question >= RELATED_QUESTION && !(loose && swappedWord);
        }
        // Jawaban berbeda kata: dobel hanya bila isi jawabannya tetap mirip.
        if (similarity(letterWords(firstAnswer), letterWords(secondAnswer)) >= SAME_ANSWER_WORDS) {
            return question >= RELATED_QUESTION;
        }
        return question >= SAME_QUESTION && !swappedWord;
    }

    private static Set<String> letterWords(String answer) {
        Set<String> words = content(tokens(answer));
        words.removeIf(word -> !Character.isLetter(word.charAt(0)));
        return words;
    }

    // Teks jawaban benar yang sudah diseragamkan. Path "a/b/gemini/" dianggap sama dengan "gemini/".
    private static String answer(QuizQuestion quiz) {
        String text = quiz.options().get(quiz.correctAnswer()).trim();
        if (!text.contains(" ") && text.contains("/")) {
            String[] parts = text.split("/");
            if (parts.length > 0 && parts[parts.length - 1].chars().anyMatch(Character::isLetter)) {
                text = parts[parts.length - 1];
            }
        }
        String joined = String.join(" ", tokens(text));
        // Jawaban berupa simbol saja ("[]", "?:") dipakai apa adanya supaya tidak dianggap kosong.
        return joined.isEmpty() ? text : joined;
    }

    private static List<String> tokens(String text) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        Matcher matcher = TOKEN.matcher(normalized);
        return matcher.results()
                .map(result -> result.group())
                .map(word -> word.length() > 5 && word.endsWith("kah")
                        ? word.substring(0, word.length() - 3) : word)
                .toList();
    }

    private static List<String> math(List<String> tokens) {
        return tokens.stream()
                .filter(token -> !Character.isLetter(token.charAt(0)))
                .sorted()
                .toList();
    }

    private static Set<String> content(List<String> tokens) {
        Set<String> words = new HashSet<>(tokens);
        words.removeAll(STOPWORDS);
        return words;
    }

    // Jaccard: jumlah kata yang sama dibagi jumlah seluruh kata.
    private static double similarity(Set<String> first, Set<String> second) {
        if (first.isEmpty() || second.isEmpty()) {
            return 0;
        }
        Set<String> shared = new HashSet<>(first);
        shared.retainAll(second);
        return (double) shared.size() / (first.size() + second.size() - shared.size());
    }
}