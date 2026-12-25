package io.github.esesemdi.allquiz;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

import io.github.esesemdi.allquiz.core.Answers;
import io.github.esesemdi.allquiz.core.Card;
import io.github.esesemdi.allquiz.core.Flow;
import io.github.esesemdi.allquiz.core.Quiz;
import io.github.esesemdi.allquiz.core.Scheduler;

/**
 * Play mode: one question at a time, typed or spoken answers, until every card has been
 * answered correctly ten times in a row.
 *
 * <p>Voice: the mic turns speech into the answer. After a spoken answer that was right the next
 * question comes up by itself and the mic listens again, so a run can go hands-free; a wrong one
 * waits for Next so the correction can be read. Typing in the box ends that.
 */
public class PlayActivity extends Activity implements Voice.Listener {
    private static final int REQ_MIC = 7;
    private static final long NEXT_DELAY_MS = 1100;

    private final Scheduler scheduler = new Scheduler();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoNext = this::advance;
    private final Runnable autoListen = this::listen;
    private Quiz quiz;
    private String quizId;
    private Card card;
    /** Set while the result of an answer is on screen; Enter then moves on. */
    private boolean showingResult;
    private Scheduler.Undo lastGrade;
    private Voice voice;
    private List<String> hints;
    private List<Flow> flows;
    /** The last answer was spoken: keep listening for the next question. */
    private boolean voiceMode;

