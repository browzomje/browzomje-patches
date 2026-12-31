package app.browzomje.extension.pinterest;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;

/** Additional actions around the native row; the original row's click listener is untouched. */
public final class AccountSwitcherActions {
    private static final String STORE = "PREF_MY_USER_USER_ACCOUNTS_4";
    private AccountSwitcherActions() {}

    /** Observer of every saved-account row Pinterest binds; used by the account lock to switch. */
    interface RowListener { void onRow(View row, String id, boolean current); }
    static volatile RowListener rowListener;

    /** Observer of manual taps on an inactive saved-account row or its switch button. */
    interface SwitchClickListener { void onSwitchClick(String id); }
    static volatile SwitchClickListener switchClickListener;

    public static void bindInactive(Object row, Object model) {
        bind(row, model, false);
    }

    public static void bind(Object object, Object model, boolean current) {
        if (!(object instanceof View) || model == null) return;
        View row = (View) object;
        try {
            Object value = model.getClass().getField("a").get(model);
            if (!(value instanceof String) || !((String) value).matches("[0-9]+")) return;
            String id = (String) value;
            RowListener listener = rowListener;
            if (listener != null) listener.onRow(row, id, current);
            row.post(() -> decorate(row, id, current));
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            // An unrecognized row keeps its native behavior and layout.
        }
    }

