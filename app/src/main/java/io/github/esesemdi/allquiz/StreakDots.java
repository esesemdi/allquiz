package io.github.esesemdi.allquiz;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import io.github.esesemdi.allquiz.core.Scheduler;

/** A row of ten dots, one filled for each correct answer in a row. */
final class StreakDots extends View {
    private final Paint on = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint off = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float size;
    private final float gap;
    private int filled;

    StreakDots(Context c, float sizeDp) {
        super(c);
        size = Ui.dp(c, sizeDp);
        gap = Math.max(2, size * 0.6f);
        on.setColor(Ui.FG);
        off.setColor(Ui.LINE);
    }

    void set(int streak, boolean done) {
        filled = Math.max(0, Math.min(streak, Scheduler.MASTERY));
        on.setColor(done ? Ui.GOOD : Ui.FG);
        setContentDescription(filled + " of " + Scheduler.MASTERY + " in a row");
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int n = Scheduler.MASTERY;
        int w = (int) Math.ceil(n * size + (n - 1) * gap) + getPaddingLeft() + getPaddingRight();
        int h = (int) Math.ceil(size) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float r = size / 2f;
        float cy = getPaddingTop() + r;
        float x = getPaddingLeft() + r;
        for (int i = 0; i < Scheduler.MASTERY; i++) {
            canvas.drawCircle(x, cy, r, i < filled ? on : off);
            x += size + gap;
        }
    }
}
