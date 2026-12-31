package app.browzomje.extension.pinterest;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.Map;
import java.util.TreeMap;

/** Morphe settings row and pure-black Pinterest-styled dialogs for per-account PIN locking. */
final class AccountLockSettings {
    private AccountLockSettings() {}

    interface AccountPicked { void onPicked(String id); }

    private static final String SAVED_ACCOUNTS = "PREF_MY_USER_USER_ACCOUNTS_4";
    private static final int TEXT_PRIMARY = Color.WHITE;
    private static final int TEXT_SECONDARY = Color.parseColor("#9A9A9A");
    private static final int DIVIDER = Color.parseColor("#2A2A2A");

    private static Typeface fontRegular;
    private static Typeface fontBold;
    private static boolean fontsLoaded;

    /** Single persistent dialog container swapped in-place to eliminate flicker and keyboard popups. */
    private static final class DialogSession {
        final Activity activity;
        final LockTheme theme = LockTheme.dark();
        final Dialog dialog;
        final ScrollView scroll;
        Runnable onBack;

        DialogSession(Activity activity) {
            this.activity = activity;
            hideKeyboard(activity);
            dialog = new Dialog(activity);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            scroll = new ScrollView(activity);
            scroll.setVerticalScrollBarEnabled(false);
            dialog.setContentView(scroll);
            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
                int maxWidth = Math.min(
                        activity.getResources().getDisplayMetrics().widthPixels - AccountLock.dp(activity, 28),
                        AccountLock.dp(activity, 420));
                window.setLayout(maxWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            dialog.setOnKeyListener((d, keyCode, event) -> {
                if (keyCode != KeyEvent.KEYCODE_BACK || event.getAction() != KeyEvent.ACTION_UP) {
                    return false;
                }
                if (onBack != null) {
                    onBack.run();
                    return true;
                }
                dialog.dismiss();
                return true;
            });
        }

        void show(View card, Runnable onBack) {
            this.onBack = onBack;
            scroll.removeAllViews();
            scroll.addView(card, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            scroll.scrollTo(0, 0);
            if (!dialog.isShowing() && !activity.isFinishing() && !activity.isDestroyed()) {
                dialog.show();
            }
        }

        void dismiss() {
            onBack = null;
            if (dialog.isShowing()) {
                try { dialog.dismiss(); } catch (RuntimeException ignored) { /* already detached */ }
            }
        }
    }

    private static void hideKeyboard(Activity activity) {
        try {
            View focused = activity.getCurrentFocus();
            if (focused != null) {
                focused.clearFocus();
                InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
            }
        } catch (RuntimeException ignored) {
            // Best-effort only.
        }
    }

    static Typeface regularFont(Context context) {
        ensureFonts(context);
        return fontRegular != null ? fontRegular : Typeface.DEFAULT;
    }

    static Typeface boldFont(Context context) {
        ensureFonts(context);
        return fontBold != null ? fontBold : Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    private static void ensureFonts(Context context) {
        if (fontsLoaded) return;
        fontsLoaded = true;
        fontRegular = loadPinterestFont(context, "pin_sans_regular");
        fontBold = loadPinterestFont(context, "pin_sans_bold");
    }

    @android.annotation.TargetApi(26)
    private static Typeface loadPinterestFont(Context context, String name) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null;
        try {
            int id = context.getResources().getIdentifier(name, "font", context.getPackageName());
            if (id != 0) return context.getResources().getFont(id);
        } catch (Throwable ignored) {
            // Fall back to system sans-serif below.
        }
        return null;
    }

    private static Drawable loadPinterestIcon(Context context, String name) {
        if (name == null) return null;
        try {
            int id = context.getResources().getIdentifier(name, "drawable", context.getPackageName());
            if (id != 0) {
                Drawable drawable = context.getDrawable(id);
                return drawable != null ? drawable.mutate() : null;
            }
        } catch (Throwable ignored) {
            // Fall back to vector glyph below.
        }
        return null;
    }

    static void addRow(final Activity activity, LinearLayout parent) {
        ensureFonts(activity);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = AccountLock.dp(activity, 14);
        row.setPadding(0, pad, 0, pad);
        row.setClickable(true);
        row.setFocusable(true);

        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        // Match MorpheSettingsActivity.addToggleRow (16sp Pin Sans Regular, 12sp secondary).
        labels.addView(label(activity, MorpheStrings.get("account_lock_title"), 16, TEXT_PRIMARY, false));
        TextView description = label(activity, MorpheStrings.get("account_lock_description"), 12, TEXT_SECONDARY, false);
        description.setPadding(0, AccountLock.dp(activity, 4), AccountLock.dp(activity, 12), 0);
        labels.addView(description);
        row.addView(labels, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View cogView;
        Drawable nativeCog = loadPinterestIcon(activity, "ic_vr_cog_gestalt");
        if (nativeCog != null) {
            ImageView iv = new ImageView(activity);
            iv.setImageDrawable(nativeCog);
            iv.setColorFilter(TEXT_SECONDARY);
            cogView = iv;
        } else {
            cogView = new IconGlyph(activity, IconGlyph.GEAR, TEXT_SECONDARY);
        }
        cogView.setContentDescription(MorpheStrings.get("account_lock_title"));
        LinearLayout.LayoutParams cogParams = new LinearLayout.LayoutParams(
                AccountLock.dp(activity, 22), AccountLock.dp(activity, 22));
        cogParams.setMarginStart(AccountLock.dp(activity, 8));
        row.addView(cogView, cogParams);

        row.setOnClickListener(v -> showAccounts(new DialogSession(activity)));
        parent.addView(row);
        View divider = new View(activity);
        divider.setBackgroundColor(DIVIDER);
        parent.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                AccountLock.dp(activity, 1)));
    }

