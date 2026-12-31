package app.browzomje.extension.pinterest;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;

/**
 * A number pad with PIN dots, drawn in Pinterest's style (round warm-grey keys, red confirm key).
 * It replaces the system keyboard: digits only, 4 to 12 of them, confirmed with the red key.
 */
final class PinPadView extends LinearLayout {
    interface Listener { void onSubmit(char[] pin); }

    private final LockTheme theme;
    private final LinearLayout dots;
    private final TextView error;
    private final Glyph submit;
    private final char[] digits = new char[AccountLockStore.MAX_LENGTH];
    private int length;
    private boolean busy;
    private Listener listener;

    PinPadView(Context context, LockTheme theme, Listener listener) {
        super(context);
        this.theme = theme;
        this.listener = listener;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);

        dots = new LinearLayout(context);
        dots.setOrientation(HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        addView(dots, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)));

        error = new TextView(context);
        error.setTextSize(13);
        error.setTextColor(theme.error);
        error.setGravity(Gravity.CENTER);
        error.setMinHeight(dp(24));
        addView(error, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int keySize = keySize(context);
        String[][] rows = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}};
        for (String[] row : rows) {
            LinearLayout line = line(context);
            for (String digit : row) line.addView(digitKey(context, digit.charAt(0), keySize), cell(keySize));
            addView(line, wrap());
        }
        LinearLayout last = line(context);
        Glyph backspace = new Glyph(context, Glyph.BACKSPACE, theme.text);
        backspace.setBackground(circle(0x00000000, theme.keyPressed));
        backspace.setOnClickListener(v -> { feedback(v); backspace(); });
        backspace.setOnLongClickListener(v -> { feedback(v); clearPin(); return true; });
        last.addView(backspace, cell(keySize));
        last.addView(digitKey(context, '0', keySize), cell(keySize));
        submit = new Glyph(context, Glyph.CHECK, theme.onAccent);
        submit.setBackground(circle(theme.accent, theme.accent));
        submit.setOnClickListener(v -> { feedback(v); submit(); });
        last.addView(submit, cell(keySize));
        addView(last, wrap());
        refresh();
    }

    void setListener(Listener listener) { this.listener = listener; }

    void setError(String message) { error.setText(message == null ? "" : message); }

    void setBusy(boolean busy) {
        this.busy = busy;
        setAlpha(busy ? 0.6f : 1f);
    }

    /** Forgets the typed digits. */
    void clearPin() {
        Arrays.fill(digits, '\0');
        length = 0;
        refresh();
    }

    void shake() {
        final float d = dp(10);
        dots.animate().translationX(-d).setDuration(45).withEndAction(() ->
                dots.animate().translationX(d).setDuration(60).withEndAction(() ->
                        dots.animate().translationX(-d / 2f).setDuration(60).withEndAction(() ->
                                dots.animate().translationX(0f).setDuration(45)))).start();
    }

    private void press(char digit) {
        if (busy || length >= digits.length) return;
        digits[length++] = digit;
        setError(null);
        refresh();
    }

    private void backspace() {
        if (busy || length == 0) return;
        digits[--length] = '\0';
        refresh();
    }

    private void submit() {
        if (busy || length < AccountLockStore.MIN_LENGTH || listener == null) return;
        char[] pin = Arrays.copyOf(digits, length);
        listener.onSubmit(pin);
    }

    private void refresh() {
        dots.removeAllViews();
        int slots = Math.max(AccountLockStore.MIN_LENGTH, length);
        for (int i = 0; i < slots; i++) {
            View dot = new View(getContext());
            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.OVAL);
            if (i < length) {
                shape.setColor(theme.text);
            } else {
                shape.setColor(0x00000000);
                shape.setStroke(dp(2), theme.dotEmpty);
            }
            dot.setBackground(shape);
            LayoutParams params = new LayoutParams(dp(14), dp(14));
            params.setMargins(dp(8), 0, dp(8), 0);
            dots.addView(dot, params);
        }
        submit.setAlpha(length >= AccountLockStore.MIN_LENGTH ? 1f : 0.35f);
    }

    private View digitKey(Context context, final char digit, int size) {
        TextView key = new TextView(context);
        key.setText(String.valueOf(digit));
        key.setTextSize(28);
        key.setTextColor(theme.text);
        key.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        key.setGravity(Gravity.CENTER);
        key.setBackground(circle(theme.key, theme.keyPressed));
        key.setOnClickListener(v -> { feedback(v); press(digit); });
        return key;
    }

    private static StateListDrawable circle(int normal, int pressed) {
        GradientDrawable idle = new GradientDrawable();
        idle.setShape(GradientDrawable.OVAL);
        idle.setColor(normal);
        GradientDrawable down = new GradientDrawable();
        down.setShape(GradientDrawable.OVAL);
        down.setColor(pressed);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] {android.R.attr.state_pressed}, down);
        states.addState(new int[] {}, idle);
        return states;
    }

    private LinearLayout line(Context context) {
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(HORIZONTAL);
        line.setGravity(Gravity.CENTER);
        return line;
    }

    /**
     * Rows must be as wide as their keys. The default for a vertical LinearLayout is match-parent, and
     * when the pad itself wraps its content the pad is only as wide as the dots, which squeezes the rows
     * and pushes the left and right keys off screen.
     */
    private LayoutParams wrap() {
        return new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LayoutParams cell(int size) {
        LayoutParams params = new LayoutParams(size, size);
        params.setMargins(dp(10), dp(7), dp(10), dp(7));
        return params;
    }

    private static void feedback(View view) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    /** Keys shrink on short or narrow screens so the whole pad always fits. */
    private int keySize(Context context) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        float heightDp = metrics.heightPixels / metrics.density;
        float widthDp = metrics.widthPixels / metrics.density;
        // Three keys plus their margins must fit the width, also inside a dialog.
        float dp = Math.max(48f, Math.min(Math.min(76f, (heightDp - 330f) / 4.4f), (widthDp - 150f) / 3f));
        return Math.round(dp * metrics.density);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Backspace and confirm icons, drawn with paths so no font or icon resource is needed. */
    private static final class Glyph extends View {
        static final int BACKSPACE = 0;
        static final int CHECK = 1;
        private final int kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Glyph(Context context, int kind, int color) {
            super(context);
            this.kind = kind;
            setClickable(true);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(2.2f * context.getResources().getDisplayMetrics().density);
            paint.setColor(color);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            path.reset();
            if (kind == CHECK) {
                path.moveTo(0.30f * w, 0.52f * h);
                path.lineTo(0.45f * w, 0.67f * h);
                path.lineTo(0.72f * w, 0.35f * h);
            } else {
                path.moveTo(0.28f * w, 0.50f * h);
                path.lineTo(0.42f * w, 0.30f * h);
                path.lineTo(0.76f * w, 0.30f * h);
                path.lineTo(0.76f * w, 0.70f * h);
                path.lineTo(0.42f * w, 0.70f * h);
                path.close();
                path.moveTo(0.52f * w, 0.42f * h);
                path.lineTo(0.66f * w, 0.58f * h);
                path.moveTo(0.66f * w, 0.42f * h);
                path.lineTo(0.52f * w, 0.58f * h);
            }
            canvas.drawPath(path, paint);
        }
    }
}