    private TextView counter;
    private Bar bar;
    private ScrollView scroll;
    private LinearLayout playArea;
    private TextView question;
    private StreakDots dots;
    private TextView verdict;
    private TextView correctAnswer;
    private TextView status;
    private TextView override;
    private LinearLayout inputRow;
    private EditText input;
    private ImageView mic;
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
        voice = new Voice(this, this);
        hints = Answers.vocabulary(quiz, 100);
        flows = Flow.find(quiz);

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
        status = Ui.text(this, "", 15, Ui.DIM);
        playArea.addView(status, Ui.marginTop(this, 10));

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
        // touching the box means typing: leave hands-free voice
        input.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                leaveVoiceMode();
                showKeyboard();
            }
            return false;
        });
        inputRow.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mic = new ImageView(this);
        mic.setImageResource(R.drawable.ic_mic);
        mic.setScaleType(ImageView.ScaleType.CENTER);
        mic.setContentDescription("Answer by voice");
        mic.setClickable(true);
        mic.setFocusable(true);
        mic.setOnClickListener(v -> micPressed());
        int size = Ui.dp(this, 48);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(size, size);
        mlp.leftMargin = Ui.dp(this, 8);
        inputRow.addView(mic, mlp);
        styleMic(false);

        action = Ui.button(this, "Check", true);
        action.setOnClickListener(v -> {
            leaveVoiceMode();
            primaryAction();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 8);
        inputRow.addView(action, lp);
        root.addView(inputRow);
    }

    private void styleMic(boolean listening) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        if (listening) {
            bg.setColor(Ui.BAD);
        } else {
            bg.setColor(Ui.BG);
            bg.setStroke(Ui.dp(this, 1), Ui.FAINT);
        }
        mic.setBackground(bg);
        mic.setContentDescription(listening ? "Stop listening" : "Answer by voice");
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
        handler.removeCallbacks(autoNext);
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
        // a checklist step on its own: show the step before it, not its number
        Flow flow = Flow.of(flows, c);
        question.setText(flow != null ? flow.cue(c) : c.question);
        dots.set(c.streak, false);
        verdict.setVisibility(View.GONE);
        correctAnswer.setVisibility(View.GONE);
        status.setVisibility(View.GONE);
        override.setVisibility(View.GONE);
        applyKeypad(c);
        input.setText("");
        input.setTextColor(Ui.FG);
        action.setText("Check");
        updateHeader();
        input.requestFocus();
        scroll.scrollTo(0, 0);
        if (voiceMode && hasMicPermission()) {
            hideKeyboard();
            handler.postDelayed(autoListen, 250);
        } else {
            showKeyboard();
        }
    }

    /** Number pad when the card's answer is a number, the normal keyboard otherwise. */
    private void applyKeypad(Card c) {
        int type;
        switch (Answers.keypad(c.mainAnswer())) {
            case Answers.KEYPAD_NUMBER:
                type = InputType.TYPE_CLASS_NUMBER;
                break;
            case Answers.KEYPAD_DECIMAL:
                type = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                        | InputType.TYPE_NUMBER_FLAG_SIGNED;
                break;
            case Answers.KEYPAD_PHONE:
                type = InputType.TYPE_CLASS_PHONE;
                break;
            default:
                type = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        }
        if (input.getInputType() != type) {
            input.setInputType(type);
            input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.restartInput(input);
            }
        }
    }

    private void check() {
        if (card == null) {
            return;
        }
        voice.stop();
        String typed = input.getText().toString();
        boolean right = Flow.of(flows, card) != null ? Answers.matchesStep(typed, card.answers)
                : Answers.matches(typed, card.answers);
        grade(right);
    }

    private void grade(boolean right) {
        lastGrade = Scheduler.grade(quiz, card, right);
        Store.saveInBackground(this, quiz);
        showResult(right, false);
    }

    /** "I was right": undo the miss and count it as correct (for typos and misheard words). */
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
        String typed = input.getText().toString().trim();
        if (right) {
            String v = overruled ? "Counted as correct" : "Correct";
            if (card.isMastered()) {
                v += " \u00B7 mastered";
            } else {
                v += " \u00B7 " + card.streak + " in a row";
            }
            verdict.setText(v);
            verdict.setTextColor(Ui.GOOD);
            input.setTextColor(Ui.GOOD);
        } else {
            verdict.setText(typed.isEmpty() ? "The answer is" : "Not quite. The answer is");
            verdict.setTextColor(Ui.BAD);
            input.setTextColor(Ui.BAD);
        }
        // the main answer, when what was given differs from it
        boolean showAnswer = !right || overruled
                || !Answers.normalize(typed).equals(Answers.normalize(card.mainAnswer()));
        if (showAnswer) {
            correctAnswer.setText(card.mainAnswer());
            correctAnswer.setVisibility(View.VISIBLE);
        } else {
            correctAnswer.setVisibility(View.GONE);
        }
        override.setVisibility(!right && !typed.isEmpty() ? View.VISIBLE : View.GONE);
        action.setText(quiz.isComplete() ? "Finish" : "Next");
        updateHeader();
        if (right && voiceMode && !overruled) {
            handler.postDelayed(autoNext, NEXT_DELAY_MS);
        }
    }

    private void updateHeader() {
        int n = quiz.cards.size();
        counter.setText(quiz.masteredCount() + "/" + n);
        bar.set(quiz.progress(), quiz.isComplete());
    }

    private void showDone() {
        card = null;
        handler.removeCallbacks(autoListen);
        voice.stop();
        playArea.setVisibility(View.GONE);
        inputRow.setVisibility(View.GONE);
        doneArea.setVisibility(View.VISIBLE);
        hideKeyboard();
        int n = quiz.cards.size();
        String stats = "All " + Ui.plural(n, "card", "cards") + " reached " + Scheduler.MASTERY + " in a row.";
        if (quiz.answered > 0) {
            int pct = Math.round(100f * quiz.correct / quiz.answered);
            stats += "\n" + Ui.plural(quiz.answered, "answer", "answers") + " \u00B7 "
                    + String.format(Locale.getDefault(), "%d%% correct", pct);
        }
        doneStats.setText(stats);
        updateHeader();
    }

    // ------------------------------------------------------------------ voice

    private void micPressed() {
        if (voice.isListening()) {
            leaveVoiceMode();
            return;
        }
        if (!Voice.available(this)) {
            showStatus("No speech recognition on this phone. Install or enable Google's voice typing.");
            return;
        }
        if (!hasMicPermission()) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        voiceMode = true;
        if (showingResult) {
            advance(); // listens once the next question is up
        } else {
            listen();
        }
    }

    private void listen() {
        handler.removeCallbacks(autoListen);
        if (card == null || showingResult || isFinishing()) {
            return;
        }
        hideKeyboard();
        status.setVisibility(View.GONE);
        input.setText("");
        voice.start(hints);
    }

    private void leaveVoiceMode() {
        voiceMode = false;
        handler.removeCallbacks(autoListen);
        handler.removeCallbacks(autoNext);
        voice.stop();
    }

    private boolean hasMicPermission() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != REQ_MIC) {
            return;
        }
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            micPressed();
        } else {
            showStatus("Voice answers need the microphone permission.");
        }
    }

    @Override
    public void onListening(boolean listening) {
        styleMic(listening);
        input.setHint(listening ? "Listening\u2026" : "Your answer");
    }

    @Override
    public void onPartial(String text) {
        if (!showingResult) {
            input.setTextColor(Ui.DIM);
            input.setText(text);
        }
    }

    @Override
    public void onHeard(List<String> guesses) {
        if (card == null || showingResult) {
            return;
        }
        String match = Answers.matchSpoken(guesses, card.answers);
        if (match == null && Flow.of(flows, card) != null
                && Answers.spokenSteps(guesses, Collections.singletonList(card.answers)) == 1) {
            match = guesses.get(0);
        }
        input.setTextColor(Ui.FG);
        input.setText(match != null ? match : guesses.get(0));
        grade(match != null);
    }

    @Override
    public void onProblem(String message) {
        if (!showingResult) {
            input.setText("");
            input.setTextColor(Ui.FG);
            showStatus(message + ". Tap the mic to try again.");
        }
    }

    private void showStatus(String s) {
        status.setText(s);
        status.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------------ keyboard

    private void showKeyboard() {
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        // asked for once the window has focus; a request made before that is dropped
        input.postDelayed(() -> {
            if (isFinishing() || voiceMode) {
                return;
            }
            input.requestFocus();
            if (Build.VERSION.SDK_INT >= 30 && input.getWindowInsetsController() != null) {
                input.getWindowInsetsController().show(WindowInsets.Type.ime());
            } else {
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(input, 0);
                }
            }
        }, 150);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && card != null && !voiceMode && !showingResult) {
            showKeyboard();
        }
    }

    private void hideKeyboard() {
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(autoNext);
        handler.removeCallbacks(autoListen);
        if (voice != null) {
            voice.stop();
        }
        if (quiz != null) {
            Store.saveInBackground(this, quiz);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (voice != null) {
            voice.destroy();
        }
    }
}
