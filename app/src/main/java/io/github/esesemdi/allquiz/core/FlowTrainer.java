package io.github.esesemdi.allquiz.core;

/**
 * Teaches a checklist as a chain. New steps are added one at a time and said from the start of
 * the current block (blocks of about five, each led in by the two steps before it), so every step
 * is triggered by the one before. Then come full runs from the top: the first clean one unlocks
 * the timer, and each clean timed run shortens it.
 *
 * <p>A miss goes back two steps and carries on from there; the round then has to be repeated
 * (while learning) or doesn't count (full runs).
 */
public final class FlowTrainer {
    static final int BLOCK = 5;
    static final int LEAD_IN = 2;
    static final int BACK_UP = 2;

    public final Flow flow;
    public final FlowProgress progress;
    private final boolean wantsTimer;

    private boolean learning;
    private boolean timed;
    private int start;
    private int end;
    private int pos;
    private boolean clean;
    private boolean showNew;
    private boolean finished;
    private int misses;
    private boolean cleanBeforeMiss;

    public FlowTrainer(Flow flow, FlowProgress progress, boolean wantsTimer) {
        this.flow = flow;
        this.progress = progress;
        this.wantsTimer = wantsTimer;
        progress.fit(flow.size());
        begin();
    }

    /** Starts the next round: a longer chain while learning, otherwise a run from the top. */
    public void begin() {
        learning = progress.learned < flow.size();
        timed = !learning && wantsTimer && progress.cleanRun;
        end = learning ? progress.learned : flow.size() - 1;
        start = learning ? Math.max(0, blockStart(progress.learned, flow.size()) - LEAD_IN) : 0;
        showNew = learning;
        startRound();
    }

    private void startRound() {
        pos = start;
        clean = true;
        finished = false;
        misses = 0;
    }

    /** "I know this one": go straight to full runs. */
    public void skipLearning() {
        progress.learned = flow.size();
        begin();
    }

    static int blockStart(int step, int size) {
        int s = step / BLOCK * BLOCK;
        // a single leftover step joins the block before it
        return s > 0 && s == size - 1 ? s - BLOCK : s;
    }

    public boolean isLearning() {
        return learning;
    }

    public boolean isTimed() {
        return timed;
    }

    /** True once a full run has ended; learning rounds roll into each other. */
    public boolean isFinished() {
        return finished;
    }

    public boolean wasClean() {
        return clean;
    }

    public int misses() {
        return misses;
    }

    public int position() {
        return pos;
    }

    /** First and last step of the round. */
    public int roundStart() {
        return start;
    }

    public int roundEnd() {
        return end;
    }

    public Card current() {
        return flow.steps.get(pos);
    }

    /** The step to show before this round, or -1. Showing it is cleared by {@link #newStepShown()}. */
    public int newStep() {
        return showNew ? end : -1;
    }

    public void newStepShown() {
        showNew = false;
    }

    /**
     * The current step was right.
     *
     * @param today epoch day, so that runs on different days can be told apart
     */
    public void right(long today) {
        if (finished) {
            return;
        }
        if (pos < end) {
            pos++;
            return;
        }
        if (learning) {
            if (clean) {
                progress.learned++;
                begin();
            } else {
                startRound();
            }
            return;
        }
        finished = true;
        if (clean) {
            // the very first clean run opens the timer; only timed runs count when there is one
            if (timed || !wantsTimer) {
                if (!progress.isLearned() && !progress.days.contains(today)) {
                    progress.days.add(today);
                }
            }
            if (timed) {
                progress.limitMs = Math.max(FlowProgress.MIN_LIMIT_MS, Math.round(progress.limitMs * 0.8));
            }
            progress.cleanRun = true;
        } else if (timed) {
            progress.limitMs = Math.min(FlowProgress.START_LIMIT_MS, Math.round(progress.limitMs * 1.15));
        }
    }

    /** The current step was wrong or too late: go back two steps. */
    public void missed() {
        if (finished) {
            return;
        }
        cleanBeforeMiss = clean;
        clean = false;
        misses++;
        pos = Math.max(start, pos - BACK_UP);
    }

    /** Takes the last miss back ("I was right"); the caller then reports the step as right. */
    public void undoMiss(int missedAt) {
        clean = cleanBeforeMiss;
        misses--;
        pos = missedAt;
    }
}
