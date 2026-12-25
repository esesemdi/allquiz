package io.github.esesemdi.allquiz.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class FlowTest {

    private static Quiz quiz(String... questions) {
        Quiz q = new Quiz();
        for (int i = 0; i < questions.length; i++) {
            q.addCard(questions[i], Arrays.asList("Item " + (char) ('a' + i) + " – ON"));
        }
        return q;
    }

    private static Quiz steps(int n) {
        String[] s = new String[n];
        for (int i = 0; i < n; i++) {
            s[i] = "Spin · " + (i + 1);
        }
        return quiz(s);
    }

    @Test
    public void findsChecklistsHoweverTheyAreNumbered() {
        List<Flow> f = Flow.find(quiz("Preflight – internal 1", "Preflight – internal, 2", "Preflight – internal · 3",
                "Spin · 1 of 2\nFirst item", "Spin · 2 of 2\nAfter: x\nIf still burning", "Best glide?"));
        assertEquals(2, f.size());
        assertEquals("Preflight – internal", f.get(0).title);
        assertEquals(3, f.get(0).size());
        assertEquals("Spin", f.get(1).title);
        assertEquals("", f.get(1).condition(0));
        assertEquals("If still burning", f.get(1).condition(1));
    }

    @Test
    public void numbersThatAreNotStepsAreIgnored() {
        assertEquals(0, Flow.find(quiz("Approach · flap 0", "Approach · flap 1", "Approach · flap 2")).size());
        assertEquals(0, Flow.find(quiz("Spin · 2", "Spin · 3")).size());
        assertEquals(0, Flow.find(quiz("Vs (KIAS)", "Vx (KIAS)")).size());
    }

    @Test
    public void chainGrowsThenRunsThenTimer() {
        Quiz q = steps(7);
        Flow f = Flow.find(q).get(0);
        FlowProgress p = q.progressOf(f);
        FlowTrainer t = new FlowTrainer(f, p, true);
        int asked = 0;
        while (t.isLearning()) {
            t.newStepShown();
            t.right(1);
            assertTrue(++asked < 200);
        }
        // 1+2+3+4+5, then steps 4-6 and 4-7
        assertEquals(15 + 3 + 4, asked);
        assertFalse(t.isTimed());
        for (int i = 0; i < 7; i++) {
            t.right(1);
        }
        assertTrue(t.isFinished() && t.wasClean() && p.cleanRun);
        assertEquals(0, p.days.size());
        for (int day = 1; day <= 3; day++) {
            for (int again = 0; again < 2; again++) {
                t.begin();
                assertTrue(t.isTimed());
                for (int i = 0; i < 7; i++) {
                    t.right(day);
                }
            }
            assertEquals(day, p.days.size());
        }
        assertTrue(p.isLearned());
        assertEquals(FlowProgress.MIN_LIMIT_MS, p.limitMs);
    }

    @Test
    public void aMissBacksUpTwoStepsAndSpoilsTheRun() {
        Quiz q = steps(6);
        Flow f = Flow.find(q).get(0);
        FlowTrainer t = new FlowTrainer(f, q.progressOf(f), false);
        t.skipLearning();
        for (int i = 0; i < 4; i++) {
            t.right(1);
        }
        t.missed();
        assertEquals(2, t.position());
        for (int i = 0; i < 4; i++) {
            t.right(1);
        }
        assertTrue(t.isFinished());
        assertFalse(t.wasClean());
        assertEquals(0, t.progress.days.size());
    }

    @Test
    public void aMissWhileLearningRepeatsTheRound() {
        Quiz q = steps(6);
        Flow f = Flow.find(q).get(0);
        FlowTrainer t = new FlowTrainer(f, q.progressOf(f), false);
        t.right(1);
        assertEquals(1, t.progress.learned);
        t.right(1);
        t.missed();
        assertEquals(0, t.position());
        t.right(1);
        t.right(1);
        assertEquals(1, t.progress.learned);
        t.right(1);
        t.right(1);
        assertEquals(2, t.progress.learned);
    }

    @Test
    public void stepWording() {
        List<String> off = Arrays.asList("Magnetos – OFF AND KEY OUT");
        assertTrue(Answers.matchesStep("mags off, key out", off));
        assertFalse(Answers.matchesStep("mags off", off));
        assertTrue(Answers.matchesStep("mixture ICO", Arrays.asList("Mixture – IDLE CUT-OFF")));
        assertTrue(Answers.matchesStep("fuel checked", Arrays.asList("Fuel – CHECK")));
        assertTrue(Answers.matchesStep("cabin secured", Arrays.asList("Cabin – SECURE")));
        assertTrue(Answers.matchesStep("airspeed 70", Arrays.asList("Airspeed – 70 KNOTS")));
        assertFalse(Answers.matchesStep("airspeed 100", Arrays.asList("Airspeed – 105 KNOTS")));
        assertFalse(Answers.matchesStep("fuel pump off", Arrays.asList("Fuel Pump – ON")));
        assertFalse(Answers.matchesStep("carb heat hot", Arrays.asList("Carb Heat – COLD")));
        assertTrue(Answers.matchesStep("throttle open 1/4\"", Arrays.asList("Throttle – OPEN A QUARTER INCH")));
        assertTrue(Answers.matchesStep("nosewheel centered", Arrays.asList("Nose Wheel – CENTERED")));
    }

    @Test
    public void severalStepsInOneBreath() {
        List<List<String>> steps = Arrays.asList(Arrays.asList("Fuel Selector – OFF"),
                Arrays.asList("Mixture – IDLE CUT-OFF"), Arrays.asList("Magnetos – OFF"), Arrays.asList("Master – OFF"));
        assertEquals(3, Answers.spokenSteps(Arrays.asList("fuel selector off mixture idle cutoff mags off"), steps));
        assertEquals(1, Answers.spokenSteps(Arrays.asList("fuel selector off master off"), steps));
        assertEquals(0, Answers.spokenSteps(Arrays.asList("mixture idle cutoff"), steps));
        assertEquals(4, Answers.spokenSteps(Arrays.asList("fuel elector on",
                "fuel selectors off mixture idle cut off max off master off"), steps));
    }
}
