package io.github.esesemdi.allquiz.core;

/**
 * Runs a checklist from step 1. A right answer moves on, any mistake goes back to step 1, and
 * getting from step 1 to the end is one rep. The timer, when wanted, starts after the first rep.
 */
public final class FlowTrainer {
    public final Flow flow;
    public final FlowProgress progress;
    private final boolean wantsTimer;
    private int pos;

    public FlowTrainer(Flow flow, FlowProgress progress, boolean wantsTimer) {
        this.flow = flow;
        this.progress = progress;
        this.wantsTimer = wantsTimer;
        progress.fit(flow.size());
    }

    public boolean isTimed() {
        return wantsTimer && progress.reps > 0;
    }

    public int position() {
        return pos;
    }

    public Card current() {
        return flow.steps.get(pos);
    }

    /** Back to step 1. */
    public void restart() {
        pos = 0;
    }

    /** The current step was right. Returns true when that finished a rep; the next one is at step 1. */
    public boolean right() {
        if (++pos < flow.size()) {
            return false;
        }
        if (isTimed()) {
            progress.limitMs = Math.max(FlowProgress.MIN_LIMIT_MS, Math.round(progress.limitMs * 0.8));
        }
        progress.reps++;
        pos = 0;
        return true;
    }

    /** Ran out of time: a little more next time. */
    public void tooSlow() {
        progress.limitMs = Math.min(FlowProgress.START_LIMIT_MS, Math.round(progress.limitMs * 1.15));
    }
}
