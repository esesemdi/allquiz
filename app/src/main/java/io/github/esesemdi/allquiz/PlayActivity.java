package io.github.esesemdi.allquiz;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

import io.github.esesemdi.allquiz.core.Answers;
import io.github.esesemdi.allquiz.core.Card;
import io.github.esesemdi.allquiz.core.Quiz;
import io.github.esesemdi.allquiz.core.Scheduler;

/**
 * Play mode: one question at a time, typed answers, until every card has been answered
 * correctly ten times in a row.
 */
public class PlayActivity extends Activity {
    private final Scheduler scheduler = new Scheduler();
    private Quiz quiz;
    private String quizId;
    private Card card;
    /** Set while the result of an answer is on screen; Enter then moves on. */
    private boolean showingResult;
    private Scheduler.Undo lastGrade;

    private TextView counter;
    private Bar bar;
    private ScrollView scroll;
    private LinearLayout playArea;
    private TextView question;
    private StreakDots dots;
    private TextView verdict;
    private TextView correctAnswer;
    private TextView override;
    private LinearLayout inputRow;
    private EditText input;
    private TextView action;
    private LinearLayout doneArea;
    private TextView doneStats;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        quizId = getIntent().getStringExtra(QuizActivity.EXTRA_ID);
        quiz = Store.load(this, quizId);
        if (quiz == null || quiz.cards.isEmpty()) {
            finish();
            return;
        }

        LinearLayout root = Ui.root(this);
        counter = Ui.text(this, "", 15, Ui.DIM);
        counter.setPadding(0, 0, Ui.dp(this, 16), 0);
        root.addView(Ui.topBar(this, quiz.name, counter));
        bar = new Bar(this, 3);
        LinearLayout.LayoutParams blp = Ui.matchWrap();
        blp.leftMargin = Ui.dp(this, 20);
        blp.rightMargin = Ui.dp(this, 20);
        root.addView(bar, blp);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        buildPlayArea(content);
        buildDoneArea(content);
        buildInputRow(root);
        setContentView(root);

