package io.github.esesemdi.allquiz;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import io.github.esesemdi.allquiz.core.Quiz;
import io.github.esesemdi.allquiz.core.TextFormat;

/** The list of quizzes, with New quiz and Import at the bottom. */
public class MainActivity extends Activity {
    private static final int REQ_IMPORT = 1;

    private final List<Quiz> quizzes = new ArrayList<>();
    private QuizAdapter adapter;
    private TextView empty;
    /** Random timed checklists; there once two can be said without a miss. */
    private TextView drill;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.root(this);

        TextView title = Ui.bold(Ui.text(this, getString(R.string.app_name), 26, Ui.FG));
        title.setPadding(Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 10));
        root.addView(title);

        FrameLayout middle = new FrameLayout(this);
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(this, 8));
        adapter = new QuizAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> open(quizzes.get(pos), false));
        middle.addView(list);
        empty = Ui.text(this, "No quizzes yet.\nMake one or import a file.", 16, Ui.DIM);
        empty.setGravity(Gravity.CENTER);
        middle.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(middle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        drill = Ui.button(this, "", false);
        drill.setOnClickListener(v -> startActivity(new Intent(this, FlowActivity.class)
                .putExtra(FlowActivity.EXTRA_DRILL, true)));
        LinearLayout.LayoutParams dlp = Ui.marginTop(this, 8);
        dlp.leftMargin = Ui.dp(this, 16);
        dlp.rightMargin = Ui.dp(this, 16);
        root.addView(drill, dlp);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        int p = Ui.dp(this, 16);
        buttons.setPadding(p, Ui.dp(this, 8), p, p);
        TextView make = Ui.button(this, "New quiz", true);
        make.setOnClickListener(v -> askName());
        TextView imp = Ui.button(this, "Import", false);
        imp.setOnClickListener(v -> Importer.choose(this, REQ_IMPORT, this::confirmImport));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        buttons.addView(make, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = Ui.dp(this, 12);
        buttons.addView(imp, lp2);
        root.addView(buttons);

        setContentView(root);
        if (state == null) {
            handleShared(getIntent());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleShared(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        quizzes.clear();
        quizzes.addAll(Store.all(this));
        adapter.notifyDataSetChanged();
        empty.setVisibility(quizzes.isEmpty() ? View.VISIBLE : View.GONE);
        int ready = FlowActivity.readyCount(quizzes);
        drill.setText("Emergency drill \u00B7 " + ready);
        drill.setVisibility(ready >= 2 ? View.VISIBLE : View.GONE);
    }

    private void open(Quiz q, boolean addFirstCard) {
        Intent i = new Intent(this, QuizActivity.class);
        i.putExtra(QuizActivity.EXTRA_ID, q.id);
        i.putExtra(QuizActivity.EXTRA_ADD_FIRST, addFirstCard);
        startActivity(i);
    }

    private void askName() {
        EditText name = Ui.field(this, "Quiz name", false);
        Ui.dialog(this)
                .setTitle("New quiz")
                .setView(padded(name))
                .setPositiveButton("Create", (d, w) -> {
                    String n = name.getText().toString().trim();
                    Quiz q = Store.create(this, n.isEmpty() ? "Untitled quiz" : n);
                    Store.save(this, q);
                    open(q, true);
                })
                .setNegativeButton("Cancel", null)
                .show();
        name.requestFocus();
    }

    private View padded(View v) {
        FrameLayout f = new FrameLayout(this);
        int p = Ui.dp(this, 20);
        f.setPadding(p, Ui.dp(this, 8), p, 0);
        f.addView(v);
        return f;
    }

    // ------------------------------------------------------------------ import

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQ_IMPORT && result == RESULT_OK && data != null && data.getData() != null) {
            importUri(data.getData());
        }
    }

    private void importUri(Uri uri) {
        try {
            confirmImport(Importer.read(this, uri), Importer.baseName(this, uri));
        } catch (IOException | SecurityException e) {
            Toast.makeText(this, "Could not read that file", Toast.LENGTH_LONG).show();
        }
    }

    /** Shows how many cards were found and asks for the new quiz's name (or confirms a pack of quizzes). */
    private void confirmImport(String text, String suggestedName) {
        List<TextFormat.Section> sections = Importer.parsePackOrComplain(this, text);
        if (sections.isEmpty()) {
            return;
        }
        if (sections.size() > 1) {
            confirmPack(sections);
            return;
        }
        List<TextFormat.Entry> cards = sections.get(0).entries;
        if (sections.get(0).name != null) {
            suggestedName = sections.get(0).name;
        }
        EditText name = Ui.field(this, "Quiz name", false);
        name.setText(TextUtils.isEmpty(suggestedName) ? "Imported quiz" : suggestedName);
        name.setSelectAllOnFocus(true);
        Ui.dialog(this)
                .setTitle("Import " + Ui.plural(cards.size(), "card", "cards"))
                .setView(padded(name))
                .setPositiveButton("Import", (d, w) -> {
                    String n = name.getText().toString().trim();
                    Quiz q = Store.create(this, n.isEmpty() ? "Imported quiz" : n);
                    Importer.addAll(q, cards);
                    Store.save(this, q);
                    open(q, false);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** A file with several "## Name" sections becomes one quiz per section, listed in file order. */
    private void confirmPack(List<TextFormat.Section> sections) {
        StringBuilder names = new StringBuilder();
        int shown = 0;
        for (TextFormat.Section s : sections) {
            if (shown == 14) {
                names.append("\u2026 and ").append(sections.size() - shown).append(" more");
                break;
            }
            names.append(s.name == null ? "Imported quiz" : s.name).append("  \u00B7  ")
                    .append(s.entries.size()).append('\n');
            shown++;
        }
        int same = 0;
        for (TextFormat.Section s : sections) {
            same += named(s.name).isEmpty() ? 0 : 1;
        }
        String message = Ui.plural(TextFormat.countCards(sections), "card", "cards") + " in all\n\n"
                + names.toString().trim();
        android.app.AlertDialog.Builder b = Ui.dialog(this)
                .setTitle("Import " + sections.size() + " quizzes?")
                .setNegativeButton("Cancel", null);
        if (same == 0) {
            b.setMessage(message).setPositiveButton("Import", (d, w) -> importPack(sections, false));
        } else {
            b.setMessage(same + " of these names are already in your list. Replace swaps in the new cards and "
                            + "starts those quizzes from zero.\n\n" + message)
                    .setPositiveButton("Replace", (d, w) -> importPack(sections, true))
                    .setNeutralButton("Keep both", (d, w) -> importPack(sections, false));
        }
        b.show();
    }

    private List<Quiz> named(String name) {
        List<Quiz> out = new ArrayList<>();
        for (Quiz q : Store.all(this)) {
            if (q.name.equals(name)) {
                out.add(q);
            }
        }
        return out;
    }

    private void importPack(List<TextFormat.Section> sections, boolean replace) {
        long now = System.currentTimeMillis();
        for (int i = 0; i < sections.size(); i++) {
            TextFormat.Section s = sections.get(i);
            List<Quiz> old = replace ? named(s.name) : new ArrayList<>();
            Quiz q = Store.create(this, s.name == null ? "Imported quiz" : s.name);
            Importer.addAll(q, s.entries);
            // the first section ends up at the top of the list
            Store.saveAt(this, q, now - i);
            for (Quiz o : old) {
                Store.delete(this, o.id);
            }
        }
        onResume();
        Toast.makeText(this, "Imported " + sections.size() + " quizzes", Toast.LENGTH_LONG).show();
    }

    /** A file or text shared to the app, or a file opened with it. */
    @SuppressWarnings("deprecation")
    private void handleShared(Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (Intent.ACTION_VIEW.equals(action) && intent.getData() != null) {
            importUri(intent.getData());
        } else if (Intent.ACTION_SEND.equals(action)) {
            Uri stream = Build.VERSION.SDK_INT >= 33
                    ? intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class)
                    : (Uri) intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (stream != null) {
                importUri(stream);
            } else {
                CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
                if (text != null) {
                    confirmImport(text.toString(), intent.getStringExtra(Intent.EXTRA_SUBJECT));
                }
            }
        }
        intent.setAction(null);
    }

    // ------------------------------------------------------------------ list rows

    private final class QuizAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return quizzes.size();
        }

        @Override
        public Object getItem(int position) {
            return quizzes.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convert, ViewGroup parent) {
            Row row = convert instanceof Row ? (Row) convert : new Row();
            row.bind(quizzes.get(position));
            return row;
        }
    }

    private final class Row extends LinearLayout {
        final TextView name;
        final TextView detail;
        final Bar bar;

        Row() {
            super(MainActivity.this);
            setOrientation(VERTICAL);
            int p = Ui.dp(getContext(), 20);
            setPadding(p, Ui.dp(getContext(), 14), p, Ui.dp(getContext(), 14));
            name = Ui.text(getContext(), "", 19, Ui.FG);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            addView(name);
            detail = Ui.text(getContext(), "", 14, Ui.DIM);
            addView(detail, Ui.marginTop(getContext(), 2));
            bar = new Bar(getContext(), 3);
            addView(bar, Ui.marginTop(getContext(), 10));
        }

        void bind(Quiz q) {
            name.setText(q.name);
            int n = q.cards.size();
            int done = q.masteredCount();
            String d = Ui.plural(n, "card", "cards");
            if (q.isComplete()) {
                d += " · all mastered";
            } else if (q.hasProgress()) {
                d += " · " + done + " mastered";
            }
            detail.setText(d);
            bar.set(q.progress(), q.isComplete());
            bar.setVisibility(q.hasProgress() ? VISIBLE : INVISIBLE);
        }
    }
}
