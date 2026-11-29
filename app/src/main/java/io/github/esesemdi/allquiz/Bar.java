package io.github.esesemdi.allquiz;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** A thin rounded progress line. */
final class Bar extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final int height;
    private float fraction;

    Bar(Context c, float heightDp) {
        super(c);
        height = Ui.dp(c, heightDp);
        track.setColor(Ui.LINE);
        fill.setColor(Ui.FG);
    }

    void set(double f, boolean done) {
        fraction = (float) Math.max(0, Math.min(1, f));
        fill.setColor(done ? Ui.GOOD : Ui.FG);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(getDefaultSize(0, widthMeasureSpec), resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float r = getHeight() / 2f;
        rect.set(0, 0, getWidth(), getHeight());
        canvas.drawRoundRect(rect, r, r, track);
        if (fraction > 0) {
            rect.set(0, 0, Math.max(getHeight(), getWidth() * fraction), getHeight());
            canvas.drawRoundRect(rect, r, r, fill);
        }
    }
}
