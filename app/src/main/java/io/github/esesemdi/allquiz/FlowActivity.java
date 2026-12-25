package io.github.esesemdi.allquiz;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import io.github.esesemdi.allquiz.core.Answers;
import io.github.esesemdi.allquiz.core.Card;
import io.github.esesemdi.allquiz.core.Flow;
import io.github.esesemdi.allquiz.core.FlowProgress;
import io.github.esesemdi.allquiz.core.FlowTrainer;
import io.github.esesemdi.allquiz.core.Quiz;

/**
 * A checklist from the top, step by step, typed or spoken. The cue is the situation and then the
 * step just done, never a position. In a timed run the clock stops when the answer begins, so slow
 * typing or slow speech recognition doesn't count.
 *
 * <p>In a drill the situation is picked at random from the timed checklists that can already be
 * said without a miss.
 */
public class FlowActivity extends Activity implements Voice.Listener {
    static final String EXTRA_FLOW = "flow";
    static final String EXTRA_DRILL = "drill";
    private static final int REQ_MIC = 8;
    private static final long TICK_MS = 50;
    /** Extra time for the first words to come through once the phone hears speech. */
    private static final long SPEECH_GRACE_MS = 1500;
    private static final long READ_NEW_MS = 2600;
    private static final long READ_MISS_MS = 3200;

    /** What is on screen: a new step to read, a step to answer, a correction, or the result. */
    private enum Mode { NEW_STEP, ASK, MISS, RESULT }

    /** One checklist a drill can pick. */
    private static final class Pick {
        final Quiz quiz;
        final Flow flow;

        Pick(Quiz quiz, Flow flow) {
            this.quiz = quiz;
            this.flow = flow;
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable next = this::primaryAction;
    private final Runnable listenNow = this::listen;
    private final Runnable tick = this::tick;
    private final Random random = new Random();

    private boolean drill;
    private final List<Pick> picks = new ArrayList<>();
    private Pick lastPick;
    private Quiz quiz;
    private FlowTrainer trainer;
    private Mode mode = Mode.ASK;
    private Voice voice;
    private boolean voiceMode;
    private boolean speechBegun;
    private int problems;
    private List<String> hints = new ArrayList<>();

    /** When the clock for this step started (0 = not running). */
    private long clockStart;
    private boolean answerBegun;
    private long runStart;
    private long firstMs;
    private boolean settingText;

    private TextView counter;
    private Bar bar;
    private Bar clock;
    private ScrollView scroll;
    private TextView title;
    private TextView previous;
    private TextView condition;
    private TextView verdict;
    private TextView answer;
    private TextView status;
    private TextView override;
    private TextView skip;
    private LinearLayout inputRow;
    private EditText input;
    private ImageView mic;
    private TextView action;
    private LinearLayout resultArea;
    private TextView resultTitle;
    private TextView resultText;
    private TextView again;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        drill = getIntent().getBooleanExtra(EXTRA_DRILL, false);
        Flow flow = null;
        if (drill) {
            picks.addAll(ready(Store.all(this)));
        } else {
            quiz = Store.load(this, getIntent().getStringExtra(QuizActivity.EXTRA_ID));
            flow = quiz == null ? null : Flow.find(quiz, getIntent().getStringExtra(EXTRA_FLOW));
        }
        if (drill ? picks.isEmpty() : flow == null) {
            finish();
            return;
        }
        voice = new Voice(this, this);
        build();
        if (drill) {
            nextDrill();
        } else {
            open(flow);
        }
    }

    /** The timed checklists that have had a clean run: what a drill picks from. */
    private static List<Pick> ready(List<Quiz> quizzes) {
        List<Pick> out = new ArrayList<>();
        for (Quiz q : quizzes) {
            if (!q.timerOn()) {
                continue;
            }
            for (Flow f : Flow.find(q)) {
                if (q.progressOf(f).cleanRun) {
                    out.add(new Pick(q, f));
                }
            }
        }
        return out;
    }

    static int readyCount(List<Quiz> quizzes) {
        return ready(quizzes).size();
    }

    private void nextDrill() {
        Pick p;
        do {
            p = picks.get(random.nextInt(picks.size()));
        } while (picks.size() > 1 && p == lastPick);
        lastPick = p;
        quiz = p.quiz;
        open(p.flow);
    }

