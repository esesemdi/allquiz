package io.github.esesemdi.allquiz.core;

/** Practice record of one checklist. */
public final class FlowProgress {
    public static final long START_LIMIT_MS = 6000;
    public static final long MIN_LIMIT_MS = 2500;

    /** Passes from step 1 to the end without a mistake. */
    public int reps;
    /** The number of steps when this was recorded; a changed checklist starts from zero. */
    public int size;
    /** Time allowed to start each answer in a timed checklist. */
    public long limitMs = START_LIMIT_MS;

    void fit(int steps) {
        if (size != steps) {
            reps = 0;
            limitMs = START_LIMIT_MS;
            size = steps;
        }
    }
}
