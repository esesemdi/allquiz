package io.github.esesemdi.allquiz;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;
import java.util.List;

/**
 * Speech to text for answers, through the phone's own recognizer (normally Google's).
 * Asks for several guesses so the quiz can accept any of them, and passes the quiz's words
 * as hints on Android 13 and later.
 */
final class Voice implements RecognitionListener {
    interface Listener {
        void onListening(boolean listening);

        void onPartial(String text);

        /** The microphone is open. */
        default void onReady() {
        }

        /** Sound that may be speech; words come later. */
        default void onSpeechBegun() {
        }

        /** Guesses, best first. */
        void onHeard(List<String> guesses);

        void onProblem(String message);
    }

    private final Context context;
    private final Listener listener;
    private SpeechRecognizer recognizer;
    private boolean listening;
    private boolean cancelled;

    Voice(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
    }

    static boolean available(Context c) {
        return SpeechRecognizer.isRecognitionAvailable(c);
    }

    boolean isListening() {
        return listening;
    }

    void start(List<String> hints) {
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context);
            recognizer.setRecognitionListener(this);
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 10);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.getPackageName());
        // checklist answers are short; don't wait long after the last word
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L);
        if (Build.VERSION.SDK_INT >= 33 && hints != null && !hints.isEmpty()) {
            i.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, new ArrayList<>(hints));
        }
        cancelled = false;
        try {
            recognizer.startListening(i);
            setListening(true);
        } catch (RuntimeException e) {
            setListening(false);
            listener.onProblem("Speech recognition didn't start");
        }
    }

    void stop() {
        if (recognizer != null && listening) {
            cancelled = true;
            recognizer.cancel();
        }
        setListening(false);
    }

    void destroy() {
        stop();
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
    }

    private void setListening(boolean on) {
        if (listening != on) {
            listening = on;
            listener.onListening(on);
        }
    }

    @Override
    public void onReadyForSpeech(Bundle params) {
        if (!cancelled) {
            listener.onReady();
        }
    }

    @Override
    public void onBeginningOfSpeech() {
        if (!cancelled) {
            listener.onSpeechBegun();
        }
    }

    @Override
    public void onRmsChanged(float rmsdB) {
    }

    @Override
    public void onBufferReceived(byte[] buffer) {
    }

    @Override
    public void onEndOfSpeech() {
    }

    @Override
    public void onError(int error) {
        boolean wasCancelled = cancelled;
        setListening(false);
        if (wasCancelled || error == SpeechRecognizer.ERROR_CLIENT) {
            return;
        }
        switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                listener.onProblem("Didn't catch that");
                break;
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                listener.onProblem("Microphone permission is off");
                break;
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
            case SpeechRecognizer.ERROR_SERVER:
                listener.onProblem("Speech recognition needs a connection right now");
                break;
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                listener.onProblem("The recognizer is busy; try again");
                break;
            default:
                listener.onProblem("Speech recognition failed");
        }
    }

    @Override
    public void onResults(Bundle results) {
        setListening(false);
        if (cancelled) {
            return;
        }
        ArrayList<String> guesses = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (guesses == null || guesses.isEmpty()) {
            listener.onProblem("Didn't catch that");
            return;
        }
        listener.onHeard(guesses);
    }

    @Override
    public void onPartialResults(Bundle partial) {
        ArrayList<String> p = partial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (p != null && !p.isEmpty() && !p.get(0).trim().isEmpty()) {
            listener.onPartial(p.get(0));
        }
    }

    @Override
    public void onEvent(int eventType, Bundle params) {
    }
}
