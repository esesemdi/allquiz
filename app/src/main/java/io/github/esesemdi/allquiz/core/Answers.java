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

    // ------------------------------------------------------------------ checklist steps

    /** Different ways to say the same thing in a checklist, phrases first. Both sides go through this. */
    private static final String[][] SAME = {
            {"idle cut off", "idlecutoff"}, {"idle cutoff", "idlecutoff"}, {"i c o", "idlecutoff"}, {"ico", "idlecutoff"},
            {"ts ps", "temperatures pressures"}, {"t s p s", "temperatures pressures"}, {"temps", "temperatures"},
            {"temp", "temperature"}, {"mags", "magnetos"}, {"mag", "magnetos"}, {"max", "magnetos"},
            {"magneto", "magnetos"}, {"pax", "passengers"}, {"needed", "required"}, {"reqd", "required"},
            {"stby", "standby"}, {"stand by", "standby"}, {"alt", "altitude"}, {"prop", "propeller"},
            {"c bs", "circuit breakers"}, {"cbs", "circuit breakers"}, {"mix", "mixture"}, {"emerg", "emergency"},
            {"equip", "equipment"}, {"ctrl", "control"}, {"pwr", "power"}, {"e l t", "elt"}, {"v m c", "vmc"},
            {"r p m", "rpm"}, {"nosewheel", "nose wheel"}, {"takeoff", "take off"}, {"crosswind", "cross wind"},
            {"windshield", "wind shield"}, {"tiedowns", "tie downs"}, {"spark plug", "sparkplug"}, {"into", "in"},
            {"break", "brake"}, {"breaks", "brakes"}, {"pito", "pitot"}, {"peto", "pitot"}, {"pitto", "pitot"},
            {"1 4 inch", "quarter inch"}, {"1 quarter inch", "quarter inch"}, {"1 4", "quarter inch"},
            {"master switch", "master"}, {"ignition switch", "ignition"}, {"for", ""}, {"then", ""}, {"if", ""},
    };
    private static final Set<String> AFTER_NUMBER = new HashSet<>(Arrays.asList(
            "knots", "knot", "not", "nots", "kts", "kt", "kias", "rpm", "seconds", "second", "s"));

    /** Words of a checklist step with abbreviations, units and word endings evened out. */
    static List<String> stepTokens(String s) {
        String t = " " + String.join(" ", tokens(s)) + " ";
        for (String[] r : SAME) {
            String to = r[1].isEmpty() ? " " : " " + r[1] + " ";
            t = t.replace(" " + r[0] + " ", to).replace(" " + r[0] + " ", to);
        }
        List<String> out = new ArrayList<>();
        for (String w : t.trim().split("\\s+")) {
            if (w.isEmpty() || (AFTER_NUMBER.contains(w) && !out.isEmpty() && hasDigit(out.get(out.size() - 1)))) {
                continue;
            }
            out.add(stem(w));
        }
        return out;
    }

    /** "checked" and "check", "secured" and "secure", "lights" and "light" become the same word. */
    private static String stem(String w) {
        if (hasDigit(w) || w.length() < 4) {
            return w;
        }
        String r = w;
        if (r.endsWith("s") && !r.endsWith("ss")) {
            r = r.substring(0, r.length() - 1);
        }
        if (r.endsWith("ed") && r.length() > 5) {
            r = r.substring(0, r.length() - 2);
        } else if (r.endsWith("ing") && r.length() > 6) {
            r = r.substring(0, r.length() - 3);
        } else if (r.endsWith("e")) {
            r = r.substring(0, r.length() - 1);
        }
        return r;
    }

    /** Like {@link #matches}, for a checklist step: "mags off" is "Magnetos – OFF". */
    public static boolean matchesStep(String typed, List<String> accepted) {
        return matches(typed, accepted) || leadingSteps(typed, Arrays.asList(accepted), false) == 1;
    }

    /**
     * How many steps in a row a spoken line covers: "fuel selector off, mixture idle cut-off" is two.
     * The best guess counts. 0 when the line doesn't begin with the first step.
     */
    public static int spokenSteps(List<String> guesses, List<List<String>> steps) {
        int best = 0;
        for (String g : guesses) {
            best = Math.max(best, leadingSteps(g, steps, true));
        }
        return best;
    }

    /** Whether some guess is exactly the first {@code count} steps, with nothing wrong after them. */
    public static boolean nothingElse(List<String> guesses, List<List<String>> steps, int count) {
        for (String g : guesses) {
            int[] r = walk(g, steps, true);
            if (r[0] == count && r[1] == 0) {
                return true;
            }
        }
        return false;
    }

    private static int leadingSteps(String line, List<List<String>> steps, boolean spoken) {
        int[] r = walk(line, steps, spoken);
        // typed answers must be the step and nothing else
        return spoken || r[1] == 0 ? r[0] : 0;
    }

    /** {steps matched from the start, words left over}. */
    private static int[] walk(String line, List<List<String>> steps, boolean spoken) {
        List<String> said = stepTokens(line);
        int from = 0;
        int count = 0;
        while (count < steps.size() && from < said.size()) {
            int used = 0;
            for (String a : steps.get(count)) {
                int n = stepTokens(a).size();
                // exact first, then with one wrong letter; a word may have been split or joined
                for (int len : new int[] {n, n + 1, n - 1}) {
                    if (used == 0 && len > 0 && from + len <= said.size()
                            && same(said.subList(from, from + len), stepTokens(a), spoken)) {
                        used = len;
                    }
                }
            }
            if (used == 0) {
                break;
            }
            from += used;
            count++;
        }
        return new int[] {count, said.size() - from};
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
