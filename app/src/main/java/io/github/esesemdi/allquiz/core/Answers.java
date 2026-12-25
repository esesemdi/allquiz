package io.github.esesemdi.allquiz.core;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Compares a typed or spoken answer with a card's accepted answers. */
public final class Answers {
    public static final int KEYPAD_TEXT = 0;
    /** Whole numbers only. */
    public static final int KEYPAD_NUMBER = 1;
    /** Numbers with a decimal point or a minus sign. */
    public static final int KEYPAD_DECIMAL = 2;
    /** Digits mixed with / - : and spaces, e.g. "175/50" or "4.9-5.1". */
    public static final int KEYPAD_PHONE = 3;

    /** Small words that speech recognition adds or drops freely; ignored on both sides. */
    private static final Set<String> FILLERS = new HashSet<>(Arrays.asList("the", "a", "an", "to", "is", "are", "and"));
    /** Ignored after a number when the expected answer is just a number ("70 knots" for "70"). */
    private static final Set<String> UNITS = new HashSet<>(Arrays.asList(
            "knots", "knot", "kts", "kt", "kias", "kcas", "ktas", "mph", "rpm", "feet", "foot", "ft", "fpm",
            "lbs", "lb", "pounds", "pound", "gallons", "gallon", "gal", "us", "nm", "nautical", "miles", "mile",
            "percent", "seconds", "second", "sec", "secs", "s", "minutes", "minute", "min", "mins", "hours",
            "hour", "hr", "hrs", "degrees", "degree", "inches", "inch", "in", "per", "agl", "msl"));

    private static final Map<String, Integer> SMALL = new HashMap<>();
    private static final Map<String, Integer> TENS = new HashMap<>();

    static {
        String[] small = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
                "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen",
                "nineteen"};
        for (int i = 0; i < small.length; i++) {
            SMALL.put(small[i], i);
        }
        String[] tens = {"twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};
        for (int i = 0; i < tens.length; i++) {
            TENS.put(tens[i], (i + 2) * 10);
        }
    }

    private static final Pattern THOUSANDS = Pattern.compile("(?<=\\d),(?=\\d{3}(\\D|$))");
    private static final Pattern WHOLE = Pattern.compile("[+]?\\d{1,3}(,\\d{3})+|[+]?\\d+");
    private static final Pattern DECIMAL = Pattern.compile("[+-]?\\d+([.,]\\d+)?");
    private static final Pattern PHONE = Pattern.compile("[\\d\\s/.,:+\\-]*\\d[\\d\\s/.,:+\\-]*");

    private Answers() {
    }

    /**
     * Lower case, words only: punctuation becomes a space (apostrophes vanish), "&" reads "and",
     * "%" reads "percent", "1,000" is "1000", number words become digits and small filler words
     * are dropped. Accents are kept, so "schon" does not count for "schön".
     */
    public static String normalize(String s) {
        return String.join(" ", tokens(s));
    }

