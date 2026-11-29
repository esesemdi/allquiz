package io.github.esesemdi.allquiz.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Picks the next card at random, weighted so that new and badly recalled cards come up more.
 *
 * <p>Each unfinished card gets a weight:
 * <ul>
 *   <li>a new card starts at {@link #NEW_WEIGHT};</li>
 *   <li>after that the card's difficulty is used: every miss raises it, every correct answer
 *       lowers it, so cards you keep getting wrong come back much more often;</li>
 *   <li>the weight shrinks as the streak grows, so a card at 8 in a row comes up less than one
 *       at 0;</li>
 *   <li>the card just asked is never asked again straight away (unless it is the last one left),
 *       and the few before it are held back a little so a missed card returns after a short gap
 *       rather than immediately.</li>
 * </ul>
 * Cards with a streak of {@link #MASTERY} are finished and no longer asked. The quiz is over
 * when every card is finished.
 */
public final class Scheduler {
    public static final int MASTERY = 10;
    public static final double START_DIFFICULTY = 1.0;

    static final double NEW_WEIGHT = 2.0;
    static final double MIN_DIFFICULTY = 0.4;
    static final double MAX_DIFFICULTY = 6.0;
    static final double MISS_PENALTY = 1.5;
    static final double HIT_FACTOR = 0.8;
    /** Weight multiplier for cards asked within the last few turns. */
    static final double RECENT_FACTOR = 0.15;
    static final int RECENT_GAP = 3;

    private final Random random;

    public Scheduler() {
        this(new Random());
    }

    public Scheduler(Random random) {
        this.random = random;
    }

    /** The relative chance of a card being picked, ignoring how recently it was asked. */
    public static double baseWeight(Card c) {
        if (c.isMastered()) {
            return 0;
        }
        double w = c.isNew() ? NEW_WEIGHT : c.difficulty;
        return w * (MASTERY - c.streak + 2.0) / (MASTERY + 2.0);
    }

    /**
     * Picks the next card, marks it as asked on this turn and remembers it as the current card.
     * Returns null when every card is finished (or there are none).
     */
    public Card next(Quiz q) {
        List<Card> active = new ArrayList<>();
        for (Card c : q.cards) {
            if (!c.isMastered()) {
                active.add(c);
            }
        }
        if (active.isEmpty()) {
            q.currentCardId = 0;
            return null;
        }
        Card pick;
        if (active.size() == 1) {
            pick = active.get(0);
        } else {
            int gap = Math.min(RECENT_GAP, active.size() - 1);
            double[] w = new double[active.size()];
            double total = 0;
            for (int i = 0; i < w.length; i++) {
                Card c = active.get(i);
                long since = q.turn - c.lastTurn;
                double weight = baseWeight(c);
                if (since <= 1) {
                    weight = 0;
                } else if (since <= gap) {
                    weight *= RECENT_FACTOR;
                }
                w[i] = weight;
                total += weight;
            }
            pick = null;
            if (total > 0) {
                double r = random.nextDouble() * total;
                for (int i = 0; i < w.length; i++) {
                    r -= w[i];
                    if (r < 0 && w[i] > 0) {
                        pick = active.get(i);
                        break;
                    }
                }
            }
            if (pick == null) {
                // rounding at the very end of the range: take the last card that had any weight
                for (int i = w.length - 1; i >= 0; i--) {
                    if (w[i] > 0) {
                        pick = active.get(i);
                        break;
                    }
                }
            }
            if (pick == null) {
                pick = active.get(random.nextInt(active.size()));
            }
        }
        pick.lastTurn = q.turn;
        q.turn++;
        q.currentCardId = pick.id;
        return pick;
    }

    /** Records an answer. The returned snapshot can undo it (for "I was right"). */
    public static Undo grade(Quiz q, Card c, boolean correct) {
        Undo u = new Undo(q, c);
        c.seen++;
        q.answered++;
        if (correct) {
            c.streak++;
            c.difficulty = Math.max(MIN_DIFFICULTY, c.difficulty * HIT_FACTOR);
            q.correct++;
        } else {
            c.streak = 0;
            c.misses++;
            c.difficulty = Math.min(MAX_DIFFICULTY, c.difficulty + MISS_PENALTY);
        }
        q.currentCardId = 0;
        return u;
    }

    /** The state of a card and its quiz just before an answer was graded. */
    public static final class Undo {
        private final Quiz quiz;
        private final Card card;
        private final int streak;
        private final double difficulty;
        private final int seen;
        private final int misses;
        private final int answered;
        private final int correct;
        private final long currentCardId;

        Undo(Quiz q, Card c) {
            quiz = q;
            card = c;
            streak = c.streak;
            difficulty = c.difficulty;
            seen = c.seen;
            misses = c.misses;
            answered = q.answered;
            correct = q.correct;
            currentCardId = q.currentCardId;
        }

        public void restore() {
            card.streak = streak;
            card.difficulty = difficulty;
            card.seen = seen;
            card.misses = misses;
            quiz.answered = answered;
            quiz.correct = correct;
            quiz.currentCardId = currentCardId;
        }
    }
}
