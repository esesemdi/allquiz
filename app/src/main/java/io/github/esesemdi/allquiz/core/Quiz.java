package io.github.esesemdi.allquiz.core;

import java.util.ArrayList;
import java.util.List;

/** A named set of cards and the progress of the current run through them. */
public final class Quiz {
    public String id = "";
    public String name = "";
    public final List<Card> cards = new ArrayList<>();
    public long nextCardId = 1;

    /** Counts every card drawn; used to keep a card from coming straight back. */
    public long turn;
    /** The card on screen in play mode (0 = none), so a run resumes on the same question. */
    public long currentCardId;
    /** Answers given and how many were right, for the current run. */
    public int answered;
    public int correct;

    public long created;
    public long updated;

    public Card addCard(String question, List<String> answers) {
        Card c = new Card();
        c.id = nextCardId++;
        c.question = question == null ? "" : question.trim();
        c.setAnswers(answers);
        cards.add(c);
        return c;
    }

    public Card find(long cardId) {
        for (Card c : cards) {
            if (c.id == cardId) {
                return c;
            }
        }
        return null;
    }

    public boolean remove(long cardId) {
        Card c = find(cardId);
        if (c == null) {
            return false;
        }
        cards.remove(c);
        if (currentCardId == cardId) {
            currentCardId = 0;
        }
        return true;
    }

    public int masteredCount() {
        int n = 0;
        for (Card c : cards) {
            if (c.isMastered()) {
                n++;
            }
        }
        return n;
    }

    /** True when there is at least one card and every card has reached the streak target. */
    public boolean isComplete() {
        return !cards.isEmpty() && masteredCount() == cards.size();
    }

    public boolean hasProgress() {
        return answered > 0;
    }

    /** 0..1: the share of all the correct-in-a-row answers still needed that have been given. */
    public double progress() {
        if (cards.isEmpty()) {
            return 0;
        }
        long sum = 0;
        for (Card c : cards) {
            sum += Math.min(c.streak, Scheduler.MASTERY);
        }
        return sum / (double) (cards.size() * Scheduler.MASTERY);
    }

    public void resetProgress() {
        for (Card c : cards) {
            c.resetProgress();
        }
        turn = 0;
        currentCardId = 0;
        answered = 0;
        correct = 0;
    }
}
