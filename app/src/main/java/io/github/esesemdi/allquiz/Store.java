package io.github.esesemdi.allquiz;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.esesemdi.allquiz.core.Card;
import io.github.esesemdi.allquiz.core.FlowProgress;
import io.github.esesemdi.allquiz.core.Quiz;

/** Keeps each quiz as a JSON file in the app's private storage. */
final class Store {
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor();
    private static final Random IDS = new Random();

    private Store() {
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "quizzes");
        if (!d.isDirectory()) {
            d.mkdirs();
        }
        return d;
    }

    private static File file(Context c, String id) {
        return new File(dir(c), id + ".json");
    }

    /** Waits for any write still in progress so a read never sees an older file. */
    private static void flush() {
        try {
            WRITER.submit(() -> {
            }).get();
        } catch (Exception ignored) {
            // nothing pending, or interrupted: read what is there
        }
    }

    static Quiz create(Context c, String name) {
        Quiz q = new Quiz();
        do {
            q.id = Long.toString(System.currentTimeMillis(), 36) + Integer.toString(IDS.nextInt(1 << 20), 36);
        } while (file(c, q.id).exists());
        q.name = name;
        q.created = System.currentTimeMillis();
        return q;
    }

    /** All quizzes, most recently used first. */
    static List<Quiz> all(Context c) {
        flush();
        List<Quiz> out = new ArrayList<>();
        File[] files = dir(c).listFiles((d, n) -> n.endsWith(".json"));
        if (files != null) {
            for (File f : files) {
                Quiz q = read(f);
                if (q != null) {
                    out.add(q);
                }
            }
        }
        out.sort((a, b) -> Long.compare(b.updated, a.updated));
        return out;
    }

    static Quiz load(Context c, String id) {
        if (id == null) {
            return null;
        }
        flush();
        File f = file(c, id);
        return f.isFile() ? read(f) : null;
    }

    static void save(Context c, Quiz q) {
        saveAt(c, q, System.currentTimeMillis());
    }

    /** Saves with a chosen "last used" time, which decides where the quiz sits in the list. */
    static void saveAt(Context c, Quiz q, long time) {
        q.updated = time;
        String json = toJson(q);
        File target = file(c, q.id);
        flush();
        write(target, json);
    }

    /** Saves without making the screen wait; later reads wait for it. */
    static void saveInBackground(Context c, Quiz q) {
        q.updated = System.currentTimeMillis();
        String json = toJson(q);
        File target = file(c, q.id);
        WRITER.execute(() -> write(target, json));
    }

    static void delete(Context c, String id) {
        flush();
        //noinspection ResultOfMethodCallIgnored
        file(c, id).delete();
    }

    // ------------------------------------------------------------------ files

    private static void write(File target, String json) {
        File tmp = new File(target.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            return;
        }
        if (!tmp.renameTo(target)) {
            //noinspection ResultOfMethodCallIgnored
            target.delete();
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(target);
        }
    }

    private static Quiz read(File f) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] data = new byte[(int) f.length()];
            int off = 0;
            while (off < data.length) {
                int n = in.read(data, off, data.length - off);
                if (n < 0) {
                    break;
                }
                off += n;
            }
            return fromJson(new JSONObject(new String(data, 0, off, StandardCharsets.UTF_8)));
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ JSON

    private static String toJson(Quiz q) {
        try {
            JSONObject o = new JSONObject();
            o.put("id", q.id);
            o.put("name", q.name);
            o.put("next", q.nextCardId);
            o.put("turn", q.turn);
            o.put("current", q.currentCardId);
            o.put("answered", q.answered);
            o.put("correct", q.correct);
            o.put("created", q.created);
            o.put("updated", q.updated);
            JSONArray cards = new JSONArray();
            for (Card c : q.cards) {
                JSONObject j = new JSONObject();
                j.put("id", c.id);
                j.put("q", c.question);
                JSONArray a = new JSONArray();
                for (String s : c.answers) {
                    a.put(s);
                }
                j.put("a", a);
                j.put("streak", c.streak);
                j.put("difficulty", c.difficulty);
                j.put("seen", c.seen);
                j.put("misses", c.misses);
                j.put("last", c.lastTurn);
                cards.put(j);
            }
            o.put("cards", cards);
            if (q.timer != null) {
                o.put("timer", q.timer.booleanValue());
            }
            JSONObject flows = new JSONObject();
            for (Map.Entry<String, FlowProgress> e : q.flows.entrySet()) {
                FlowProgress p = e.getValue();
                JSONObject j = new JSONObject();
                j.put("learned", p.learned);
                j.put("size", p.size);
                j.put("clean", p.cleanRun);
                j.put("limit", p.limitMs);
                j.put("first", p.bestFirstMs);
                j.put("days", new JSONArray(p.days));
                flows.put(e.getKey(), j);
            }
            o.put("flows", flows);
            return o.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Quiz fromJson(JSONObject o) {
        Quiz q = new Quiz();
        q.id = o.optString("id");
        q.name = o.optString("name");
        q.nextCardId = o.optLong("next", 1);
        q.turn = o.optLong("turn");
        q.currentCardId = o.optLong("current");
        q.answered = o.optInt("answered");
        q.correct = o.optInt("correct");
        q.created = o.optLong("created");
        q.updated = o.optLong("updated");
        if (o.has("timer")) {
            q.timer = o.optBoolean("timer");
        }
        JSONObject flows = o.optJSONObject("flows");
        if (flows != null) {
            for (Iterator<String> it = flows.keys(); it.hasNext(); ) {
                String title = it.next();
                JSONObject j = flows.optJSONObject(title);
                if (j == null) {
                    continue;
                }
                FlowProgress p = new FlowProgress();
                p.learned = j.optInt("learned");
                p.size = j.optInt("size");
                p.cleanRun = j.optBoolean("clean");
                p.limitMs = j.optLong("limit", FlowProgress.START_LIMIT_MS);
                p.bestFirstMs = j.optLong("first");
                JSONArray days = j.optJSONArray("days");
                for (int i = 0; days != null && i < days.length(); i++) {
                    p.days.add(days.optLong(i));
                }
                q.flows.put(title, p);
            }
        }
        JSONArray cards = o.optJSONArray("cards");
        if (cards != null) {
            for (int i = 0; i < cards.length(); i++) {
                JSONObject j = cards.optJSONObject(i);
                if (j == null) {
                    continue;
                }
                Card c = new Card();
                c.id = j.optLong("id");
                c.question = j.optString("q");
                JSONArray a = j.optJSONArray("a");
                if (a != null) {
                    for (int k = 0; k < a.length(); k++) {
                        c.answers.add(a.optString(k));
                    }
                }
                c.streak = j.optInt("streak");
                c.difficulty = j.optDouble("difficulty", c.difficulty);
                c.seen = j.optInt("seen");
                c.misses = j.optInt("misses");
                c.lastTurn = j.optLong("last", c.lastTurn);
                q.cards.add(c);
                q.nextCardId = Math.max(q.nextCardId, c.id + 1);
            }
        }
        return q;
    }
}
