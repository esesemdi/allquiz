package io.github.esesemdi.allquiz.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads quiz cards from text and writes them back out.
 *
 * <p>Accepted input:
 * <ul>
 *   <li>one card per line, question and answer separated by a tab, comma or semicolon
 *       (CSV-style "quoted, fields" work);</li>
 *   <li>Anki "Notes in Plain Text" exports, including their #separator / #html / #… column
 *       headers; HTML in fields is turned into plain text;</li>
 *   <li>blocks of "Q: question" and "A: answer" lines.</li>
 * </ul>
 * Several accepted answers can be given in one answer field separated by "|".
 * Columns after the answer are ignored.
 */
public final class TextFormat {
    private TextFormat() {
    }

    public static final class Entry {
        public final String question;
        public final List<String> answers;

        Entry(String question, List<String> answers) {
            this.question = question;
            this.answers = answers;
        }
    }

    private static final Pattern Q_LINE = Pattern.compile("^\\s*Q\\s*[:.)]\\s?(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern A_LINE = Pattern.compile("^\\s*A\\s*[:.)]\\s?(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_TAG = Pattern.compile(
            "<\\s*/?\\s*(br|div|p|span|b|i|u|em|strong|font|img|ul|ol|li|sub|sup|hr|table|tr|td|a)\\b[^>]*>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern COLUMN_HEADER = Pattern.compile(
            "^#\\s*(guid|notetype|deck|tags)\\s+column\\s*:\\s*(\\d+)\\s*$", Pattern.CASE_INSENSITIVE);

    /** One quiz of a pack: its name (null when the text had no "## " headings) and its cards. */
    public static final class Section {
        public final String name;
        public final List<Entry> entries;

        Section(String name, List<Entry> entries) {
            this.name = name;
            this.entries = entries;
        }
    }

    private static final Pattern SECTION = Pattern.compile("^##\\s+(.+?)\\s*$");

    /**
     * Splits text into several quizzes at lines that start with "## " (the rest of the line is the
     * quiz name). Text without such lines is one quiz with no name. Sections without cards are dropped.
     */
    public static List<Section> parsePack(String text) {
        List<Section> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        String t = text.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n');
        String name = null;
        StringBuilder body = new StringBuilder();
        for (String line : t.split("\n", -1)) {
            Matcher m = SECTION.matcher(line);
            if (m.matches()) {
                addSection(out, name, body.toString());
                name = m.group(1);
                body.setLength(0);
            } else {
                body.append(line).append('\n');
            }
        }
        addSection(out, name, body.toString());
        return out;
    }

    private static void addSection(List<Section> out, String name, String body) {
        List<Entry> entries = parse(body);
        if (!entries.isEmpty()) {
            out.add(new Section(name, entries));
        }
    }

    public static int countCards(List<Section> sections) {
        int n = 0;
        for (Section s : sections) {
            n += s.entries.size();
        }
        return n;
    }

    public static List<Entry> parse(String text) {
        if (text == null) {
            return new ArrayList<>();
        }
        String t = text.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n');
        if (looksLikeBlocks(t)) {
            return parseBlocks(t);
        }
        return parseDelimited(t);
    }

    // ------------------------------------------------------------------ Q:/A: blocks

    private static boolean looksLikeBlocks(String t) {
        int q = 0;
        int a = 0;
        for (String line : t.split("\n")) {
            if (Q_LINE.matcher(line).matches()) {
                q++;
            } else if (A_LINE.matcher(line).matches()) {
                a++;
            }
        }
        return q > 0 && a > 0 && Math.abs(q - a) <= Math.max(1, q / 10);
    }

    private static List<Entry> parseBlocks(String t) {
        List<Entry> out = new ArrayList<>();
        StringBuilder q = null;
        StringBuilder a = null;
        for (String line : t.split("\n")) {
            Matcher mq = Q_LINE.matcher(line);
            Matcher ma = A_LINE.matcher(line);
            if (mq.matches()) {
                addBlock(out, q, a);
                q = new StringBuilder(mq.group(1).trim());
                a = null;
            } else if (ma.matches() && q != null) {
                a = new StringBuilder(ma.group(1).trim());
            } else if (line.trim().isEmpty()) {
                if (a != null) {
                    addBlock(out, q, a);
                    q = null;
                    a = null;
                }
            } else if (a != null) {
                a.append(' ').append(line.trim());
            } else if (q != null) {
                q.append('\n').append(line.trim());
            }
        }
        addBlock(out, q, a);
        return out;
    }

    private static void addBlock(List<Entry> out, StringBuilder q, StringBuilder a) {
        if (q == null || a == null) {
            return;
        }
        add(out, q.toString(), a.toString(), false);
    }

    // ------------------------------------------------------------------ delimited lines

    private static List<Entry> parseDelimited(String t) {
        List<Entry> out = new ArrayList<>();
        char sep = 0;
        boolean html = false;
        Set<Integer> skip = new HashSet<>();

        // Anki-style header lines at the top
        int pos = 0;
        while (pos < t.length() && t.charAt(pos) == '#') {
            int end = t.indexOf('\n', pos);
            if (end < 0) {
                end = t.length();
            }
            String h = t.substring(pos, end).trim();
            String lower = h.toLowerCase(Locale.ROOT);
            Matcher col = COLUMN_HEADER.matcher(h);
            if (lower.startsWith("#separator:")) {
                sep = separatorFromName(h.substring("#separator:".length()));
            } else if (lower.startsWith("#html:")) {
                html = lower.endsWith("true");
            } else if (col.matches()) {
                skip.add(Integer.parseInt(col.group(2)) - 1);
            } else if (!lower.matches("#[a-z ]+:.*")) {
                break; // not a header, just a line that starts with '#'
            }
            pos = end + 1;
        }
        String body = pos < t.length() ? t.substring(pos) : "";
        if (sep == 0) {
            sep = detectSeparator(body);
        }

        boolean first = true;
        for (List<String> record : records(body, sep)) {
            List<String> fields = new ArrayList<>();
            for (int i = 0; i < record.size(); i++) {
                if (!skip.contains(i)) {
                    fields.add(record.get(i));
                }
            }
            if (first) {
                first = false;
                if (fields.size() >= 2 && isHeaderRow(fields.get(0), fields.get(1))) {
                    continue;
                }
            }
            if (fields.size() < 2) {
                continue;
            }
            add(out, fields.get(0), fields.get(1), html);
        }
        return out;
    }

    private static boolean isHeaderRow(String a, String b) {
        String x = a.trim().toLowerCase(Locale.ROOT);
        String y = b.trim().toLowerCase(Locale.ROOT);
        return (x.equals("question") && y.equals("answer")) || (x.equals("front") && y.equals("back"))
                || (x.equals("q") && y.equals("a")) || (x.equals("term") && y.equals("definition"));
    }

    private static char separatorFromName(String name) {
        String n = name.trim();
        switch (n.toLowerCase(Locale.ROOT)) {
            case "tab":
                return '\t';
            case "comma":
                return ',';
            case "semicolon":
                return ';';
            case "pipe":
                return '|';
            case "colon":
                return ':';
            case "space":
                return ' ';
            default:
                return n.isEmpty() ? 0 : n.charAt(0);
        }
    }

    /** The separator found on the most lines: tab first, then semicolon or comma. */
    static char detectSeparator(String body) {
        int tabs = 0;
        int semis = 0;
        int commas = 0;
        int lines = 0;
        for (String line : body.split("\n")) {
            if (line.trim().isEmpty()) {
                continue;
            }
            if (line.indexOf('\t') >= 0) {
                tabs++;
            }
            if (line.indexOf(';') >= 0) {
                semis++;
            }
            if (line.indexOf(',') >= 0) {
                commas++;
            }
            if (++lines >= 200) {
                break;
            }
        }
        if (tabs > 0) {
            return '\t';
        }
        if (semis > commas) {
            return ';';
        }
        return ',';
    }

    /** Splits text into records of fields; a field that starts with a quote may hold separators and newlines. */
    static List<List<String>> records(String s, char sep) {
        List<List<String>> out = new ArrayList<>();
        List<String> rec = new ArrayList<>();
        StringBuilder f = new StringBuilder();
        int i = 0;
        int n = s.length();
        boolean fieldStart = true;
        while (i < n) {
            char ch = s.charAt(i);
            if (fieldStart && ch == '"') {
                i++;
                while (i < n) {
                    char c = s.charAt(i);
                    if (c == '"') {
                        if (i + 1 < n && s.charAt(i + 1) == '"') {
                            f.append('"');
                            i += 2;
                            continue;
                        }
                        i++;
                        break;
                    }
                    f.append(c);
                    i++;
                }
                fieldStart = false;
                // anything between the closing quote and the next separator is kept as-is
                continue;
            }
            if (ch == sep) {
                rec.add(f.toString());
                f.setLength(0);
                fieldStart = true;
                i++;
                continue;
            }
            if (ch == '\n') {
                rec.add(f.toString());
                f.setLength(0);
                addRecord(out, rec);
                rec = new ArrayList<>();
                fieldStart = true;
                i++;
                continue;
            }
            f.append(ch);
            fieldStart = false;
            i++;
        }
        rec.add(f.toString());
        addRecord(out, rec);
        return out;
    }

    private static void addRecord(List<List<String>> out, List<String> rec) {
        for (String f : rec) {
            if (!f.trim().isEmpty()) {
                out.add(rec);
                return;
            }
        }
    }

    // ------------------------------------------------------------------ cleaning

    private static void add(List<Entry> out, String question, String answer, boolean html) {
        String q = clean(question, html, true);
        String a = clean(answer, html, false);
        List<String> answers = Answers.split(a);
        if (q.isEmpty() || answers.isEmpty()) {
            return;
        }
        out.add(new Entry(q, answers));
    }

    static String clean(String s, boolean html, boolean keepLines) {
        String t = s;
        if (html || HTML_TAG.matcher(t).find() || t.contains("&nbsp;")) {
            t = t.replaceAll("(?i)<\\s*br\\s*/?>", "\n")
                    .replaceAll("(?i)</\\s*(div|p|li|tr)\\s*>", "\n")
                    .replaceAll("<[^>]*>", "")
                    .replace("&nbsp;", " ")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace("&#39;", "'")
                    .replace("&apos;", "'")
                    .replace("&amp;", "&");
        }
        t = t.replaceAll("\\[sound:[^\\]]*\\]", "");
        if (keepLines) {
            StringBuilder b = new StringBuilder();
            for (String line : t.split("\n")) {
                String l = line.replaceAll("[ \\t]+", " ").trim();
                if (!l.isEmpty()) {
                    if (b.length() > 0) {
                        b.append('\n');
                    }
                    b.append(l);
                }
            }
            return b.toString();
        }
        return t.replaceAll("\\s+", " ").trim();
    }

    // ------------------------------------------------------------------ export

    /** Tab-separated, one card per line, with headers that Anki and this app both understand. */
    public static String toTsv(Quiz quiz) {
        StringBuilder b = new StringBuilder("#separator:tab\n#html:false\n");
        for (Card c : quiz.cards) {
            b.append(field(c.question)).append('\t').append(field(Answers.join(c.answers))).append('\n');
        }
        return b.toString();
    }

    private static String field(String s) {
        if (s.indexOf('\t') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('"') >= 0 || s.startsWith("#")) {
            return '"' + s.replace("\"", "\"\"") + '"';
        }
        return s;
    }
}