    static String firstLockedAccountId(Context context) {
        AccountLockStore.Kv kv = AccountLock.kv(context);
        for (String id : savedAccounts(context).keySet()) {
            if (AccountLockStore.hasPassword(kv, id)) return id;
        }
        return null;
    }

    static String accountDisplayName(Context context, String id) {
        if (id == null) return "";
        String name = savedAccounts(context).get(id);
        return name != null ? name : ("Account " + id);
    }

    private static Map<String, String> savedAccounts(Context context) {
        Map<String, String> accounts = new TreeMap<>();
        Map<String, ?> all = context.getSharedPreferences(SAVED_ACCOUNTS, Context.MODE_PRIVATE).getAll();
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            if (!AccountLockStore.validId(entry.getKey())) continue;
            accounts.put(entry.getKey(), displayName(context, entry.getKey(), entry.getValue()));
        }
        return accounts;
    }

    private static String displayName(Context context, String id, Object stored) {
        String learned = AccountNames.get(context, id);
        if (learned != null && !learned.isEmpty()) return learned;
        if (stored instanceof String) {
            try {
                Object json = new JSONObject((String) stored);
                for (String key : new String[] {"username", "full_name", "first_name", "display_name"}) {
                    String name = findString(json, key, 0);
                    if (name != null) return name;
                }
            } catch (Exception notJson) {
                // Unknown layout: fall back to the id below.
            }
        }
        return "Account " + id;
    }