    private void open(Flow flow) {
        trainer = new FlowTrainer(flow, quiz.progressOf(flow), quiz.timerOn());
        hints = new ArrayList<>();
        for (Card c : flow.steps) {
            String phrase = c.mainAnswer().replaceAll("[^\\p{L}\\p{N}' ]+", " ").replaceAll(" +", " ").trim();
            if (!hints.contains(phrase)) {
                hints.add(phrase);
            }
        }
        startRound();
    }

    // ------------------------------------------------------------------ layout

    private void build() {
        LinearLayout root = Ui.root(this);
        counter = Ui.text(this, "", 15, Ui.DIM);
        counter.setPadding(0, 0, Ui.dp(this, 16), 0);
        root.addView(Ui.topBar(this, drill ? "Emergency drill" : quiz.name, counter));
        bar = new Bar(this, 3);
        LinearLayout.LayoutParams blp = Ui.matchWrap();
        blp.leftMargin = Ui.dp(this, 20);
        blp.rightMargin = Ui.dp(this, 20);
        root.addView(bar, blp);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 24);
        content.setPadding(p, Ui.dp(this, 28), p, p);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        title = Ui.text(this, "", 24, Ui.FG);
        content.addView(title, Ui.matchWrap());
        clock = new Bar(this, 4);
        content.addView(clock, Ui.marginTop(this, 14));
        previous = Ui.text(this, "", 18, Ui.DIM);
        content.addView(previous, Ui.marginTop(this, 18));
        condition = Ui.text(this, "", 20, Ui.FG);
        content.addView(condition, Ui.marginTop(this, 10));
        verdict = Ui.bold(Ui.text(this, "", 17, Ui.DIM));
        content.addView(verdict, Ui.marginTop(this, 24));
        answer = Ui.text(this, "", 22, Ui.FG);
        content.addView(answer, Ui.marginTop(this, 6));
        status = Ui.text(this, "", 15, Ui.DIM);
        content.addView(status, Ui.marginTop(this, 10));
        override = link("I was right", v -> overrule());
        content.addView(override);
        skip = link("I know this one", v -> {
            pauseVoice();
            trainer.skipLearning();
            save();
            startRound();
        });
        content.addView(skip);

        resultArea = new LinearLayout(this);
        resultArea.setOrientation(LinearLayout.VERTICAL);
        resultTitle = Ui.bold(Ui.text(this, "", 26, Ui.FG));
        resultArea.addView(resultTitle, Ui.marginTop(this, 24));
        resultText = Ui.text(this, "", 16, Ui.DIM);
        resultArea.addView(resultText, Ui.marginTop(this, 10));
        again = Ui.button(this, "", true);
        again.setOnClickListener(v -> primaryAction());
        resultArea.addView(again, Ui.marginTop(this, 32));
        TextView done = Ui.button(this, "Done", false);
        done.setOnClickListener(v -> finish());
        resultArea.addView(done, Ui.marginTop(this, 10));
        content.addView(resultArea, Ui.matchWrap());

        buildInputRow(root);
        setContentView(root);
    }

