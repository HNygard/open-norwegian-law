package no.law.text;

/** Cleaning of text from a page. */
final class Texts {
    private static final String NORMAL = "0123456789+-=()n";
    private static final String SUPERSCRIPT = "⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿ";
    private static final String SUBSCRIPT = "₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎";

    private Texts() {
    }

    /** Soft hyphens, zero-width and non-breaking spaces normalised. Line breaks are kept. */
    static String clean(String text) {
        return text.replaceAll("[\\u00ad\\u200b\\u2060\\ufeff]", "").replace(' ', ' ')
                .replaceAll("[ \\t\\r\\f\\x0B]+", " ")
                .replaceAll(" *\\n *", "\n")
                .trim();
    }

    static String oneLine(String text) {
        return clean(text).replaceAll("\\s+", " ");
    }

    /** "m" and "2" give "m²". What has no such sign: "^x". */
    static String superscript(String text) {
        return raised(text, SUPERSCRIPT, "^");
    }

    static String subscript(String text) {
        return raised(text, SUBSCRIPT, "_");
    }

    private static String raised(String text, String signs, String fallback) {
        String trimmed = text.trim();
        StringBuilder out = new StringBuilder();
        for (char c : trimmed.toCharArray()) {
            int at = NORMAL.indexOf(c);
            if (at < 0 || at >= signs.length()) {
                return fallback + trimmed;
            }
            out.append(signs.charAt(at));
        }
        return out.toString();
    }
}
