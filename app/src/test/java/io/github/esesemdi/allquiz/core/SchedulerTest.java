package io.github.esesemdi.allquiz.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import org.junit.Test;

public class SchedulerTest {

    private static Quiz quiz(int n) {
        Quiz q = new Quiz();
        for (int i = 0; i < n; i++) {
            q.addCard("q" + i, Arrays.asList("a" + i));
        }
        return q;
    }

    @Test
    public void perfectRunTakesTenAnswersPerCard() {
        Quiz q = quiz(7);
        Scheduler s = new Scheduler(new Random(1));
        int asked = 0;
        Card c;
        while ((c = s.next(q)) != null) {
            Scheduler.grade(q, c, true);
            asked++;
            assertTrue("runaway", asked < 1000);
        }
        assertEquals(70, asked);
        assertTrue(q.isComplete());
        assertEquals(1.0, q.progress(), 1e-9);
    }

    @Test
    public void neverTheSameCardTwiceInARowWhileOthersRemain() {
        Quiz q = quiz(3);
        Scheduler s = new Scheduler(new Random(2));
        Random answers = new Random(3);
        Card prev = null;
        Card c;
        int guard = 0;
        while ((c = s.next(q)) != null && guard++ < 5000) {
            int active = q.cards.size() - q.masteredCount();
            if (prev != null && active > 1 && !prev.isMastered()) {
                assertNotEquals(prev.id, c.id);
            }
            Scheduler.grade(q, c, answers.nextInt(4) != 0);
            prev = c;
        }
        assertTrue(q.isComplete());
    }

    @Test
    public void masteredCardsAreNotAsked() {
        Quiz q = quiz(4);
        q.cards.get(0).streak = Scheduler.MASTERY;
        q.cards.get(1).streak = Scheduler.MASTERY;
        Scheduler s = new Scheduler(new Random(4));
        for (int i = 0; i < 200; i++) {
            Card c = s.next(q);
            assertNotNull(c);
            assertFalse(c.isMastered());
        }
    }

    @Test
    public void lastCardKeepsComingUntilDone() {
        Quiz q = quiz(1);
        Scheduler s = new Scheduler(new Random(5));
        for (int i = 0; i < Scheduler.MASTERY; i++) {
            Card c = s.next(q);
            assertNotNull(c);
            Scheduler.grade(q, c, true);
        }
        assertNull(s.next(q));
        assertTrue(q.isComplete());
    }

    @Test
    public void emptyQuizHasNoCards() {
        assertNull(new Scheduler().next(new Quiz()));
        assertFalse(new Quiz().isComplete());
    }

    @Test
    public void wrongAnswerResetsStreakAndRaisesWeight() {
        Quiz q = quiz(1);
        Card c = q.cards.get(0);
        Scheduler.grade(q, c, true);
        Scheduler.grade(q, c, true);
        double before = Scheduler.baseWeight(c);
        Scheduler.grade(q, c, false);
        assertEquals(0, c.streak);
        assertEquals(1, c.misses);
        assertTrue(Scheduler.baseWeight(c) > before);
    }

    @Test
    public void undoRestoresEverything() {
        Quiz q = quiz(2);
        Card c = q.cards.get(0);
        Scheduler.grade(q, c, true);
        Scheduler.grade(q, c, true);
        q.currentCardId = c.id;
        Scheduler.Undo u = Scheduler.grade(q, c, false);
        u.restore();
        assertEquals(2, c.streak);
        assertEquals(2, c.seen);
        assertEquals(0, c.misses);
        assertEquals(2, q.answered);
        assertEquals(2, q.correct);
        assertEquals(c.id, q.currentCardId);
        Scheduler.grade(q, c, true);
        assertEquals(3, c.streak);
    }

    @Test
    public void troubleCardsComeUpMoreOften() {
        Quiz q = quiz(6);
        Card hard = q.cards.get(0);
        Scheduler s = new Scheduler(new Random(6));
        Map<Long, Integer> count = new HashMap<>();
        // the hard card is always missed, the others are always right but kept short of mastery
        for (int i = 0; i < 3000; i++) {
            Card c = s.next(q);
            count.merge(c.id, 1, Integer::sum);
            Scheduler.grade(q, c, c != hard);
            for (Card o : q.cards) {
                if (o.streak >= Scheduler.MASTERY - 1) {
                    o.streak = 3;
                }
            }
        }
        int hardCount = count.get(hard.id);
        for (Card o : q.cards) {
            if (o != hard) {
                assertTrue("hard " + hardCount + " vs " + count.get(o.id), hardCount > 2 * count.get(o.id));
            }
        }
    }

    @Test
    public void newCardsOutweighKnownOnes() {
        Card fresh = new Card();
        Card known = new Card();
        known.seen = 3;
        known.streak = 3;
        known.difficulty = 1.0 * Scheduler.HIT_FACTOR * Scheduler.HIT_FACTOR * Scheduler.HIT_FACTOR;
        assertTrue(Scheduler.baseWeight(fresh) > 2 * Scheduler.baseWeight(known));
    }

    @Test
    public void resetClearsTheRun() {
        Quiz q = quiz(2);
        Scheduler s = new Scheduler(new Random(7));
        for (int i = 0; i < 10; i++) {
            Scheduler.grade(q, s.next(q), true);
        }
        q.resetProgress();
        assertEquals(0, q.answered);
        assertEquals(0.0, q.progress(), 0);
        for (Card c : q.cards) {
            assertTrue(c.isNew());
            assertEquals(0, c.streak);
        }
    }
}