        if (quiz.isComplete()) {
            showDone();
        } else {
            Card current = quiz.currentCardId != 0 ? quiz.find(quiz.currentCardId) : null;
            if (current != null && !current.isMastered()) {
                show(current);
            } else {
                advance();
            }
        }
    }

    private void buildPlayArea(LinearLayout content) {
        playArea = new LinearLayout(this);
        playArea.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 24);
        playArea.setPadding(p, Ui.dp(this, 32), p, p);

        question = Ui.text(this, "", 24, Ui.FG);
        question.setTextIsSelectable(false);
        playArea.addView(question, Ui.matchWrap());

        dots = new StreakDots(this, 7);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(this, 18);
        playArea.addView(dots, dlp);

        verdict = Ui.bold(Ui.text(this, "", 20, Ui.FG));
        playArea.addView(verdict, Ui.marginTop(this, 32));
        correctAnswer = Ui.text(this, "", 20, Ui.FG);
        playArea.addView(correctAnswer, Ui.marginTop(this, 6));

        override = Ui.text(this, "I was right", 15, Ui.DIM);
        override.setPadding(0, Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        override.setOnClickListener(v -> overrule());
        playArea.addView(override, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(playArea, Ui.matchWrap());
    }

    private void buildDoneArea(LinearLayout content) {
        doneArea = new LinearLayout(this);
        doneArea.setOrientation(LinearLayout.VERTICAL);
        doneArea.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = Ui.dp(this, 24);
        doneArea.setPadding(p, Ui.dp(this, 56), p, p);
        TextView big = Ui.bold(Ui.text(this, "Quiz complete", 30, Ui.FG));
        big.setGravity(Gravity.CENTER);
        doneArea.addView(big, Ui.matchWrap());
        doneStats = Ui.text(this, "", 16, Ui.DIM);
        doneStats.setGravity(Gravity.CENTER);
        doneArea.addView(doneStats, Ui.marginTop(this, 12));
        TextView again = Ui.button(this, "Play again", true);
        again.setOnClickListener(v -> {
            quiz.resetProgress();
            Store.save(this, quiz);
            doneArea.setVisibility(View.GONE);
            playArea.setVisibility(View.VISIBLE);
            inputRow.setVisibility(View.VISIBLE);
            advance();
        });
        doneArea.addView(again, Ui.marginTop(this, 36));
        TextView back = Ui.button(this, "Back to quiz", false);
        back.setOnClickListener(v -> finish());
        doneArea.addView(back, Ui.marginTop(this, 10));
        doneArea.setVisibility(View.GONE);
        content.addView(doneArea, Ui.matchWrap());
    }

    private void buildInputRow(LinearLayout root) {
        inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 12));
        input = Ui.field(this, "Your answer", false);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setOnEditorActionListener((v, id, event) -> {
            boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER;
            if (id == EditorInfo.IME_ACTION_DONE || enter) {
                if (event == null || event.getAction() == KeyEvent.ACTION_DOWN) {
                    primaryAction();
                }
                return true;
            }
            return false;
        });
        inputRow.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        action = Ui.button(this, "Check", true);
        action.setOnClickListener(v -> primaryAction());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 10);
        inputRow.addView(action, lp);
        root.addView(inputRow);
    }

    // ------------------------------------------------------------------ flow

    private void primaryAction() {
        if (showingResult) {
            advance();
        } else {
            check();
        }
    }

    private void advance() {
        Card next = scheduler.next(quiz);
        Store.saveInBackground(this, quiz);
        if (next == null) {
            showDone();
            return;
        }
        show(next);
    }

    private void show(Card c) {
        card = c;
        showingResult = false;
        lastGrade = null;
        question.setText(c.question);
        dots.set(c.streak, false);
        verdict.setVisibility(View.GONE);
        correctAnswer.setVisibility(View.GONE);
        override.setVisibility(View.GONE);
        input.setText("");
        input.setTextColor(Ui.FG);
        action.setText("Check");
        updateHeader();
        input.requestFocus();
        scroll.scrollTo(0, 0);
        showKeyboard();
    }

    private void check() {
        if (card == null) {
            return;
        }
        boolean right = Answers.matches(input.getText().toString(), card.answers);
        lastGrade = Scheduler.grade(quiz, card, right);
        Store.saveInBackground(this, quiz);
        showResult(right, false);
    }

    /** "I was right": undo the miss and count it as correct (for typos and near misses). */
    private void overrule() {
        if (lastGrade == null || card == null) {
            return;
        }
        lastGrade.restore();
        lastGrade = Scheduler.grade(quiz, card, true);
        Store.saveInBackground(this, quiz);
        showResult(true, true);
    }

    private void showResult(boolean right, boolean overruled) {
        showingResult = true;
        dots.set(card.streak, card.isMastered());
        verdict.setVisibility(View.VISIBLE);
        if (right) {
            String v = overruled ? "Counted as correct" : "Correct";
            if (card.isMastered()) {
                v += " · mastered";
            } else {
                v += " · " + card.streak + " in a row";
            }
            verdict.setText(v);
            verdict.setTextColor(Ui.GOOD);
            input.setTextColor(Ui.GOOD);
        } else {
            verdict.setText(input.getText().toString().trim().isEmpty() ? "The answer is" : "Not quite. The answer is");
            verdict.setTextColor(Ui.BAD);
            input.setTextColor(Ui.BAD);
        }
        boolean showAnswer = !right || card.answers.size() > 1 || overruled;
        if (showAnswer) {
            correctAnswer.setText(Answers.join(card.answers));
            correctAnswer.setVisibility(View.VISIBLE);
        } else {
            correctAnswer.setVisibility(View.GONE);
        }
        override.setVisibility(!right && !input.getText().toString().trim().isEmpty() ? View.VISIBLE : View.GONE);
        action.setText(quiz.isComplete() ? "Finish" : "Next");
        updateHeader();
    }

    private void updateHeader() {
        int n = quiz.cards.size();
        counter.setText(quiz.masteredCount() + "/" + n);
        bar.set(quiz.progress(), quiz.isComplete());
    }

    private void showDone() {
        card = null;
        playArea.setVisibility(View.GONE);
        inputRow.setVisibility(View.GONE);
        doneArea.setVisibility(View.VISIBLE);
        hideKeyboard();
        int n = quiz.cards.size();
        String stats = "All " + Ui.plural(n, "card", "cards") + " reached " + Scheduler.MASTERY + " in a row.";
        if (quiz.answered > 0) {
            int pct = Math.round(100f * quiz.correct / quiz.answered);
            stats += "\n" + Ui.plural(quiz.answered, "answer", "answers") + " · "
                    + String.format(Locale.getDefault(), "%d%% correct", pct);
        }
        doneStats.setText(stats);
        updateHeader();
    }

    private void showKeyboard() {
        input.post(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (quiz != null) {
            Store.saveInBackground(this, quiz);
        }
    }
}
