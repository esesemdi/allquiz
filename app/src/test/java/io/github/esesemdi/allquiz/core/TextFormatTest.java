package io.github.esesemdi.allquiz.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class TextFormatTest {

    @Test
    public void tabSeparated() {
        List<TextFormat.Entry> e = TextFormat.parse("Capital of France\tParis\nTwo plus two\t4\n\n");
        assertEquals(2, e.size());
        assertEquals("Capital of France", e.get(0).question);
        assertEquals(Arrays.asList("Paris"), e.get(0).answers);
        assertEquals("4", e.get(1).answers.get(0));
    }

    @Test
    public void csvWithQuotesAndHeaderRow() {
        String csv = "Question,Answer\r\n\"Rule of thumb, short\",\"Yes, \"\"really\"\"\"\r\nplain,one\r\n";
        List<TextFormat.Entry> e = TextFormat.parse(csv);
        assertEquals(2, e.size());
        assertEquals("Rule of thumb, short", e.get(0).question);
        assertEquals("Yes, \"really\"", e.get(0).answers.get(0));
        assertEquals("plain", e.get(1).question);
    }

    @Test
    public void quotedFieldMaySpanLines() {
        List<TextFormat.Entry> e = TextFormat.parse("\"line one\nline two\"\tanswer\nnext\tx");
        assertEquals(2, e.size());
        assertEquals("line one\nline two", e.get(0).question);
    }

    @Test
    public void semicolonsWhenTheyAreTheSeparator() {
        List<TextFormat.Entry> e = TextFormat.parse("Hund;dog\nKatze;cat\nein, zwei;one, two\n");
        assertEquals(3, e.size());
        assertEquals("ein, zwei", e.get(2).question);
        assertEquals("one, two", e.get(2).answers.get(0));
    }

    @Test
    public void ankiExportWithHeadersAndHtml() {
        String anki = "#separator:tab\n#html:true\n#guid column:1\n#notetype column:2\n#deck column:3\n#tags column:6\n"
                + "abc123\tBasic\tPPL\tWhat is V<sub>NE</sub>?<br>Give the name\tNever exceed&nbsp;speed\tair_law\n";
        List<TextFormat.Entry> e = TextFormat.parse(anki);
        assertEquals(1, e.size());
        assertEquals("What is VNE?\nGive the name", e.get(0).question);
        assertEquals("Never exceed speed", e.get(0).answers.get(0));
    }

    @Test
    public void alternativesWithPipe() {
        List<TextFormat.Entry> e = TextFormat.parse("Colour?\tcolour | color\n");
        assertEquals(Arrays.asList("colour", "color"), e.get(0).answers);
    }

    @Test
    public void questionAnswerBlocks() {
        String t = "Q: What is the squawk for radio failure?\nA: 7600\n\nQ: Emergency squawk\nA: 7700\n";
        List<TextFormat.Entry> e = TextFormat.parse(t);
        assertEquals(2, e.size());
        assertEquals("What is the squawk for radio failure?", e.get(0).question);
        assertEquals("7700", e.get(1).answers.get(0));
    }

    @Test
    public void linesWithoutAnAnswerAreSkipped() {
        List<TextFormat.Entry> e = TextFormat.parse("just a line\nq\ta\n\t\nonly question\t\n");
        assertEquals(1, e.size());
    }

    @Test
    public void exportRoundTrips() {
        Quiz q = new Quiz();
        q.addCard("#1 \"quoted\"\twith tab", Arrays.asList("a", "b"));
        q.addCard("multi\nline", Arrays.asList("x"));
        q.addCard("plain", Arrays.asList("y, z"));
        List<TextFormat.Entry> e = TextFormat.parse(TextFormat.toTsv(q));
        assertEquals(3, e.size());
        assertEquals("#1 \"quoted\" with tab", e.get(0).question);
        assertEquals(Arrays.asList("a", "b"), e.get(0).answers);
        assertEquals("multi\nline", e.get(1).question);
        assertEquals("y, z", e.get(2).answers.get(0));
    }

    @Test
    public void answerMatching() {
        List<String> acc = Arrays.asList("Paris", "Paname");
        assertTrue(Answers.matches("  paris. ", acc));
        assertTrue(Answers.matches("PANAME", acc));
        assertFalse(Answers.matches("", acc));
        assertFalse(Answers.matches("Pari", acc));
        assertTrue(Answers.matches("don’t  stop", Arrays.asList("Don't stop")));
        assertFalse(Answers.matches("schon", Arrays.asList("schön")));
        assertTrue(Answers.matches("U.S.", Arrays.asList("u.s")));
    }
}
