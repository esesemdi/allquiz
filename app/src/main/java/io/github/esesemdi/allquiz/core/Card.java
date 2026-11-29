package io.github.esesemdi.allquiz.core;

import java.util.ArrayList;
import java.util.List;

/** One question with one or more accepted answers, plus its learning state. */
public final class Card {
    public long id;
    public String question = "";
    /** The first answer is the one shown; any of them is accepted. */
    public final List<String> answers = new ArrayList<>();

    /** Correct answers in a row. The card is done at {@link Scheduler#MASTERY}. */
    public int streak;
    /** How hard the card has proved: higher means it is asked more often. */
    public double difficulty = Scheduler.START_DIFFICULTY;
    /** Times asked and graded. */
    public int seen;
    /** Times answered wrong. */
    public int misses;
    /** The quiz turn on which the card was last asked. */
    public long lastTurn = -1000;

    public boolean isMastered() {
        return streak >= Scheduler.MASTERY;
    }

    public boolean isNew() {
        return seen == 0;
    }

    public String mainAnswer() {
        return answers.isEmpty() ? "" : answers.get(0);
    }

    public void setAnswers(List<String> list) {
        answers.clear();
        for (String a : list) {
            if (a != null && !a.trim().isEmpty()) {
                answers.add(a.trim());
            }
        }
    }

    public void resetProgress() {
        streak = 0;
        difficulty = Scheduler.START_DIFFICULTY;
        seen = 0;
        misses = 0;
        lastTurn = -1000;
    }
}
