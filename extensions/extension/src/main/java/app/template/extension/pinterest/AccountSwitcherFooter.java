package app.browzomje.extension.pinterest;

import android.graphics.drawable.Drawable;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.reflect.Method;

/** Append Add Account as the final native account-list row. */
public final class AccountSwitcherFooter {
    private static String routerGetter;
    private static Class<?> transitions;
    private static final String TAG = "morphe.add-account";
    private AccountSwitcherFooter() {}

    public static void configure(String getter, Class<?> transitionType) {
        routerGetter = getter;
        transitions = transitionType;
    }

    public static void schedule(Object fragment, Object object) {
        if (!(object instanceof View)) return;
        View root = (View) object;
        // Append after native account rows have been bound.
        root.post(() -> root.post(() -> bind(fragment, root)));
    }

    private static void bind(Object fragment, View root) {
        View content = root.findViewById(id(root, "account_switcher_modal_container"));
        if (!(content instanceof LinearLayout) || content.findViewWithTag(TAG) != null) return;
        TextView action = new TextView(root.getContext());
        action.setTag(TAG);
        int label = root.getResources().getIdentifier("account_switcher_add_account", "string", root.getContext().getPackageName());
        if (label == 0) return;
        action.setText(root.getContext().getString(label));
        action.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        action.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        // The native list already supplies its 8dp inset; avoid doubling it.
        action.setPadding(0, 0, 0, 0);
        TypedValue color = new TypedValue();
        if (root.getContext().getTheme().resolveAttribute(android.R.attr.textColorPrimary, color, true)) {
            action.setTextColor(color.resourceId != 0 ? root.getResources().getColorStateList(color.resourceId, root.getContext().getTheme()).getDefaultColor() : color.data);
        }
        TypedValue background = new TypedValue();
        if (root.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, background, true)) action.setBackgroundResource(background.resourceId);
        Drawable plus = new AddAccountIcon(dp(root, 48));
        plus.setTint(action.getCurrentTextColor());
        plus.setBounds(0, 0, dp(root, 48), dp(root, 48));
        action.setCompoundDrawablesRelative(plus, null, null, null);
        action.setCompoundDrawablePadding(dp(root, 8));
        action.setOnClickListener(v -> open(fragment, root));
        ((ViewGroup) content).addView(action, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(root, 56)));

    }

    /** Avatar-sized outline with a 1.5dp stroke instead of a scaled Gestalt glyph. */
    private static final class AddAccountIcon extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int size;
        AddAccountIcon(int size) {
            this.size = size;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }
        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            int saved = canvas.save();
            canvas.translate(bounds.left, bounds.top);
            canvas.scale(bounds.width() / 48f, bounds.height() / 48f);
            // Radius includes half the stroke: outer diameter matches native 48dp avatars.
            canvas.drawCircle(24, 24, 23.25f, paint);
            canvas.drawLine(16, 24, 32, 24, paint);
            canvas.drawLine(24, 16, 24, 32, paint);
            canvas.restoreToCount(saved);
        }
        @Override public void setTint(int color) { paint.setColor(color); invalidateSelf(); }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
    }

    private static void open(Object fragment, View root) {
        try {
            Class<?> location = Class.forName("com.pinterest.settingsAccount.framework.screens.SettingsAccountFeatureLocation");
            Object screen = location.getField("SETTINGS_ADD_ACCOUNT").get(null);
            Class<?> screenType = Class.forName("com.pinterest.framework.screens.ScreenLocation");
            Class<?> navigation = Class.forName("com.pinterest.navigation.Navigation");
            Method factory = navigation.getDeclaredMethod("J", screenType, String.class, int.class);
            factory.setAccessible(true);
            Object transition = transitions.getField("DEFAULT_TRANSITION_WITHOUT_ALPHA_ANIMATION").get(null);
            int value = ((Number) transitions.getMethod("getValue").invoke(transition)).intValue();
            Object request = factory.invoke(null, screen, "", value);
            Object router = fragment.getClass().getMethod(routerGetter).invoke(fragment);
            router.getClass().getMethod("c", Object.class).invoke(router, request);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            int message = root.getResources().getIdentifier("oops_something_went_wrong", "string", root.getContext().getPackageName());
            if (message != 0) PinterestUtils.showNativeToast(root.getContext(), root.getContext().getString(message));
        }
    }

    private static int id(View view, String name) { return view.getResources().getIdentifier(name, "id", view.getContext().getPackageName()); }
    private static int dp(View view, int value) { return Math.round(value * view.getResources().getDisplayMetrics().density); }
}
