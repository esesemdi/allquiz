package io.github.esesemdi.allquiz;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import io.github.esesemdi.allquiz.core.Card;
import io.github.esesemdi.allquiz.core.Quiz;

/** Writing a new card or changing one: a question, an answer and any other accepted answers. */
public class CardActivity extends Activity {
    static final String EXTRA_CARD = "card";

    private String quizId;
    private long cardId;
    private EditText question;
    private final List<EditText> answers = new ArrayList<>();
    private LinearLayout answerBox;
    private ScrollView scroll;
    private TextView count;
    private String original = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        quizId = getIntent().getStringExtra(QuizActivity.EXTRA_ID);
        cardId = getIntent().getLongExtra(EXTRA_CARD, 0);
        Quiz quiz = Store.load(this, quizId);
        if (quiz == null) {
            finish();
            return;
        }
        Card card = cardId != 0 ? quiz.find(cardId) : null;
        if (cardId != 0 && card == null) {
            finish();
            return;
        }

        LinearLayout root = Ui.root(this);
        root.addView(Ui.topBar(this, card == null ? "New card" : "Edit card", null));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        body.setPadding(p, 0, p, p);
        scroll.addView(body);

        body.addView(Ui.heading(this, "Question"));
        question = Ui.field(this, "Type the question", true);
        body.addView(question, Ui.matchWrap());

        body.addView(Ui.heading(this, "Answer"));
        answerBox = new LinearLayout(this);
        answerBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(answerBox, Ui.matchWrap());

        TextView more = Ui.text(this, "+ Another accepted answer", 15, Ui.DIM);
        more.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        more.setOnClickListener(v -> addAnswerField("", true));
        body.addView(more);

        count = Ui.text(this, "", 13, Ui.FAINT);
        count.setGravity(Gravity.CENTER_HORIZONTAL);
        count.setPadding(0, Ui.dp(this, 16), 0, 0);
        body.addView(count, Ui.matchWrap());
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 12));
        TextView left;
        TextView right;
        if (card == null) {
            left = Ui.button(this, "Save", false);
            left.setOnClickListener(v -> {
                if (save()) {
                    finish();
                }
            });
            right = Ui.button(this, "Save & next", true);
            right.setOnClickListener(v -> {
                if (save()) {
                    clearForNext();
                }
            });
        } else {
            left = Ui.button(this, "Delete", false);
            left.setTextColor(Ui.BAD);
            left.setOnClickListener(v -> confirmDelete());
            right = Ui.button(this, "Save", true);
            right.setOnClickListener(v -> {
                if (save()) {
                    finish();
                }
            });
        }
        buttons.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = Ui.dp(this, 12);
        buttons.addView(right, lp);
        root.addView(buttons);
        setContentView(root);

        if (card != null) {
            question.setText(card.question);
            for (String a : card.answers) {
                addAnswerField(a, false);
            }
        }
        if (answers.isEmpty()) {
            addAnswerField("", false);
        }
        original = snapshot();
        updateCount(quiz);
        question.requestFocus();
    }

    private void addAnswerField(String text, boolean focus) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        EditText e = Ui.field(this, answers.isEmpty() ? "Type the answer" : "Also accepted", false);
        e.setText(text);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        row.addView(e, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!answers.isEmpty()) {
            TextView x = Ui.iconButton(this, "×");
            x.setContentDescription("Remove this answer");
            x.setTextColor(Ui.DIM);
            x.setOnClickListener(v -> {
                answers.remove(e);
                answerBox.removeView(row);
            });
            row.addView(x);
        }
        answers.add(e);
        answerBox.addView(row, answers.size() == 1 ? Ui.matchWrap() : Ui.marginTop(this, 8));
        if (focus) {
            e.requestFocus();
            scroll.post(() -> scroll.smoothScrollTo(0, row.getBottom()));
        }
    }

    private List<String> answerTexts() {
        List<String> out = new ArrayList<>();
        for (EditText e : answers) {
            String t = e.getText().toString().trim();
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    private String snapshot() {
        return question.getText().toString().trim() + "\u0000" + String.join("\u0000", answerTexts());
    }

    private boolean save() {
        String q = question.getText().toString().trim();
        List<String> a = answerTexts();
        if (q.isEmpty()) {
            question.setError("Type a question");
            question.requestFocus();
            return false;
        }
        if (a.isEmpty()) {
            answers.get(0).setError("Type an answer");
            answers.get(0).requestFocus();
            return false;
        }
        Quiz quiz = Store.load(this, quizId);
        if (quiz == null) {
            finish();
            return false;
        }
        if (cardId == 0) {
            quiz.addCard(q, a);
        } else {
            Card c = quiz.find(cardId);
            if (c == null) {
                finish();
                return false;
            }
            c.question = q;
            c.setAnswers(a);
        }
        Store.save(this, quiz);
        original = snapshot();
        updateCount(quiz);
        return true;
    }

    private void clearForNext() {
        question.setText("");
        while (answers.size() > 1) {
            EditText e = answers.remove(answers.size() - 1);
            answerBox.removeView((View) e.getParent());
        }
        answers.get(0).setText("");
        original = snapshot();
        question.requestFocus();
        scroll.scrollTo(0, 0);
        Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
    }

    private void updateCount(Quiz quiz) {
        count.setText(Ui.plural(quiz.cards.size(), "card", "cards") + " in “" + quiz.name + "”");
    }

    private void confirmDelete() {
        Ui.dialog(this)
                .setTitle("Delete this card?")
                .setPositiveButton("Delete", (d, w) -> {
                    Quiz quiz = Store.load(this, quizId);
                    if (quiz != null && quiz.remove(cardId)) {
                        Store.save(this, quiz);
                    }
                    finish();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (snapshot().equals(original)) {
            super.onBackPressed();
            return;
        }
        Ui.dialog(this)
                .setTitle("Save this card?")
                .setPositiveButton("Save", (d, w) -> {
                    if (save()) {
                        finish();
                    }
                })
                .setNegativeButton("Discard", (d, w) -> finish())
                .setNeutralButton("Keep editing", null)
                .show();
    }
}