    static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) {
            return out;
        }
        String t = Normalizer.normalize(s, Normalizer.Form.NFC)
                .replace('\u2019', '\'').replace('\u2018', '\'')
                .replace('\u00A0', ' ')
                .toLowerCase(Locale.ROOT);
        t = THOUSANDS.matcher(t).replaceAll("");
        t = t.replace("&", " and ").replace("%", " percent ").replace("<", " below ").replace(">", " above ");
        StringBuilder b = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                b.append(c);
            } else if (c == '\'') {
                // "req'd" -> "reqd", "T's" -> "ts"
            } else if (c == '.' && i > 0 && i + 1 < t.length() && Character.isDigit(t.charAt(i - 1))
                    && Character.isDigit(t.charAt(i + 1))) {
                b.append('.');
            } else {
                b.append(' ');
            }
        }
        List<String> words = new ArrayList<>();
        for (String w : b.toString().trim().split("\\s+")) {
            if (!w.isEmpty()) {
                words.add(w);
            }
        }
        words = numbersToDigits(words);
        for (String w : words) {
            if (!FILLERS.contains(w)) {
                out.add(w);
            }
        }
        if (out.isEmpty()) {
            return words; // the answer was nothing but filler words ("a"): keep them
        }
        return out;
    }

    /** "two thousand" -> "2000", "seventy" -> "70", "four point nine" -> "4.9". */
    static List<String> numbersToDigits(List<String> words) {
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < words.size()) {
            String w0 = words.get(i);
            if (w0.matches("\\d{1,3}") && i + 1 < words.size()
                    && (words.get(i + 1).equals("hundred") || words.get(i + 1).equals("thousand"))) {
                // "2 thousand" -> "2000"
                long v = Long.parseLong(w0) * (words.get(i + 1).equals("hundred") ? 100 : 1000);
                out.add(Long.toString(v));
                i += 2;
                continue;
            }
            if (!isNumberWord(w0)) {
                out.add(words.get(i));
                i++;
                continue;
            }
            long total = 0;
            long current = 0;
            boolean lastTens = false;
            int j = i;
            while (j < words.size() && isNumberWord(words.get(j))) {
                String w = words.get(j);
                if (SMALL.containsKey(w) || TENS.containsKey(w)) {
                    int v = SMALL.containsKey(w) ? SMALL.get(w) : TENS.get(w);
                    long low = current % 100;
                    if (low != 0 && !(lastTens && v > 0 && v < 10)) {
                        // "fifty sixty nine" is two numbers, 50 and 69
                        out.add(Long.toString(total + current));
                        total = 0;
                        current = 0;
                    }
                    current += v;
                    lastTens = TENS.containsKey(w);
                } else if (w.equals("hundred")) {
                    current = (current == 0 ? 1 : current) * 100;
                    lastTens = false;
                } else { // thousand
                    total += (current == 0 ? 1 : current) * 1000;
                    current = 0;
                    lastTens = false;
                }
                j++;
            }
            String number = Long.toString(total + current);
            if (j + 1 < words.size() && words.get(j).equals("point") && SMALL.containsKey(words.get(j + 1))
                    && SMALL.get(words.get(j + 1)) < 10) {
                StringBuilder dec = new StringBuilder(number).append('.');
                j++;
                while (j < words.size() && SMALL.containsKey(words.get(j)) && SMALL.get(words.get(j)) < 10) {
                    dec.append(SMALL.get(words.get(j)));
                    j++;
                }
                number = dec.toString();
            }
            out.add(number);
            i = j;
        }
        return out;
    }

    private static boolean isNumberWord(String w) {
        return SMALL.containsKey(w) || TENS.containsKey(w) || w.equals("hundred") || w.equals("thousand");
    }

    public static boolean matches(String typed, List<String> accepted) {
        List<String> t = tokens(typed);
        if (t.isEmpty()) {
            return false;
        }
        for (String a : accepted) {
            if (same(t, tokens(a), false)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Picks the first of the recognizer's guesses (best first) that counts as one of the accepted
     * answers, allowing one wrong letter in longer words as speech recognition often mangles them.
     * Returns null when none does.
     */
    public static String matchSpoken(List<String> guesses, List<String> accepted) {
        for (String g : guesses) {
            if (matches(g, accepted)) {
                return g;
            }
        }
        for (String g : guesses) {
            List<String> t = tokens(g);
            if (t.isEmpty()) {
                continue;
            }
            for (String a : accepted) {
                if (same(t, tokens(a), true)) {
                    return g;
                }
            }
        }
        return null;
    }

    private static boolean same(List<String> typed, List<String> want, boolean loose) {
        if (typed.equals(want)) {
            return true;
        }
        // "nose wheel" / "nosewheel", "cut off" / "cutoff" (not for numbers: "17 5" is not "175")
        String a = String.join("", typed);
        String b = String.join("", want);
        if (a.equals(b) && !hasDigit(a)) {
            return true;
        }
        // "70 knots" for "70"
        if (isAllNumbers(want)) {
            List<String> stripped = new ArrayList<>();
            for (String w : typed) {
                if (!UNITS.contains(w)) {
                    stripped.add(w);
                }
            }
            if (stripped.equals(want)) {
                return true;
            }
        }
        if (!loose || typed.size() != want.size()) {
            return false;
        }
        for (int i = 0; i < want.size(); i++) {
            String x = typed.get(i);
            String y = want.get(i);
            if (x.equals(y)) {
                continue;
            }
            if (hasDigit(x) || hasDigit(y) || y.length() < 5 || editDistance(x, y) > 1) {
                return false;
            }
        }
        return true;
    }

    private static boolean isAllNumbers(List<String> words) {
        if (words.isEmpty()) {
            return false;
        }
        for (String w : words) {
            if (!w.matches("\\d+(\\.\\d+)?")) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasDigit(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isDigit(s.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    static int editDistance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] swap = prev;
            prev = cur;
            cur = swap;
        }
        return prev[b.length()];
    }

    /** Which keyboard suits a card, judged by its main (first) answer. */
    public static int keypad(String mainAnswer) {
        String a = mainAnswer == null ? "" : mainAnswer.trim();
        if (a.isEmpty()) {
            return KEYPAD_TEXT;
        }
        if (WHOLE.matcher(a).matches()) {
            return KEYPAD_NUMBER;
        }
        if (DECIMAL.matcher(a).matches()) {
            return KEYPAD_DECIMAL;
        }
        if (PHONE.matcher(a).matches()) {
            return KEYPAD_PHONE;
        }
        return KEYPAD_TEXT;
    }

    /** The distinct words of every answer in a quiz, most common first: hints for speech recognition. */
    public static List<String> vocabulary(Quiz q, int max) {
        Map<String, Integer> count = new HashMap<>();
        for (Card c : q.cards) {
            for (String a : c.answers) {
                for (String w : tokens(a)) {
                    if (w.length() > 1 && !hasDigit(w)) {
                        count.merge(w, 1, Integer::sum);
                    }
                }
            }
        }
        List<String> words = new ArrayList<>(count.keySet());
        words.sort((x, y) -> {
            int c = Integer.compare(count.get(y), count.get(x));
            return c != 0 ? c : x.compareTo(y);
        });
        return words.size() > max ? new ArrayList<>(words.subList(0, max)) : words;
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
