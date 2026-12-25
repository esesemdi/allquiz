package io.github.esesemdi.allquiz.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An ordered checklist inside a quiz: neighbouring cards whose questions carry the same title and
 * count 1, 2, 3… ("Spin · 1", "Spin · 2"; "Spin, 1" and "Spin · 1 of 7" work too). A second line
 * in the question is a condition that is shown, not asked ("If the engine is running").
 */
public final class Flow {
    public final String title;
    public final List<Card> steps = new ArrayList<>();

    private static final Pattern NUMBERED =
            Pattern.compile("^(.*?[^\\s,·:–—-])[\\s,·:–—-]+(\\d{1,3})(?:\\s+of\\s+\\d{1,3})?$");
    private static final Pattern OLD_CUE = Pattern.compile("^(After: .*|First (item|step))$");

    Flow(String title) {
        this.title = title;
    }

    /** Every checklist in the quiz, in order. */
    public static List<Flow> find(Quiz q) {
        List<Flow> out = new ArrayList<>();
        Flow run = null;
        boolean ordered = false;
        for (Card c : q.cards) {
            Matcher m = NUMBERED.matcher(firstLine(c));
            String title = m.matches() ? m.group(1) : null;
            if (run != null && !run.title.equals(title)) {
                finish(out, run, ordered);
                run = null;
            }
            if (title == null) {
                continue;
            }
            if (run == null) {
                run = new Flow(title);
                ordered = true;
            }
            run.steps.add(c);
            ordered &= Integer.parseInt(m.group(2)) == run.steps.size();
        }
        finish(out, run, ordered);
        return out;
    }

    private static void finish(List<Flow> out, Flow run, boolean ordered) {
        if (run == null || !ordered || run.steps.size() < 2) {
            return;
        }
        for (Flow f : out) {
            if (f.title.equals(run.title)) {
                return; // progress is kept by title, so titles must differ
            }
        }
        out.add(run);
    }

    public static Flow find(Quiz q, String title) {
        for (Flow f : find(q)) {
            if (f.title.equals(title)) {
                return f;
            }
        }
        return null;
    }

    /** The checklist a card belongs to, or null. */
    public static Flow of(List<Flow> flows, Card c) {
        for (Flow f : flows) {
            if (f.steps.contains(c)) {
                return f;
            }
        }
        return null;
    }

    public int size() {
        return steps.size();
    }

    /** The condition shown with a step ("If still burning"), or "". */
    public String condition(int i) {
        String[] lines = steps.get(i).question.split("\n");
        StringBuilder b = new StringBuilder();
        for (int k = 1; k < lines.length; k++) {
            String l = lines[k].trim();
            if (!l.isEmpty() && !OLD_CUE.matcher(l).matches()) {
                b.append(b.length() > 0 ? "\n" : "").append(l);
            }
        }
        return b.toString();
    }

    /** What to show when the step is asked on its own: the step before it instead of its number. */
    public String cue(Card c) {
        int i = steps.indexOf(c);
        String when = condition(i);
        return title + "\n" + (i == 0 ? "First item" : "After: " + steps.get(i - 1).mainAnswer())
                + (when.isEmpty() ? "" : "\n" + when);
    }

    private static String firstLine(Card c) {
        int nl = c.question.indexOf('\n');
        return (nl < 0 ? c.question : c.question.substring(0, nl)).trim();
    }
}
