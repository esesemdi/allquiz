package io.github.esesemdi.allquiz;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Small helpers for building the black-and-white screens in code. */
final class Ui {
    static final int BG = 0xFF000000;
    static final int FG = 0xFFFFFFFF;
    static final int DIM = 0xFF9E9E9E;
    static final int FAINT = 0xFF5C5C5C;
    static final int LINE = 0xFF2B2B2B;
    static final int FIELD = 0xFF141414;
    static final int GOOD = 0xFF4CAF50;
    static final int BAD = 0xFFFF5252;

    private Ui() {
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setLineSpacing(0f, 1.15f);
        return t;
    }

    static TextView bold(TextView t) {
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** Small spaced-out section heading. */
    static TextView heading(Context c, String s) {
        TextView t = text(c, s.toUpperCase(Locale.getDefault()), 11, DIM);
        t.setLetterSpacing(0.14f);
        t.setPadding(0, dp(c, 22), 0, dp(c, 8));
        return t;
    }

    /** A rounded button: filled white for the main action, outlined otherwise. */
    static TextView button(Context c, String label, boolean primary) {
        TextView b = text(c, label, 16, primary ? BG : FG);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, 48));
        b.setPadding(dp(c, 18), dp(c, 10), dp(c, 18), dp(c, 10));
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(c, 12));
        if (primary) {
            shape.setColor(FG);
        } else {
            shape.setColor(BG);
            shape.setStroke(dp(c, 1), FAINT);
        }
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(primary ? 0x33000000 : 0x33FFFFFF), shape, null));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    static void setEnabled(View v, boolean enabled) {
        v.setEnabled(enabled);
        v.setAlpha(enabled ? 1f : 0.35f);
    }

    /** A plain text-only tap target, e.g. "‹" or "⋮" in the top bar. */
    static TextView iconButton(Context c, String glyph) {
        TextView t = text(c, glyph, 26, FG);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(c, 48));
        t.setMinHeight(dp(c, 48));
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(FG);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, mask));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    /** Back arrow, title and an optional action on the right. */
    static LinearLayout topBar(Activity a, String title, View right) {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(a, 4), dp(a, 4), dp(a, 4), dp(a, 4));
        TextView back = iconButton(a, "‹");
        back.setContentDescription("Back");
        back.setOnClickListener(v -> a.onBackPressed());
        bar.addView(back);
        TextView t = bold(text(a, title, 20, FG));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTag("title");
        t.setPadding(dp(a, 4), 0, dp(a, 4), 0);
        bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (right != null) {
            bar.addView(right);
        }
        return bar;
    }

    static EditText field(Context c, String hint, boolean multiLine) {
        EditText e = new EditText(c);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        e.setTextColor(FG);
        e.setHintTextColor(FAINT);
        e.setHint(hint);
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(c, 10));
        shape.setColor(FIELD);
        shape.setStroke(dp(c, 1), LINE);
        e.setBackground(shape);
        int type = android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        if (multiLine) {
            type |= android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE;
            e.setMinLines(2);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else {
            e.setSingleLine(true);
        }
        e.setInputType(type);
        return e;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1) / 2)));
        return v;
    }

    static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams marginTop(Context c, float top) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = dp(c, top);
        return lp;
    }

    static AlertDialog.Builder dialog(Context c) {
        return new AlertDialog.Builder(c, android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }

    /** A vertical root that keeps clear of the status bar, navigation bar, cut-outs and keyboard. */
    static LinearLayout root(Activity a) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        applyInsets(root);
        return root;
    }

    @SuppressWarnings("deprecation")
    static void applyInsets(View root) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int l;
            int t;
            int r;
            int b;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                l = i.left;
                t = i.top;
                r = i.right;
                b = i.bottom;
            } else {
                l = insets.getSystemWindowInsetLeft();
                t = insets.getSystemWindowInsetTop();
                r = insets.getSystemWindowInsetRight();
                b = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(l, t, r, b);
            return insets;
        });
    }

    static String plural(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }
}
