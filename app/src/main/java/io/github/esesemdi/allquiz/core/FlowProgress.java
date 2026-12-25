package io.github.esesemdi.allquiz.core;

import java.util.ArrayList;
import java.util.List;

/** How far one checklist has been learned. */
public final class FlowProgress {
    public static final int DAYS_NEEDED = 3;
    public static final long START_LIMIT_MS = 6000;
    public static final long MIN_LIMIT_MS = 2500;

    /** Steps the chain has reached, from the top. */
    public int learned;
    /** The number of steps when this was recorded; a changed checklist needs a clean run again. */
    public int size;
    /** Has been said start to finish without a miss. The timer only starts after that. */
    public boolean cleanRun;
    /** Time allowed to start each answer. */
    public long limitMs = START_LIMIT_MS;
    /** Different days (epoch days) with a clean run that counted. */
    public final List<Long> days = new ArrayList<>();
    /** Best time to the first item in a clean timed run, 0 when none. */
    public long bestFirstMs;

    public boolean isLearned() {
        return days.size() >= DAYS_NEEDED;
    }

    void fit(int steps) {
        if (size != steps) {
            learned = Math.min(learned, steps);
            cleanRun = false;
            days.clear();
            size = steps;
        }
    }
}
