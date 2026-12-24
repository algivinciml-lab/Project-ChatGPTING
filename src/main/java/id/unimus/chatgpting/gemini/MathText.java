package id.unimus.chatgpting.gemini;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Cadangan: mengubah sisa LaTeX menjadi simbol Unicode, karena Discord tidak bisa merender LaTeX.
final class MathText {
    // Code (kode) di dalam backtick tidak boleh diubah.
    private static final Pattern CODE = Pattern.compile("(?s)```.*?```|`[^`\n]*`");
    // Rumus: $...$, $$...$$, \(...\), \[...\]. Harga seperti "$5 - $10" tidak dianggap rumus.
    private static final Pattern MATH = Pattern.compile(
            "(?s)\\$\\$(.+?)\\$\\$|\\\\\\((.+?)\\\\\\)|\\\\\\[(.+?)\\\\\\]|\\$(?!\\s)([^$\n]+?)(?<!\\s)\\$(?!\\d)");
    private static final Pattern MATRIX = Pattern.compile("(?s)\\\\begin\\{[a-z]?matrix\\}(.*?)\\\\end\\{[a-z]?matrix\\}");
    private static final Pattern FRACTION = Pattern.compile("\\\\[dt]?frac\\{([^{}]*)\\}\\{([^{}]*)\\}");
    private static final Pattern ROOT = Pattern.compile("\\\\sqrt\\{([^{}]*)\\}");
    private static final Pattern POWER = Pattern.compile("\\^(?:\\{([0-9n+\\-]+)\\}|([0-9n]))");
    private static final Pattern INDEX = Pattern.compile("_(?:\\{([0-9+\\-]+)\\}|([0-9]))");
    private static final Pattern COMMAND = Pattern.compile("\\\\([a-zA-Z]+)");

    private static final String PLAIN = "0123456789+-n";
    private static final String SUPER = "⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻ⁿ";
    private static final String SUB = "₀₁₂₃₄₅₆₇₈₉₊₋ₙ";

    private static final Map<String, String> SYMBOLS = Map.ofEntries(
            Map.entry("times", "×"), Map.entry("cdot", "·"), Map.entry("div", "÷"), Map.entry("pm", "±"),
            Map.entry("le", "≤"), Map.entry("leq", "≤"), Map.entry("ge", "≥"), Map.entry("geq", "≥"),
            Map.entry("ne", "≠"), Map.entry("neq", "≠"), Map.entry("approx", "≈"), Map.entry("infty", "∞"),
            Map.entry("sum", "∑"), Map.entry("prod", "∏"), Map.entry("int", "∫"), Map.entry("partial", "∂"),
            Map.entry("to", "→"), Map.entry("rightarrow", "→"), Map.entry("Rightarrow", "⇒"),
            Map.entry("land", "∧"), Map.entry("lor", "∨"), Map.entry("neg", "¬"), Map.entry("in", "∈"),
            Map.entry("cup", "∪"), Map.entry("cap", "∩"), Map.entry("subset", "⊂"), Map.entry("forall", "∀"),
            Map.entry("exists", "∃"), Map.entry("alpha", "α"), Map.entry("beta", "β"), Map.entry("gamma", "γ"),
            Map.entry("delta", "δ"), Map.entry("Delta", "Δ"), Map.entry("theta", "θ"), Map.entry("lambda", "λ"),
            Map.entry("mu", "μ"), Map.entry("pi", "π"), Map.entry("sigma", "σ"), Map.entry("Sigma", "Σ"),
            Map.entry("omega", "ω"), Map.entry("left", ""), Map.entry("right", ""), Map.entry("text", ""),
            Map.entry("det", "det"), Map.entry("sin", "sin"), Map.entry("cos", "cos"), Map.entry("tan", "tan"),
            Map.entry("log", "log"), Map.entry("ln", "ln"), Map.entry("lim", "lim"));

    private MathText() {
    }

    static String toUnicode(String text) {
        StringBuilder result = new StringBuilder();
        Matcher code = CODE.matcher(text);
        int last = 0;
        while (code.find()) {
            result.append(convertMath(text.substring(last, code.start()))).append(code.group());
            last = code.end();
        }
        return result.append(convertMath(text.substring(last))).toString();
    }

    private static String convertMath(String text) {
        return MATH.matcher(text).replaceAll(match -> {
            String body = "";
            for (int i = 1; i <= match.groupCount(); i++) {
                if (match.group(i) != null) {
                    body = match.group(i);
                }
            }
            return Matcher.quoteReplacement(convert(body));
        });
    }

    private static String convert(String math) {
        // Matriks ditulis [a b; c d]. Pemisah baris: \\ (atau satu "\ " jika model salah tulis).
        String s = MATRIX.matcher(math).replaceAll(match -> Matcher.quoteReplacement(
                "[" + match.group(1).trim().replaceAll("\\s*\\\\\\\\?(?=\\s)\\s*", "; ")
                        .replaceAll("\\s*&\\s*", " ") + "]"));
        // Diulang (repeat) supaya pecahan di dalam akar juga terbaca.
        for (int i = 0; i < 3; i++) {
            s = ROOT.matcher(s).replaceAll("√($1)");
            s = FRACTION.matcher(s).replaceAll("($1)/($2)");
        }
        s = shift(POWER, s, SUPER);
        s = shift(INDEX, s, SUB);
        s = COMMAND.matcher(s).replaceAll(match -> Matcher.quoteReplacement(
                SYMBOLS.getOrDefault(match.group(1), match.group())));
        return s.trim();
    }

    private static String shift(Pattern pattern, String text, String target) {
        return pattern.matcher(text).replaceAll(match -> {
            String value = match.group(1) != null ? match.group(1) : match.group(2);
            StringBuilder out = new StringBuilder();
            for (char c : value.toCharArray()) {
                out.append(target.charAt(PLAIN.indexOf(c)));
            }
            return out.toString();
        });
    }
}