    private TextView link(String label, View.OnClickListener l) {
        TextView t = Ui.text(this, label, 15, Ui.DIM);
        t.setPadding(0, Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        t.setOnClickListener(l);
        return t;
    }

    private void buildInputRow(LinearLayout root) {
        inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 12));
        input = Ui.field(this, "Next step", false);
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
        input.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN && voiceMode) {
                leaveVoiceMode();
                showKeyboard();
                if (mode == Mode.ASK) {
                    restartClock();
                }
            }
            return false;
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!settingText && s.length() > 0) {
                    answerBegins(0);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        inputRow.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mic = new ImageView(this);
        mic.setImageResource(R.drawable.ic_mic);
        mic.setScaleType(ImageView.ScaleType.CENTER);
        mic.setClickable(true);
        mic.setFocusable(true);
        mic.setOnClickListener(v -> micPressed());
        int size = Ui.dp(this, 48);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(size, size);
        mlp.leftMargin = Ui.dp(this, 8);
        inputRow.addView(mic, mlp);
        styleMic(false);

        action = Ui.button(this, "Check", true);
        action.setOnClickListener(v -> primaryAction());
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

    // ------------------------------------------------------------------ rounds

    private void startRound() {
        firstMs = 0;
        runStart = 0;
        resultArea.setVisibility(View.GONE);
        inputRow.setVisibility(View.VISIBLE);
        if (trainer.newStep() >= 0) {
            showNewStep();
        } else {
            ask();
        }
    }

    private void showNewStep() {
        mode = Mode.NEW_STEP;
        stopClock();
        int i = trainer.newStep();
        showCue(i);
        verdict.setText(i == 0 ? "First step" : "New step");
        verdict.setTextColor(Ui.DIM);
        answer.setText(trainer.flow.steps.get(i).mainAnswer());
        setVisible(verdict, true);
        setVisible(answer, true);
        setVisible(override, false);
        setVisible(skip, i == 0);
        setText("");
        action.setText("Go");
        scroll.scrollTo(0, 0);
        if (voiceMode) {
            handler.postDelayed(next, READ_NEW_MS);
        } else {
            showKeyboard();
        }
    }

    /** The situation, the step before, and any condition. */
    private void showCue(int i) {
        Flow f = trainer.flow;
        title.setText(f.title);
        setVisible(title, true);
        setVisible(previous, i > 0);
        if (i > 0) {
            previous.setText(f.steps.get(i - 1).mainAnswer());
        }
        String when = f.condition(i);
        condition.setText(when);
        setVisible(condition, !when.isEmpty());
        setVisible(status, false);
        updateHeader();
    }

    private void updateHeader() {
        FlowProgress p = trainer.progress;
        int n = trainer.flow.size();
        if (trainer.isLearning()) {
            counter.setText(p.learned + "/" + n);
            bar.set(p.learned / (double) n, false);
        } else {
            counter.setText(trainer.isTimed() ? seconds(p.limitMs) : "Full run");
            bar.set(p.days.size() / (double) FlowProgress.DAYS_NEEDED, p.isLearned());
        }
    }

    private void ask() {
        mode = Mode.ASK;
        showCue(trainer.position());
        setVisible(verdict, false);
        setVisible(answer, false);
        setVisible(override, false);
        setVisible(skip, trainer.isLearning() && trainer.progress.learned == 0);
        setText("");
        action.setText("Check");
        input.requestFocus();
        scroll.scrollTo(0, 0);
        stopClock();
        problems = 0;
        if (voiceMode && hasMicPermission()) {
            hideKeyboard();
            handler.postDelayed(listenNow, 120);
        } else {
            showKeyboard();
            restartClock();
        }
    }

    private void primaryAction() {
        handler.removeCallbacks(next);
        switch (mode) {
            case NEW_STEP:
                trainer.newStepShown();
                ask();
                break;
            case MISS:
                ask();
                break;
            case RESULT:
                if (drill) {
                    nextDrill();
                } else {
                    trainer.begin();
                    startRound();
                }
                break;
            default:
                check();
        }
    }

    private void check() {
        pauseVoice();
        String typed = input.getText().toString();
        if (Answers.matchesStep(typed, trainer.current().answers)) {
            passed(1);
        } else {
            missed(typed.trim().isEmpty() ? "The step is" : "Not quite. The step is");
        }
    }

    /** One or more steps in a row were right. */
    private void passed(int count) {
        stopClock();
        boolean learning = trainer.isLearning();
        int before = trainer.progress.learned;
        long today = LocalDate.now().toEpochDay();
        for (int i = 0; i < count && !trainer.isFinished(); i++) {
            trainer.right(today);
        }
        if (trainer.isFinished()) {
            showResult();
            return;
        }
        if (learning && trainer.position() == trainer.roundStart()) {
            // the round ended: a longer chain, the same one again, or the first full run
            if (trainer.progress.learned != before) {
                save();
            }
            startRound();
        } else {
            ask();
        }
    }

    private void missed(String why) {
        stopClock();
        pauseVoice();
        mode = Mode.MISS;
        boolean said = !input.getText().toString().trim().isEmpty();
        verdict.setText(why);
        verdict.setTextColor(Ui.BAD);
        answer.setText(trainer.current().mainAnswer());
        input.setTextColor(Ui.BAD);
        setVisible(verdict, true);
        setVisible(answer, true);
        setVisible(override, said);
        setVisible(skip, false);
        setVisible(status, false);
        action.setText("Next");
        undoPosition = trainer.position();
        trainer.missed();
        if (voiceMode) {
            handler.postDelayed(next, READ_MISS_MS);
        }
    }

    /** Where the missed step was, for "I was right". */
    private int undoPosition;

    /** "I was right": the miss didn't happen. */
    private void overrule() {
        if (mode != Mode.MISS) {
            return;
        }
        handler.removeCallbacks(next);
        trainer.undoMiss(undoPosition);
        passed(1);
    }

    private void showResult() {
        mode = Mode.RESULT;
        pauseVoice();
        hideKeyboard();
        FlowProgress p = trainer.progress;
        boolean clean = trainer.wasClean();
        StringBuilder b = new StringBuilder();
        if (clean && trainer.isTimed() && firstMs > 0) {
            if (p.bestFirstMs == 0 || firstMs < p.bestFirstMs) {
                p.bestFirstMs = firstMs;
            }
        }
        if (trainer.isTimed()) {
            if (firstMs > 0) {
                b.append("First step after ").append(seconds(firstMs));
                if (p.bestFirstMs > 0) {
                    b.append(" \u00B7 best ").append(seconds(p.bestFirstMs));
                }
                b.append('\n');
            }
            b.append("Whole list in ").append(seconds(SystemClock.elapsedRealtime() - runStart)).append('\n');
        }
        if (!clean) {
            b.append(Ui.plural(trainer.misses(), "miss", "misses")).append('\n');
        }
        if (p.isLearned()) {
            b.append("Learned");
        } else if (clean && quiz.timerOn() && !trainer.isTimed()) {
            b.append("Next run is timed: ").append(seconds(p.limitMs)).append(" to start each step");
        } else {
            b.append("Clean on ").append(p.days.size()).append(" of ").append(FlowProgress.DAYS_NEEDED)
                    .append(" days");
            if (trainer.isTimed()) {
                b.append('\n').append("Next: ").append(seconds(p.limitMs)).append(" to start each step");
            }
        }
        save();
        showCue(0);
        setVisible(condition, false);
        setVisible(verdict, false);
        setVisible(answer, false);
        setVisible(override, false);
        setVisible(skip, false);
        inputRow.setVisibility(View.GONE);
        resultTitle.setText(clean ? "Clean run" : "Finished");
        resultTitle.setTextColor(clean ? Ui.GOOD : Ui.FG);
        resultText.setText(b.toString().trim());
        again.setText(drill ? "Next emergency" : "Again");
        resultArea.setVisibility(View.VISIBLE);
        scroll.scrollTo(0, 0);
    }

    private void save() {
        Store.saveInBackground(this, quiz);
    }

    private static String seconds(long ms) {
        return String.format(Locale.getDefault(), "%.1f s", ms / 1000.0);
    }

    private static void setVisible(View v, boolean on) {
        v.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void setText(String s) {
        settingText = true;
        input.setTextColor(Ui.FG);
        input.setText(s);
        input.setSelection(input.length());
        settingText = false;
    }

    // ------------------------------------------------------------------ the clock

    private void restartClock() {
        stopClock();
        answerBegun = false;
        speechBegun = false;
        if (!trainer.isTimed()) {
            return;
        }
        clockStart = SystemClock.elapsedRealtime();
        if (runStart == 0) {
            runStart = clockStart;
        }
        clock.set(1, false);
        clock.setVisibility(View.VISIBLE);
        handler.postDelayed(tick, TICK_MS);
    }

    private void stopClock() {
        handler.removeCallbacks(tick);
        clockStart = 0;
        clock.setVisibility(trainer != null && trainer.isTimed() ? View.INVISIBLE : View.GONE);
    }

    private void tick() {
        if (clockStart == 0 || answerBegun || mode != Mode.ASK) {
            return;
        }
        long limit = trainer.progress.limitMs;
        long used = SystemClock.elapsedRealtime() - clockStart;
        clock.set(1 - used / (double) limit, false);
        // speech has been heard but no words yet: give them a moment to arrive
        if (used >= limit + (speechBegun ? SPEECH_GRACE_MS : 0)) {
            missed("Too slow. The step is");
            return;
        }
        handler.postDelayed(tick, TICK_MS);
    }

    /** The answer has started: stop the clock. */
    private void answerBegins(long lagMs) {
        if (mode != Mode.ASK || answerBegun) {
            return;
        }
        answerBegun = true;
        if (clockStart != 0 && firstMs == 0 && trainer.position() == 0) {
            firstMs = Math.max(100, SystemClock.elapsedRealtime() - clockStart - lagMs);
        }
        handler.removeCallbacks(tick);
    }

    // ------------------------------------------------------------------ voice

    private void micPressed() {
        if (voiceMode) {
            leaveVoiceMode();
            if (mode == Mode.ASK) {
                showKeyboard();
                restartClock();
            }
            return;
        }
        if (!Voice.available(this)) {
            showStatus("No speech recognition on this phone. Install or enable Google's voice typing.");
            return;
        }
        if (!hasMicPermission()) {
            stopClock();
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        voiceMode = true;
        hideKeyboard();
        if (mode == Mode.ASK) {
            setText("");
            stopClock();
            listen();
        } else {
            primaryAction();
        }
    }

    private void listen() {
        handler.removeCallbacks(listenNow);
        if (mode != Mode.ASK || !voiceMode || isFinishing()) {
            return;
        }
        voice.start(hints);
    }

    private void pauseVoice() {
        handler.removeCallbacks(listenNow);
        voice.stop();
    }

    private void leaveVoiceMode() {
        voiceMode = false;
        handler.removeCallbacks(next);
        pauseVoice();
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
            if (mode == Mode.ASK) {
                restartClock();
            }
        }
    }

    @Override
    public void onListening(boolean listening) {
        styleMic(listening);
        input.setHint(listening ? "Listening\u2026" : "Next step");
    }

    @Override
    public void onReady() {
        // the clock starts when the phone is really listening; a second try keeps the first clock
        if (mode == Mode.ASK && voiceMode && clockStart == 0) {
            restartClock();
        }
    }

    @Override
    public void onSpeechBegun() {
        speechBegun = true;
    }

    @Override
    public void onPartial(String text) {
        if (mode == Mode.ASK) {
            answerBegins(400);
            setText(text);
            input.setTextColor(Ui.DIM);
        }
    }

    @Override
    public void onHeard(List<String> guesses) {
        if (mode != Mode.ASK) {
            return;
        }
        answerBegins(1200);
        List<List<String>> ahead = new ArrayList<>();
        for (int i = trainer.position(); i <= trainer.roundEnd(); i++) {
            ahead.add(trainer.flow.steps.get(i).answers);
        }
        int count = Answers.spokenSteps(guesses, ahead);
        setText(guesses.get(0));
        if (count > 0) {
            passed(count);
        } else {
            missed("Not quite. The step is");
        }
    }

    @Override
    public void onProblem(String message) {
        if (mode != Mode.ASK) {
            return;
        }
        setText("");
        if (++problems > 3) {
            stopClock();
            voiceMode = false;
            showStatus(message + ". Tap the mic to try again.");
            return;
        }
        if (speechBegun || answerBegun) {
            // it heard something it couldn't read: that isn't the pilot being slow
            stopClock();
            showStatus(message);
        }
        handler.postDelayed(listenNow, 200);
    }

    private void showStatus(String s) {
        status.setText(s);
        status.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------------ keyboard and life cycle

    private void showKeyboard() {
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        input.postDelayed(() -> {
            if (isFinishing() || voiceMode || mode == Mode.RESULT) {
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

    private void hideKeyboard() {
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paused && trainer != null && mode == Mode.ASK) {
            ask(); // a fresh clock for the step that was open
        }
        paused = false;
    }

    private boolean paused;

    @Override
    protected void onPause() {
        super.onPause();
        if (trainer == null) {
            return;
        }
        paused = true;
        leaveVoiceMode();
        stopClock();
        save();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        if (voice != null) {
            voice.destroy();
        }
    }
}
