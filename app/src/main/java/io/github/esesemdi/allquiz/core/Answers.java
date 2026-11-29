package io.github.esesemdi.allquiz.core;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Compares a typed answer with a card's accepted answers. */
public final class Answers {
    private Answers() {
    }

    /**
     * Lower case, single spaces, straight quotes and no full stop or other punctuation at the end.
     * Accents are kept, so "schon" does not count for "schön".
     */
    public static String normalize(String s) {
        if (s == null) {
            return "";
        }
        String t = Normalizer.normalize(s, Normalizer.Form.NFC)
                .replace('’', '\'').replace('‘', '\'')
                .replace('“', '"').replace('”', '"')
                .replace(' ', ' ')
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .trim();
        int end = t.length();
        while (end > 0 && ".!?,;:".indexOf(t.charAt(end - 1)) >= 0) {
            end--;
        }
        return t.substring(0, end).trim();
    }

    public static boolean matches(String typed, List<String> accepted) {
        String t = normalize(typed);
        if (t.isEmpty()) {
            return false;
        }
        for (String a : accepted) {
            if (t.equals(normalize(a))) {
                return true;
            }
        }
        return false;
    }

    /** Splits "colour | color" into its alternatives. */
    public static List<String> split(String cell) {
        List<String> out = new ArrayList<>();
        if (cell == null) {
            return out;
        }
        for (String part : cell.split("\\|")) {
            String p = part.trim();
            if (!p.isEmpty()) {
                out.add(p);
            }
        }
        return out;
    }

    public static String join(List<String> answers) {
        return String.join(" | ", answers);
    }
}
