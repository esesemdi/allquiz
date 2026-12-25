package io.github.esesemdi.allquiz;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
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
import android.widget.PopupMenu;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.List;

import io.github.esesemdi.allquiz.core.Answers;
import io.github.esesemdi.allquiz.core.Card;
import io.github.esesemdi.allquiz.core.Flow;
import io.github.esesemdi.allquiz.core.FlowProgress;
import io.github.esesemdi.allquiz.core.Quiz;
import io.github.esesemdi.allquiz.core.Scheduler;
import io.github.esesemdi.allquiz.core.TextFormat;

/** One quiz: Play, Add card, and the list of its cards. */
public class QuizActivity extends Activity {
    static final String EXTRA_ID = "quiz";
    static final String EXTRA_ADD_FIRST = "addFirst";
    private static final int REQ_IMPORT = 1;
    private static final int REQ_EXPORT = 2;

    private Quiz quiz;
    private String quizId;
    private TextView title;
    private TextView summary;
    private Bar bar;
    private TextView play;
    private LinearLayout flowBox;
    private TextView cardsHeading;
    private TextView empty;
    private final CardAdapter adapter = new CardAdapter();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        quizId = getIntent().getStringExtra(EXTRA_ID);
        quiz = Store.load(this, quizId);
        if (quiz == null) {
            finish();
            return;
        }
        LinearLayout root = Ui.root(this);
        TextView more = Ui.iconButton(this, "⋮");
        more.setContentDescription("More");
        more.setOnClickListener(this::showMenu);
        LinearLayout top = Ui.topBar(this, quiz.name, more);
        title = top.findViewWithTag("title");
        title.setOnClickListener(v -> rename());
        root.addView(top);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        header.setPadding(p, Ui.dp(this, 4), p, 0);
        summary = Ui.text(this, "", 15, Ui.DIM);
        header.addView(summary);
        bar = new Bar(this, 4);
        header.addView(bar, Ui.marginTop(this, 10));
        play = Ui.button(this, "Play", true);
        play.setOnClickListener(v -> play());
        flowBox = new LinearLayout(this);
        flowBox.setOrientation(LinearLayout.VERTICAL);
        header.addView(flowBox, Ui.matchWrap());
        header.addView(play, Ui.marginTop(this, 18));
        TextView add = Ui.button(this, "+ Add card", false);
        add.setOnClickListener(v -> addCard());
        header.addView(add, Ui.marginTop(this, 10));
        cardsHeading = Ui.heading(this, "Cards");
        header.addView(cardsHeading);
        empty = Ui.text(this, "No cards yet.", 15, Ui.DIM);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, Ui.dp(this, 24), 0, 0);
        header.addView(empty);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(this, 16));
        list.addHeaderView(header, null, false);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, v, pos, id) -> {
            Object item = parent.getItemAtPosition(pos);
            if (item instanceof Card) {
                editCard(((Card) item).id);
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        if (state == null && getIntent().getBooleanExtra(EXTRA_ADD_FIRST, false)) {
            addCard();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Quiz fresh = Store.load(this, quizId);
        if (fresh == null) {
            finish();
            return;
        }
        quiz = fresh;
        refresh();
    }

    private void refresh() {
        title.setText(quiz.name);
        int n = quiz.cards.size();
        int done = quiz.masteredCount();
        String s = Ui.plural(n, "card", "cards");
        if (quiz.isComplete()) {
            s += " · all mastered";
        } else if (quiz.hasProgress()) {
            s += " · " + done + " mastered · " + Math.round(quiz.progress() * 100) + "%";
        }
        summary.setText(s);
        bar.set(quiz.progress(), quiz.isComplete());
        bar.setVisibility(quiz.hasProgress() ? View.VISIBLE : View.GONE);
        List<Flow> flows = Flow.find(quiz);
        String mode = flows.isEmpty() ? "" : " random cards";
        play.setText((quiz.isComplete() ? "Play again" : quiz.hasProgress() ? "Continue" : "Play") + mode);
        showFlows(flows);
        Ui.setEnabled(play, n > 0);
        cardsHeading.setText(("Cards · " + n).toUpperCase());
        empty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }

    /** The checklists in this quiz, each opening flow mode, and the timer switch. */
    private void showFlows(List<Flow> flows) {
        flowBox.removeAllViews();
        if (flows.isEmpty()) {
            return;
        }
        flowBox.addView(Ui.heading(this, "In order"));
        for (Flow f : flows) {
            FlowProgress p = quiz.progressOf(f);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 12));
            row.setContentDescription("Flow: " + f.title);
            row.addView(Ui.text(this, f.title, 18, Ui.FG));
            row.addView(Ui.text(this, describe(f, p), 14, p.isLearned() ? Ui.GOOD : Ui.DIM),
                    Ui.marginTop(this, 2));
            row.setOnClickListener(v -> {
                Intent i = new Intent(this, FlowActivity.class);
                i.putExtra(EXTRA_ID, quiz.id);
                i.putExtra(FlowActivity.EXTRA_FLOW, f.title);
                startActivity(i);
            });
            flowBox.addView(row, Ui.matchWrap());
        }
        Switch timer = new Switch(this);
        timer.setText("Timer");
        timer.setTextSize(16);
        timer.setTextColor(Ui.FG);
        timer.setChecked(quiz.timerOn());
        timer.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        timer.setOnCheckedChangeListener((v, on) -> {
            quiz.timer = on;
            Store.save(this, quiz);
            v.post(this::refresh);
        });
        flowBox.addView(timer, Ui.matchWrap());
    }

    private String describe(Flow f, FlowProgress p) {
        String steps = Ui.plural(f.size(), "step", "steps");
        if (p.isLearned()) {
            return steps + " \u00B7 learned";
        }
        if (p.learned == 0) {
            return steps;
        }
        if (p.learned < f.size()) {
            return p.learned + " of " + steps + " so far";
        }
        if (!p.cleanRun) {
            return steps + " \u00B7 full runs";
        }
        return steps + " \u00B7 " + (quiz.timerOn() ? "timed \u00B7 " : "") + "clean on " + p.days.size() + " of "
                + FlowProgress.DAYS_NEEDED + " days";
    }

    private void play() {
        if (quiz.cards.isEmpty()) {
            return;
        }
        if (quiz.isComplete()) {
            quiz.resetProgress();
            Store.save(this, quiz);
        }
        Intent i = new Intent(this, PlayActivity.class);
        i.putExtra(EXTRA_ID, quiz.id);
        startActivity(i);
    }

    private void addCard() {
        Intent i = new Intent(this, CardActivity.class);
        i.putExtra(EXTRA_ID, quiz.id);
        startActivity(i);
    }

    private void editCard(long cardId) {
        Intent i = new Intent(this, CardActivity.class);
        i.putExtra(EXTRA_ID, quiz.id);
        i.putExtra(CardActivity.EXTRA_CARD, cardId);
        startActivity(i);
    }

    // ------------------------------------------------------------------ menu

    private void showMenu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, "Rename");
        m.getMenu().add(0, 2, 0, "Import cards");
        m.getMenu().add(0, 3, 0, "Export");
        m.getMenu().add(0, 4, 0, "Reset progress");
        m.getMenu().add(0, 5, 0, "Delete quiz");
        m.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    rename();
                    return true;
                case 2:
                    Importer.choose(this, REQ_IMPORT, this::confirmImport);
                    return true;
                case 3:
                    Importer.startExport(this, quiz, REQ_EXPORT);
                    return true;
                case 4:
                    confirmReset();
                    return true;
                case 5:
                    confirmDelete();
                    return true;
                default:
                    return false;
            }
        });
        m.show();
    }

    private void rename() {
        EditText name = Ui.field(this, "Quiz name", false);
        name.setText(quiz.name);
        name.setSelectAllOnFocus(true);
        FrameLayout f = new FrameLayout(this);
        int p = Ui.dp(this, 20);
        f.setPadding(p, Ui.dp(this, 8), p, 0);
        f.addView(name);
        Ui.dialog(this)
                .setTitle("Rename quiz")
                .setView(f)
                .setPositiveButton("Save", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (!n.isEmpty()) {
                        quiz.name = n;
                        Store.save(this, quiz);
                        refresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmReset() {
        Ui.dialog(this)
                .setTitle("Reset progress?")
                .setMessage("Every card goes back to 0 in a row and every checklist starts over. The cards themselves stay.")
                .setPositiveButton("Reset", (d, w) -> {
                    quiz.resetProgress();
                    quiz.flows.clear();
                    Store.save(this, quiz);
                    refresh();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDelete() {
        Ui.dialog(this)
                .setTitle("Delete “" + quiz.name + "”?")
                .setMessage("The quiz and its " + Ui.plural(quiz.cards.size(), "card", "cards")
                        + " will be gone for good.")
                .setPositiveButton("Delete", (d, w) -> {
                    Store.delete(this, quiz.id);
                    finish();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (request == REQ_IMPORT) {
            try {
                confirmImport(Importer.read(this, uri), null);
            } catch (IOException | SecurityException e) {
                Toast.makeText(this, "Could not read that file", Toast.LENGTH_LONG).show();
            }
        } else if (request == REQ_EXPORT) {
            Quiz q = Store.load(this, quizId);
            boolean ok = q != null && Importer.write(this, uri, q);
            Toast.makeText(this, ok ? "Exported " + Ui.plural(q.cards.size(), "card", "cards")
                    : "Could not write the file", Toast.LENGTH_LONG).show();
        }
    }

    private void confirmImport(String text, String ignoredName) {
        List<TextFormat.Section> sections = Importer.parsePackOrComplain(this, text);
        if (sections.isEmpty()) {
            return;
        }
        List<TextFormat.Entry> cards = new java.util.ArrayList<>();
        for (TextFormat.Section s : sections) {
            cards.addAll(s.entries);
        }
        Ui.dialog(this)
                .setTitle("Add " + Ui.plural(cards.size(), "card", "cards") + "?")
                .setMessage("They are added to “" + quiz.name + "” as new cards.")
                .setPositiveButton("Add", (d, w) -> {
                    Quiz q = Store.load(this, quizId);
                    if (q == null) {
                        return;
                    }
                    Importer.addAll(q, cards);
                    Store.save(this, q);
                    quiz = q;
                    refresh();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------------ card rows

    private final class CardAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return quiz == null ? 0 : quiz.cards.size();
        }

        @Override
        public Object getItem(int position) {
            return quiz.cards.get(position);
        }

        @Override
        public long getItemId(int position) {
            return quiz.cards.get(position).id;
        }

        @Override
        public View getView(int position, View convert, ViewGroup parent) {
            Row row = convert instanceof Row ? (Row) convert : new Row();
            row.bind(quiz.cards.get(position));
            return row;
        }
    }

    private final class Row extends LinearLayout {
        final TextView question;
        final TextView answer;
        final StreakDots dots;

        Row() {
            super(QuizActivity.this);
            setOrientation(VERTICAL);
            int p = Ui.dp(getContext(), 20);
            setPadding(p, Ui.dp(getContext(), 12), p, Ui.dp(getContext(), 12));
            question = Ui.text(getContext(), "", 16, Ui.FG);
            question.setMaxLines(3);
            question.setEllipsize(TextUtils.TruncateAt.END);
            addView(question);
            answer = Ui.text(getContext(), "", 14, Ui.DIM);
            answer.setMaxLines(2);
            answer.setEllipsize(TextUtils.TruncateAt.END);
            addView(answer, Ui.marginTop(getContext(), 2));
            dots = new StreakDots(getContext(), 5);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(getContext(), 8);
            addView(dots, lp);
        }

        void bind(Card c) {
            question.setText(c.question);
            // short lists in full; long ones (spoken variants) as the main answer and a count
            answer.setText(c.answers.size() <= 2 ? Answers.join(c.answers)
                    : c.mainAnswer() + "   +" + (c.answers.size() - 1) + " accepted");
            dots.set(c.streak, c.streak >= Scheduler.MASTERY);
            dots.setVisibility(c.isNew() ? GONE : VISIBLE);
        }
    }
}