    private static String findString(Object node, String key, int depth) {
        if (depth > 4) return null;
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            String direct = object.optString(key, "");
            if (!direct.isEmpty() && !direct.equals("null")) return direct;
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String found = findString(object.opt(keys.next()), key, depth + 1);
                if (found != null) return found;
            }
        } else if (node instanceof org.json.JSONArray) {
            org.json.JSONArray array = (org.json.JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                String found = findString(array.opt(i), key, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static String timeoutLabel(int minutes) {
        if (minutes <= 0) return MorpheStrings.get("account_lock_timeout_immediate");
        if (minutes < 60) return MorpheStrings.get("account_lock_timeout_min").replace("%1", String.valueOf(minutes));
        if (minutes == 60) return MorpheStrings.get("account_lock_timeout_hour");
        return MorpheStrings.get("account_lock_timeout_hours").replace("%1", String.valueOf(minutes / 60));
    }

    private static LinearLayout newCard(Activity activity, LockTheme theme, int padHorizontalDp, int padVerticalDp) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        int ph = AccountLock.dp(activity, padHorizontalDp);
        int pv = AccountLock.dp(activity, padVerticalDp);
        card.setPadding(ph, pv, ph, pv);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(theme.surface);
        bg.setCornerRadius(AccountLock.dp(activity, 24));
        bg.setStroke(Math.max(1, AccountLock.dp(activity, 1)), theme.border);
        card.setBackground(bg);
        return card;
    }

    private static LinearLayout pillButton(Activity activity, String text, int iconKind,
                                           int bgColor, int textColor, int borderColor) {
        LinearLayout btn = new LinearLayout(activity);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(AccountLock.dp(activity, 18), AccountLock.dp(activity, 10),
                AccountLock.dp(activity, 18), AccountLock.dp(activity, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(AccountLock.dp(activity, 999));
        if (borderColor != 0) bg.setStroke(Math.max(1, AccountLock.dp(activity, 1)), borderColor);
        btn.setBackground(bg);
        btn.setClickable(true);
        btn.setFocusable(true);
        if (iconKind >= 0) {
            IconGlyph icon = new IconGlyph(activity, iconKind, textColor);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                    AccountLock.dp(activity, 16), AccountLock.dp(activity, 16));
            ip.setMarginEnd(AccountLock.dp(activity, 8));
            btn.addView(icon, ip);
        }
        btn.addView(label(activity, text, 14, textColor, true));
        return btn;
    }

    /** Shown from the lock screen "Switch account" button; highlights the currently selected account. */
    static void showAccountSwitcher(final Activity activity, final String currentId,
                                    final AccountPicked onPicked) {
        ensureFonts(activity);
        final DialogSession session = new DialogSession(activity);
        final LockTheme theme = session.theme;
        LinearLayout card = newCard(activity, theme, 20, 20);
        Map<String, String> all = savedAccounts(activity);

        card.addView(headerWithBack(activity, MorpheStrings.get("account_lock_switch_account"), 19, 12,
                session::dismiss));

        for (final Map.Entry<String, String> entry : all.entrySet()) {
            final String id = entry.getKey();
            String name = entry.getValue();
            boolean selected = id.equals(currentId);
            LinearLayout item = new LinearLayout(activity);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(AccountLock.dp(activity, 10), AccountLock.dp(activity, 10),
                    AccountLock.dp(activity, 12), AccountLock.dp(activity, 10));
            if (selected) {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0xFF1F1F1F);
                bg.setCornerRadius(AccountLock.dp(activity, 14));
                item.setBackground(bg);
            }
            item.setClickable(true);
            item.setFocusable(true);
            item.addView(AccountNames.avatarView(activity, id, name, AccountLock.dp(activity, 42), theme),
                    new LinearLayout.LayoutParams(AccountLock.dp(activity, 42), AccountLock.dp(activity, 42)));
            TextView nameView = label(activity, name, 16, theme.text, selected);
            nameView.setSingleLine(true);
            nameView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            np.setMarginStart(AccountLock.dp(activity, 14));
            np.setMarginEnd(AccountLock.dp(activity, 10));
            item.addView(nameView, np);
            if (selected) {
                item.addView(new IconGlyph(activity, IconGlyph.CHECK, Color.WHITE),
                        new LinearLayout.LayoutParams(AccountLock.dp(activity, 18), AccountLock.dp(activity, 18)));
            }
            item.setOnClickListener(v -> {
                session.dismiss();
                onPicked.onPicked(id);
            });
            card.addView(item);
        }

        session.show(card, null);
    }

    private static void verifyAccountPin(final DialogSession session, final String id, final String name) {
        showPinPrompt(session, id, name, MorpheStrings.get("account_lock_verify_pin"),
                () -> {
                    AccountLock.markAccountAuthenticated(id);
                    showAccountActions(session, id, name);
                },
                () -> showAccounts(session));
    }

    private static FrameLayout backButton(Activity activity, Runnable onClick) {
        FrameLayout backTouch = new FrameLayout(activity);
        backTouch.setClickable(true);
        backTouch.setFocusable(true);
        backTouch.setContentDescription(MorpheStrings.get("button_back"));
        View arrowView;
        Drawable nativeArrow = loadPinterestIcon(activity, "ic_vr_arrow_left_gestalt");
        if (nativeArrow != null) {
            nativeArrow.setAutoMirrored(true);
            ImageView iv = new ImageView(activity);
            iv.setImageDrawable(nativeArrow);
            iv.setColorFilter(Color.WHITE);
            arrowView = iv;
        } else {
            arrowView = new IconGlyph(activity, IconGlyph.BACK, Color.WHITE);
        }
        backTouch.addView(arrowView, new FrameLayout.LayoutParams(
                AccountLock.dp(activity, 20), AccountLock.dp(activity, 20), Gravity.CENTER));
        backTouch.setOnClickListener(v -> onClick.run());
        return backTouch;
    }

    private static LinearLayout headerWithBack(Activity activity, String titleText, int titleSp,
                                               int bottomPadDp, Runnable onBack) {
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, AccountLock.dp(activity, bottomPadDp));
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                AccountLock.dp(activity, 36), AccountLock.dp(activity, 36));
        backParams.setMarginStart(-AccountLock.dp(activity, 6));
        backParams.setMarginEnd(AccountLock.dp(activity, 6));
        header.addView(backButton(activity, onBack), backParams);
        if (titleText != null) {
            header.addView(label(activity, titleText, titleSp, TEXT_PRIMARY, true),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return header;
    }

    private static void showAccountActions(final DialogSession session, final String id, final String name) {
        final Activity activity = session.activity;
        final LockTheme theme = session.theme;
        LinearLayout card = newCard(activity, theme, 20, 20);
        card.setGravity(Gravity.CENTER_HORIZONTAL);

        card.addView(headerWithBack(activity, null, 18, 4, () -> showAccounts(session)),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.addView(AccountNames.avatarView(activity, id, name, AccountLock.dp(activity, 56), theme),
                new LinearLayout.LayoutParams(AccountLock.dp(activity, 56), AccountLock.dp(activity, 56)));

        TextView title = label(activity, name, 19, theme.text, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, AccountLock.dp(activity, 10), 0, AccountLock.dp(activity, 18));
        card.addView(title);

        card.addView(actionRow(activity, theme, IconGlyph.EDIT,
                MorpheStrings.get("account_lock_change_pin"), Color.WHITE,
                () -> editPassword(session, id, name)));

        LinearLayout disableRow = actionRow(activity, theme, IconGlyph.UNLOCK,
                MorpheStrings.get("account_lock_disable_pin"), Color.WHITE, () -> {
                    AccountLockStore.clear(AccountLock.kv(activity), id);
                    AccountLock.applySecure(activity);
                    showAccounts(session);
                });
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dp.topMargin = AccountLock.dp(activity, 10);
        card.addView(disableRow, dp);

        session.show(card, () -> showAccounts(session));
    }

    private static LinearLayout actionRow(Activity activity, LockTheme theme, int iconKind,
                                          String text, int iconColor, Runnable onClick) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(AccountLock.dp(activity, 16), AccountLock.dp(activity, 14),
                AccountLock.dp(activity, 16), AccountLock.dp(activity, 14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1A1A1A);
        bg.setCornerRadius(AccountLock.dp(activity, 16));
        bg.setStroke(Math.max(1, AccountLock.dp(activity, 1)), theme.border);
        row.setBackground(bg);
        row.setClickable(true);
        row.setFocusable(true);
        IconGlyph icon = new IconGlyph(activity, iconKind, iconColor);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                AccountLock.dp(activity, 20), AccountLock.dp(activity, 20));
        ip.setMarginEnd(AccountLock.dp(activity, 14));
        row.addView(icon, ip);
        row.addView(label(activity, text, 15, theme.text, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private static void showPinPrompt(final DialogSession session, final String accountId, final String accountName,
                                      final String hintText, final Runnable onVerified,
                                      final Runnable onCancel) {
        final Activity activity = session.activity;
        final AccountLockStore.Kv kv = AccountLock.kv(activity);
        final LockTheme theme = session.theme;
        LinearLayout card = newCard(activity, theme, 20, 20);
        card.setGravity(Gravity.CENTER_HORIZONTAL);

        card.addView(headerWithBack(activity, null, 18, 2, onCancel),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.addView(AccountNames.avatarView(activity, accountId, accountName, AccountLock.dp(activity, 56), theme),
                new LinearLayout.LayoutParams(AccountLock.dp(activity, 56), AccountLock.dp(activity, 56)));

        TextView title = label(activity, accountName, 19, theme.text, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, AccountLock.dp(activity, 10), 0, 0);
        card.addView(title);

        TextView hint = label(activity, hintText, 13, theme.secondary, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, AccountLock.dp(activity, 12), 0, AccountLock.dp(activity, 18));
        card.addView(hint);

        final PinPadView pinPad = new PinPadView(activity, theme, null);
        pinPad.setListener(pin -> {
            long now = System.currentTimeMillis();
            long remaining = AccountLockStore.lockoutRemaining(kv, now);
            if (remaining > 0) {
                java.util.Arrays.fill(pin, '\0');
                pinPad.clearPin();
                pinPad.setError(AccountLock.waitMessage(remaining));
                pinPad.shake();
                return;
            }
            pinPad.setBusy(true);
            pinPad.setError(null);
            new Thread(() -> {
                final boolean ok = AccountLockStore.verifyAccount(kv, accountId, pin);
                java.util.Arrays.fill(pin, '\0');
                activity.runOnUiThread(() -> {
                    pinPad.setBusy(false);
                    pinPad.clearPin();
                    if (!ok) {
                        AccountLockStore.recordFailure(kv, System.currentTimeMillis());
                        long wait = AccountLockStore.lockoutRemaining(kv, System.currentTimeMillis());
                        pinPad.setError(wait > 0 ? AccountLock.waitMessage(wait)
                                : MorpheStrings.get("account_lock_wrong_pin"));
                        pinPad.shake();
                        return;
                    }
                    AccountLockStore.recordSuccess(kv);
                    onVerified.run();
                });
            }, "morphe-account-lock-verify").start();
        });
        card.addView(pinPad, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        session.show(card, onCancel);
        long remaining = AccountLockStore.lockoutRemaining(kv, System.currentTimeMillis());
        if (remaining > 0) pinPad.setError(AccountLock.waitMessage(remaining));
    }

    /** Timeout picker swapped in-place with a native left back arrow and no Cancel button. */
    private static void showTimeoutPicker(final DialogSession session) {
        final Activity activity = session.activity;
        final AccountLockStore.Kv kv = AccountLock.kv(activity);
        final int current = AccountLockStore.timeoutMinutes(kv);
        final LockTheme theme = session.theme;
        LinearLayout card = newCard(activity, theme, 20, 20);

        card.addView(headerWithBack(activity, MorpheStrings.get("account_lock_timeout_title"), 18, 12,
                () -> showAccounts(session)));

        for (final int minutes : AccountLockStore.TIMEOUT_OPTIONS_MIN) {
            boolean selected = minutes == current;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AccountLock.dp(activity, 14), AccountLock.dp(activity, 12),
                    AccountLock.dp(activity, 14), AccountLock.dp(activity, 12));
            if (selected) {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0xFF1F1F1F);
                bg.setCornerRadius(AccountLock.dp(activity, 14));
                row.setBackground(bg);
            }
            row.setClickable(true);
            row.setFocusable(true);
            row.addView(label(activity, timeoutLabel(minutes), 15, theme.text, selected),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (selected) {
                row.addView(new IconGlyph(activity, IconGlyph.CHECK, Color.WHITE),
                        new LinearLayout.LayoutParams(AccountLock.dp(activity, 18), AccountLock.dp(activity, 18)));
            }
            row.setOnClickListener(v -> {
                AccountLockStore.setTimeoutMinutes(kv, minutes);
                showAccounts(session);
            });
            card.addView(row);
        }

        session.show(card, () -> showAccounts(session));
    }

    private static void showAccounts(final DialogSession session) {
        final Activity activity = session.activity;
        final AccountLockStore.Kv kv = AccountLock.kv(activity);
        final Map<String, String> accounts = savedAccounts(activity);
        final LockTheme theme = session.theme;
        LinearLayout card = newCard(activity, theme, 20, 20);

        card.addView(headerWithBack(activity, MorpheStrings.get("account_lock_title"), 19, 14,
                session::dismiss));

        // Two-line timeout box so long localized values always fit cleanly with breathing room.
        LinearLayout timeoutRow = new LinearLayout(activity);
        timeoutRow.setOrientation(LinearLayout.VERTICAL);
        timeoutRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        timeoutRow.setPadding(AccountLock.dp(activity, 14), AccountLock.dp(activity, 12),
                AccountLock.dp(activity, 14), AccountLock.dp(activity, 12));
        GradientDrawable timeoutBg = new GradientDrawable();
        timeoutBg.setColor(0xFF1A1A1A);
        timeoutBg.setCornerRadius(AccountLock.dp(activity, 16));
        timeoutBg.setStroke(Math.max(1, AccountLock.dp(activity, 1)), theme.border);
        timeoutRow.setBackground(timeoutBg);
        timeoutRow.setClickable(true);
        timeoutRow.setFocusable(true);
        timeoutRow.addView(label(activity, MorpheStrings.get("account_lock_timeout_title"), 14, theme.text, false));
        TextView timeoutVal = label(activity, timeoutLabel(AccountLockStore.timeoutMinutes(kv)), 13, theme.secondary, false);
        timeoutVal.setPadding(0, AccountLock.dp(activity, 4), 0, 0);
        timeoutRow.addView(timeoutVal);
        timeoutRow.setOnClickListener(v -> showTimeoutPicker(session));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.bottomMargin = AccountLock.dp(activity, 14);
        card.addView(timeoutRow, tp);

        boolean unnamed = false;
        for (Map.Entry<String, String> account : accounts.entrySet()) {
            if (account.getValue().equals("Account " + account.getKey())) unnamed = true;
        }
        if (unnamed) {
            TextView note = label(activity, MorpheStrings.get("account_lock_usernames_hint"), 12, theme.secondary, false);
            note.setPadding(0, 0, 0, AccountLock.dp(activity, 10));
            card.addView(note);
        }
        if (accounts.isEmpty()) {
            TextView empty = label(activity, MorpheStrings.get("account_lock_no_accounts"), 13, theme.secondary, false);
            empty.setPadding(0, AccountLock.dp(activity, 8), 0, AccountLock.dp(activity, 8));
            card.addView(empty);
        }
        for (final Map.Entry<String, String> account : accounts.entrySet()) {
            final String accountId = account.getKey();
            final String accountName = account.getValue();
            final boolean set = AccountLockStore.hasPassword(kv, accountId);

            LinearLayout item = new LinearLayout(activity);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(AccountLock.dp(activity, 6), AccountLock.dp(activity, 10),
                    AccountLock.dp(activity, 6), AccountLock.dp(activity, 10));
            item.setClickable(true);
            item.setFocusable(true);

            item.addView(AccountNames.avatarView(activity, accountId, accountName, AccountLock.dp(activity, 42), theme),
                    new LinearLayout.LayoutParams(AccountLock.dp(activity, 42), AccountLock.dp(activity, 42)));

            TextView nameView = label(activity, accountName, 16, theme.text, false);
            nameView.setSingleLine(true);
            nameView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nameParams.setMarginStart(AccountLock.dp(activity, 14));
            nameParams.setMarginEnd(AccountLock.dp(activity, 10));
            item.addView(nameView, nameParams);

            IconGlyph glyph = new IconGlyph(activity, set ? IconGlyph.LOCK : IconGlyph.UNLOCK,
                    set ? theme.accent : 0xFF666666);
            glyph.setContentDescription(set
                    ? MorpheStrings.get("account_lock_pin_set")
                    : MorpheStrings.get("account_lock_no_pin"));
            item.addView(glyph, new LinearLayout.LayoutParams(AccountLock.dp(activity, 22), AccountLock.dp(activity, 22)));

            item.setOnClickListener(v -> {
                if (!set) {
                    editPassword(session, accountId, accountName);
                } else if (AccountLock.isAccountSessionOpen(activity, accountId)) {
                    showAccountActions(session, accountId, accountName);
                } else {
                    verifyAccountPin(session, accountId, accountName);
                }
            });
            card.addView(item);
        }

        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = AccountLock.dp(activity, 16);
        LinearLayout ok = pillButton(activity, activity.getString(android.R.string.ok),
                IconGlyph.CHECK, theme.accent, theme.onAccent, 0);
        ok.setOnClickListener(v -> session.dismiss());
        footer.addView(ok);
        card.addView(footer, footerParams);

        session.show(card, null);
    }

    private static void editPassword(final DialogSession session, final String id, final String name) {
        final Activity activity = session.activity;
        final AccountLockStore.Kv kv = AccountLock.kv(activity);
        final LockTheme theme = session.theme;
        LinearLayout card = newCard(activity, theme, 20, 20);
        card.setGravity(Gravity.CENTER_HORIZONTAL);

        card.addView(headerWithBack(activity, null, 18, 2, () -> showAccounts(session)),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.addView(AccountNames.avatarView(activity, id, name, AccountLock.dp(activity, 56), theme),
                new LinearLayout.LayoutParams(AccountLock.dp(activity, 56), AccountLock.dp(activity, 56)));

        TextView title = label(activity, name, 19, theme.text, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, AccountLock.dp(activity, 10), 0, 0);
        card.addView(title);

        TextView hint = label(activity, MorpheStrings.get("account_lock_new_pin_hint")
                .replace("%1", String.valueOf(AccountLockStore.MIN_LENGTH))
                .replace("%2", String.valueOf(AccountLockStore.MAX_LENGTH)), 13, theme.secondary, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, AccountLock.dp(activity, 12), 0, AccountLock.dp(activity, 18));
        card.addView(hint);

        final PinPadView pinPad = new PinPadView(activity, theme, null);
        pinPad.setListener(pin -> {
            pinPad.setBusy(true);
            new Thread(() -> {
                final AccountLockStore.SetResult result = AccountLockStore.setPassword(kv, id, pin);
                java.util.Arrays.fill(pin, '\0');
                activity.runOnUiThread(() -> {
                    Toast.makeText(activity, resultMessage(result), Toast.LENGTH_LONG).show();
                    if (result == AccountLockStore.SetResult.OK) AccountLock.markAccountAuthenticated(id);
                    AccountLock.applySecure(activity);
                    showAccounts(session);
                });
            }, "morphe-account-lock-set").start();
        });
        card.addView(pinPad, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        session.show(card, () -> showAccounts(session));
    }

    private static String resultMessage(AccountLockStore.SetResult result) {
        switch (result) {
            case OK: return MorpheStrings.get("account_lock_saved");
            case TOO_SHORT: return MorpheStrings.get("account_lock_too_short")
                    .replace("%1", String.valueOf(AccountLockStore.MIN_LENGTH));
            case TOO_LONG: return MorpheStrings.get("account_lock_too_long")
                    .replace("%1", String.valueOf(AccountLockStore.MAX_LENGTH));
            case NOT_NUMERIC: return MorpheStrings.get("account_lock_not_numeric");
            default: return MorpheStrings.get("account_lock_save_failed");
        }
    }

    private static TextView label(Context context, String text, int sp, int color, boolean bold) {
        ensureFonts(context);
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(fontBold != null ? fontBold : Typeface.create("sans-serif-medium", Typeface.NORMAL));
        } else {
            view.setTypeface(fontRegular != null ? fontRegular : Typeface.DEFAULT);
        }
        return view;
    }

    /** Crisp monochrome vector icons drawn with paths so no extra drawable assets are needed. */
    private static final class IconGlyph extends View {
        static final int LOCK = 0;
        static final int UNLOCK = 1;
        static final int CHECK = 2;
        static final int EDIT = 3;
        static final int GEAR = 4;
        static final int BACK = 5;

        private final int kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF body = new RectF();
        private final Path path = new Path();

        IconGlyph(Context context, int kind, int color) {
            super(context);
            this.kind = kind;
            float stroke = Math.max(1.5f, 1.9f * context.getResources().getDisplayMetrics().density);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(color);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            path.reset();
            if (kind == CHECK) {
                path.moveTo(0.18f * w, 0.54f * h);
                path.lineTo(0.41f * w, 0.76f * h);
                path.lineTo(0.84f * w, 0.26f * h);
                canvas.drawPath(path, paint);
            } else if (kind == BACK) {
                path.moveTo(0.62f * w, 0.20f * h);
                path.lineTo(0.28f * w, 0.50f * h);
                path.lineTo(0.62f * w, 0.80f * h);
                path.moveTo(0.30f * w, 0.50f * h);
                path.lineTo(0.82f * w, 0.50f * h);
                canvas.drawPath(path, paint);
            } else if (kind == GEAR) {
                float cx = w * 0.5f;
                float cy = h * 0.5f;
                float outer = Math.min(w, h) * 0.42f;
                float inner = Math.min(w, h) * 0.30f;
                for (int i = 0; i < 8; i++) {
                    double angle = i * Math.PI / 4.0;
                    float sx = cx + (float) Math.cos(angle) * inner;
                    float sy = cy + (float) Math.sin(angle) * inner;
                    float ex = cx + (float) Math.cos(angle) * outer;
                    float ey = cy + (float) Math.sin(angle) * outer;
                    canvas.drawLine(sx, sy, ex, ey, paint);
                }
                canvas.drawCircle(cx, cy, Math.min(w, h) * 0.28f, paint);
                canvas.drawCircle(cx, cy, Math.min(w, h) * 0.11f, paint);
            } else if (kind == EDIT) {
                path.moveTo(0.20f * w, 0.80f * h);
                path.lineTo(0.26f * w, 0.58f * h);
                path.lineTo(0.66f * w, 0.18f * h);
                path.lineTo(0.82f * w, 0.34f * h);
                path.lineTo(0.42f * w, 0.74f * h);
                path.close();
                canvas.drawPath(path, paint);
                canvas.drawLine(0.56f * w, 0.28f * h, 0.72f * w, 0.44f * h, paint);
            } else {
                float bodyTop = 0.44f * h;
                float bodyBottom = 0.88f * h;
                body.set(0.18f * w, bodyTop, 0.82f * w, bodyBottom);
                float r = 0.10f * w;
                if (kind == LOCK) {
                    canvas.drawRoundRect(body, r, r, fill);
                    path.moveTo(0.32f * w, bodyTop);
                    path.lineTo(0.32f * w, 0.30f * h);
                    path.cubicTo(0.32f * w, 0.12f * h, 0.68f * w, 0.12f * h, 0.68f * w, 0.30f * h);
                    path.lineTo(0.68f * w, bodyTop);
                } else {
                    canvas.drawRoundRect(body, r, r, paint);
                    path.moveTo(0.32f * w, bodyTop);
                    path.lineTo(0.32f * w, 0.28f * h);
                    path.cubicTo(0.32f * w, 0.10f * h, 0.68f * w, 0.10f * h, 0.68f * w, 0.26f * h);
                }
                canvas.drawPath(path, paint);
            }
        }
    }
}