    private static void decorate(View row, String id, boolean current) {
        if (!(row.getParent() instanceof ViewGroup)) return;
        if (row.getParent() instanceof ActionsRow) {
            ActionsRow actions = (ActionsRow) row.getParent();
            actions.bind(id, current);
            return;
        }
        if (current) return; // The current account retains Pinterest's native check mark.
        ViewGroup parent = (ViewGroup) row.getParent();
        int index = parent.indexOfChild(row);
        ViewGroup.LayoutParams original = row.getLayoutParams();
        ActionsRow actions = new ActionsRow(row);
        parent.removeView(row);
        actions.addView(row, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        parent.addView(actions, index, original);
        actions.bind(id, false);
    }

    /** Resolution-independent icon; raw vector XML requires compiled Android attributes. */
    private static final class AccountSwitchIcon extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path shapes = new Path();
        final int size;
        AccountSwitchIcon(int size) {
            this.size = size;
            paint.setColor(Color.WHITE);
            shapes.moveTo(2, 16); shapes.lineTo(2, 14);
            shapes.cubicTo(2, 11, 5, 9.5f, 8, 9.5f);
            shapes.cubicTo(11, 9.5f, 14, 11, 14, 14);
            shapes.lineTo(14, 16); shapes.close();
            shapes.moveTo(15, 9.5f);
            shapes.cubicTo(19, 9.5f, 22, 11, 22, 14);
            shapes.lineTo(22, 16); shapes.lineTo(16, 16); shapes.lineTo(16, 14);
            shapes.cubicTo(16, 12.2f, 15.6f, 10.7f, 15, 9.5f); shapes.close();
            shapes.moveTo(8, 17); shapes.lineTo(4, 20); shapes.lineTo(8, 23);
            shapes.lineTo(8, 21); shapes.lineTo(16, 21); shapes.lineTo(16, 23);
            shapes.lineTo(20, 20); shapes.lineTo(16, 17); shapes.lineTo(16, 19);
            shapes.lineTo(8, 19); shapes.close();
        }
        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            int saved = canvas.save();
            canvas.translate(bounds.left, bounds.top);
            canvas.scale(bounds.width() / 24f, bounds.height() / 24f);
            canvas.drawCircle(8, 5, 3, paint);
            canvas.drawCircle(16, 5, 3, paint);
            canvas.drawPath(shapes, paint);
            canvas.restoreToCount(saved);
        }
        @Override public void setTint(int color) { paint.setColor(color); invalidateSelf(); }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
    }

    private static final class ActionsRow extends LinearLayout {
        final View nativeRow;
        final ImageButton remove;
        final ImageButton change;
        String account;
        boolean current;

        ActionsRow(View row) {
            super(row.getContext());
            nativeRow = row;
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            // Build the controls after the native row is inserted, so RTL ordering remains native.
            remove = button("trash_can", MorpheStrings.get("account_remove_title"));
            change = button("account_switch", getContext().getString(getResources().getIdentifier("setting_screen_switch_account", "string", getContext().getPackageName())));
            remove.setOnClickListener(v -> confirm());
            change.setOnClickListener(v -> {
                notifySwitchTap();
                nativeRow.performClick();
            });
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (ev != null && ev.getAction() == MotionEvent.ACTION_DOWN) {
                boolean onRemove = remove.getVisibility() == VISIBLE
                        && ev.getX() >= remove.getLeft() && ev.getX() <= remove.getRight()
                        && ev.getY() >= remove.getTop() && ev.getY() <= remove.getBottom();
                if (!onRemove) notifySwitchTap();
            }
            return false;
        }

        private void notifySwitchTap() {
            SwitchClickListener listener = switchClickListener;
            if (listener != null && !current && account != null) {
                listener.onSwitchClick(account);
            }
        }

        void bind(String id, boolean active) {
            account = id;
            current = active;
            if (remove.getParent() == null) {
                addView(change, new LinearLayout.LayoutParams(dp(48), dp(48)));
                addView(remove, new LinearLayout.LayoutParams(dp(48), dp(48)));
            }
            remove.setVisibility(active ? GONE : VISIBLE);
            change.setVisibility(active ? GONE : VISIBLE);
        }

        ImageButton button(String iconName, String label) {
            ImageButton button = new ImageButton(getContext());
            button.setContentDescription(label);
            button.setPadding(dp(12), dp(12), dp(12), dp(12));
            TypedValue value = new TypedValue();
            if (getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, value, true)) {
                button.setBackgroundResource(value.resourceId);
            } else button.setBackgroundColor(Color.TRANSPARENT);
            Drawable drawable = null;
            if (iconName.equals("account_switch")) {
                drawable = new AccountSwitchIcon(dp(24));
            } else {
                int icon = getResources().getIdentifier("ic_vr_" + iconName + "_gestalt", "drawable", getContext().getPackageName());
                if (icon != 0) drawable = getContext().getDrawable(icon);
            }
            if (drawable != null) {
                drawable = drawable.mutate();
                TypedValue tint = new TypedValue();
                if (getContext().getTheme().resolveAttribute(android.R.attr.textColorPrimary, tint, true)) {
                    drawable.setTint(tint.resourceId != 0 ? getResources().getColorStateList(tint.resourceId, getContext().getTheme()).getDefaultColor() : tint.data);
                }
                button.setImageDrawable(drawable);
            }
            return button;
        }

        void confirm() {
            if (current || !nativeRow.isAttachedToWindow()) return;
            String selected = account;
            AccountRemovalDialog.show(getContext(), () -> {
                        if (current || !selected.equals(account) || !nativeRow.isAttachedToWindow()) return;
                        SharedPreferences preferences = getContext().getSharedPreferences(STORE, Context.MODE_PRIVATE);
                        boolean removed = SavedAccountRemoval.remove(new SavedAccountRemoval.Store() {
                            public boolean contains(String id) { return preferences.contains(id); }
                            public boolean remove(String id) {
                                String previous = preferences.getString(id, null);
                                if (preferences.edit().remove(id).commit()) return true;
                                if (previous != null) preferences.edit().putString(id, previous).commit();
                                return false;
                            }
                        }, selected, current, true);
                        if (removed && getParent() instanceof ViewGroup) {
                            ViewGroup parent = (ViewGroup) getParent();
                            parent.removeView(this);
                            if (parent.getChildCount() == 0) {
                                View root = parent.getRootView();
                                int title = getResources().getIdentifier("switchable_accounts_title", "id", getContext().getPackageName());
                                View heading = root.findViewById(title);
                                if (heading != null) heading.setVisibility(GONE);
                                parent.setVisibility(GONE);
                            }
                        } else PinterestUtils.showNativeToast(getContext(), MorpheStrings.get("account_remove_failed"));
                    });
        }

        int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    }
}
