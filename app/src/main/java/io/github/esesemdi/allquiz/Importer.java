package io.github.esesemdi.allquiz;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.BiConsumer;

import io.github.esesemdi.allquiz.core.Quiz;
import io.github.esesemdi.allquiz.core.TextFormat;

/** Getting cards in from files or pasted text, and writing a quiz out to a file. */
final class Importer {
    static final String FORMAT_HELP = "One card per line: the question, then a tab, comma or semicolon, "
            + "then the answer. Separate extra accepted answers with |. Anki text exports and "
            + "Q: / A: lines work too. A line \"## Name\" starts a new quiz, so one file can hold several.";

    private static final int MAX_BYTES = 20 * 1024 * 1024;

    private Importer() {
    }

    /** Asks whether to open a file or paste text; the pasted text goes to {@code onText}. */
    static void choose(Activity a, int fileRequest, BiConsumer<String, String> onText) {
        Ui.dialog(a)
                .setTitle("Import cards")
                .setItems(new CharSequence[]{"From a file", "Paste text"}, (d, which) -> {
                    if (which == 0) {
                        pickFile(a, fileRequest);
                    } else {
                        paste(a, onText);
                    }
                })
                .show();
    }

    static void pickFile(Activity a, int request) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            a.startActivityForResult(i, request);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(a, "No file picker on this phone", Toast.LENGTH_LONG).show();
        }
    }

    private static void paste(Activity a, BiConsumer<String, String> onText) {
        EditText box = Ui.field(a, "Question\tanswer", true);
        box.setMinLines(6);
        box.setMaxLines(12);
        box.setTextSize(15);
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 20);
        wrap.setPadding(p, Ui.dp(a, 8), p, 0);
        wrap.addView(Ui.text(a, FORMAT_HELP, 13, Ui.DIM));
        wrap.addView(box, Ui.marginTop(a, 12));
        Ui.dialog(a)
                .setTitle("Paste cards")
                .setView(wrap)
                .setPositiveButton("Next", (d, w) -> onText.accept(box.getText().toString(), null))
                .setNegativeButton("Cancel", null)
                .show();
    }

    static String read(Context c, Uri uri) throws IOException {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("cannot open");
            }
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[16384];
            int n;
            while ((n = in.read(chunk)) > 0) {
                buf.write(chunk, 0, n);
                if (buf.size() > MAX_BYTES) {
                    throw new IOException("file too large");
                }
            }
            return new String(buf.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** The file's name without its extension, or null. */
    static String baseName(Context c, Uri uri) {
        String name = null;
        try (Cursor cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                name = cur.getString(0);
            }
        } catch (RuntimeException ignored) {
            // some providers do not answer; fall back below
        }
        if (name == null) {
            name = uri.getLastPathSegment();
        }
        if (name == null) {
            return null;
        }
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** Parses text and tells the user when nothing usable was in it. */
    static List<TextFormat.Entry> parseOrComplain(Activity a, String text) {
        List<TextFormat.Entry> cards = TextFormat.parse(text);
        if (cards.isEmpty()) {
            Ui.dialog(a)
                    .setTitle("No cards found")
                    .setMessage(FORMAT_HELP)
                    .setPositiveButton("OK", null)
                    .show();
        }
        return cards;
    }

    /** Parses text that may hold several "## Name" quizzes; complains when there are no cards at all. */
    static List<TextFormat.Section> parsePackOrComplain(Activity a, String text) {
        List<TextFormat.Section> sections = TextFormat.parsePack(text);
        if (sections.isEmpty()) {
            Ui.dialog(a)
                    .setTitle("No cards found")
                    .setMessage(FORMAT_HELP)
                    .setPositiveButton("OK", null)
                    .show();
        }
        return sections;
    }

    static int addAll(Quiz q, List<TextFormat.Entry> entries) {
        for (TextFormat.Entry e : entries) {
            q.addCard(e.question, e.answers);
        }
        return entries.size();
    }

    static void startExport(Activity a, Quiz q, int request) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/tab-separated-values");
        i.putExtra(Intent.EXTRA_TITLE, safeFileName(q.name) + ".tsv");
        try {
            a.startActivityForResult(i, request);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(a, "No file picker on this phone", Toast.LENGTH_LONG).show();
        }
    }

    static boolean write(Context c, Uri uri, Quiz q) {
        try (OutputStream out = c.getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) {
                return false;
            }
            out.write(TextFormat.toTsv(q).getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static String safeFileName(String s) {
        String t = s.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return t.isEmpty() ? "quiz" : t;
    }
}
