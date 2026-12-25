package io.github.esesemdi.allquiz.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class AnswersTest {

    private static List<String> acc(String... a) {
        return Arrays.asList(a);
    }

    @Test
    public void punctuationAmpersandAndFillers() {
        assertTrue(Answers.matches("off and locked", acc("OFF & LOCKED")));
        assertTrue(Answers.matches("off locked", acc("OFF & LOCKED")));
        assertTrue(Answers.matches("heat and defrost off cold", acc("Heat & Defrost – OFF / COLD")));
        assertTrue(Answers.matches("as reqd", acc("AS REQ'D")));
        assertTrue(Answers.matches("Fuel selector, lowest tank.", acc("Fuel Selector – LOWEST TANK")));
        assertFalse(Answers.matches("fuel selector fullest tank", acc("Fuel Selector – LOWEST TANK")));
        assertTrue(Answers.matches("nose wheel and strut checked", acc("Nosewheel & Strut – CHECKED")));
    }

    @Test
    public void numbers() {
        assertTrue(Answers.matches("1000 rpm", acc("1,000 RPM")));
        assertTrue(Answers.matches("one thousand RPM", acc("1,000 RPM")));
        assertTrue(Answers.matches("two thousand", acc("2000")));
        assertTrue(Answers.matches("seventy", acc("70")));
        assertTrue(Answers.matches("one hundred five knots", acc("105")));
        assertTrue(Answers.matches("fifteen hundred", acc("1500")));
        assertTrue(Answers.matches("four point nine", acc("4.9")));
        assertTrue(Answers.matches("fifty sixty nine", acc("50/69")));
        assertTrue(Answers.matches("fifty five", acc("55")));
        assertTrue(Answers.matches("2 thousand", acc("2000")));
        assertTrue(Answers.matches("70 knots", acc("70")));
        assertTrue(Answers.matches("70 kias", acc("70")));
        assertFalse(Answers.matches("71", acc("70")));
        assertFalse(Answers.matches("7 0", acc("70")));
        assertTrue(Answers.matches("50%", acc("50 percent")));
        assertTrue(Answers.matches("below 100 knots", acc("<100 knots")));
    }

    @Test
    public void spokenGuessesAndNearMisses() {
        List<String> want = acc("Magnetos – BOTH", "Mags – BOTH");
        assertEquals("mags both", Answers.matchSpoken(acc("max both", "mags both", "mag both"), want));
        assertEquals("magnetoes both", Answers.matchSpoken(acc("magnetoes both"), want));
        assertNull(Answers.matchSpoken(acc("max both", "magnet both"), want));
        // short words and numbers must be exact
        assertNull(Answers.matchSpoken(acc("on"), acc("off")));
        assertNull(Answers.matchSpoken(acc("throttle 2100 rpm"), acc("Throttle – 2000 RPM")));
        // typed answers get no near-miss allowance
        assertFalse(Answers.matches("magnetoes both", want));
    }

    @Test
    public void keypadFollowsTheMainAnswer() {
        assertEquals(Answers.KEYPAD_NUMBER, Answers.keypad("70"));
        assertEquals(Answers.KEYPAD_NUMBER, Answers.keypad("1,000"));
        assertEquals(Answers.KEYPAD_DECIMAL, Answers.keypad("1.68"));
        assertEquals(Answers.KEYPAD_PHONE, Answers.keypad("175/50"));
        assertEquals(Answers.KEYPAD_PHONE, Answers.keypad("4.9-5.1"));
        assertEquals(Answers.KEYPAD_TEXT, Answers.keypad("70 KIAS"));
        assertEquals(Answers.KEYPAD_TEXT, Answers.keypad("Paris"));
    }

    @Test
    public void onlyFillerStillCounts() {
        assertTrue(Answers.matches("A", acc("a")));
        assertFalse(Answers.matches("the", acc("a")));
    }

    @Test
    public void vocabularySkipsNumbers() {
        Quiz q = new Quiz();
        q.addCard("x", acc("Mixture – RICH", "mixture rich"));
        q.addCard("y", acc("Throttle – 2000 RPM"));
        List<String> v = Answers.vocabulary(q, 10);
        assertEquals("mixture", v.get(0));
        assertTrue(v.contains("rpm"));
        assertFalse(v.contains("2000"));
    }

    @Test
    public void packSplitsIntoQuizzes() {
        String t = "## Red · Spin\nfirst\tPower – IDLE\n\n## Empty\n\n## Yellow · Vacuum\nq1\ta1\nq2\ta2\n";
        List<TextFormat.Section> s = TextFormat.parsePack(t);
        assertEquals(2, s.size());
        assertEquals("Red · Spin", s.get(0).name);
        assertEquals(1, s.get(0).entries.size());
        assertEquals("Yellow · Vacuum", s.get(1).name);
        assertEquals(3, TextFormat.countCards(s));
        List<TextFormat.Section> plain = TextFormat.parsePack("Hund\tdog\n");
        assertEquals(1, plain.size());
        assertNull(plain.get(0).name);
    }
}
