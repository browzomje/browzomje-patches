package app.browzomje.extension.pinterest;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Full-screen lock shown on fresh launches, account switches, and after the configured background
 * timeout has elapsed.
 *
 * <p>The PIN typed here selects the account: each saved account can have a PIN (multiple accounts
 * may share the same PIN, showing a chooser when more than one matches), and a verified match asks
 * {@link AccountSwitchBridge} to make that account active before unlocking. Saved accounts without
 * a PIN are shown below the keypad so they can still be opened directly.
 */
public final class AccountLock {
    private AccountLock() {}

    static final String PREFS = "morphe_account_lock";
    private static final String CHANNEL = "account-lock";

    private static boolean unlocked;
    private static String authenticatedAccountId;
    private static long authenticatedAt = -1L;
    private static Dialog dialog;
    private static PinPadView currentPad;
    private static boolean lifecycleRegistered;
    private static long backgroundedAt = -1L;
    private static final Set<Activity> SECURED = Collections.newSetFromMap(new WeakHashMap<Activity, Boolean>());
    private static final Set<Activity> STARTED = Collections.newSetFromMap(new WeakHashMap<Activity, Boolean>());

    /** Replaced with {@code true} by the patch; the settings row stays hidden otherwise. */
    public static boolean isAvailable() { return false; }

    static boolean isActive(Context context) {
        return AccountLockStore.isEnabled(kv(context));
    }

    static void markAccountAuthenticated(String id) {
        authenticatedAccountId = id;
        authenticatedAt = SystemClock.elapsedRealtime();
    }

    private static void clearSession() {
        authenticatedAccountId = null;
        authenticatedAt = -1L;
    }

    static boolean isAccountSessionOpen(Context context, String id) {
        if (!unlocked || id == null || !id.equals(authenticatedAccountId) || authenticatedAt < 0) return false;
        long limit = AccountLockStore.timeoutMs(kv(context));
        return limit > 0 && (SystemClock.elapsedRealtime() - authenticatedAt) < limit;
    }

    static AccountLockStore.Kv kv(Context context) {
        final SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return new AccountLockStore.Kv() {
            @Override public String get(String key) { return prefs.getString(key, null); }
            @Override public Map<String, String> all() {
                Map<String, String> out = new HashMap<>();
                for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                    if (entry.getValue() instanceof String) out.put(entry.getKey(), (String) entry.getValue());
                }
                return out;
            }
            @Override public void put(String key, String value) { prefs.edit().putString(key, value).commit(); }
            @Override public void remove(String key) { prefs.edit().remove(key).commit(); }
        };
    }

    /** Called at the start of MainActivity.onCreate. */
    public static void onMainCreate(Object owner, Object savedState) {
        if (!(owner instanceof Activity)) return;
        final Activity activity = (Activity) owner;
        boolean active = false;
        try {
            AccountSwitchBridge.install();
            registerLifecycle(activity);
            active = isActive(activity);
            applySecure(activity);
            if (AccountSwitchBridge.onMainRecreated(activity)) {
                // MainActivity was recreated by a confirmed switch triggered from the lock screen.
                AccountNames.clearCurrent(activity);
                unlocked = true;
                return;
            }
            if (!active) {
                unlocked = true;
                return;
            }
            // Any fresh MainActivity creation (including manual account switches inside Pinterest)
            // re-locks immediately so switching back to a locked account always requires its PIN.
            if (savedState == null) {
                unlocked = false;
                clearSession();
                AccountNames.clearCurrent(activity);
            }
            if (unlocked) {
                return;
            }
            showOrFailClosed(activity);
        } catch (RuntimeException failure) {
            MorpheLog.w(CHANNEL, "lock setup failed");
            if (active) failClosed(activity);
            else unlocked = true;
        }
    }

    private static void showOrFailClosed(final Activity activity) {
        try {
            show(activity);
        } catch (RuntimeException early) {
            new Handler(Looper.getMainLooper()).post(() -> {
                if (unlocked || activity.isFinishing() || activity.isDestroyed()) return;
                try {
                    show(activity);
                } catch (RuntimeException retryFailed) {
                    MorpheLog.w(CHANNEL, "lock UI unavailable");
                    failClosed(activity);
                }
            });
        }
    }

    private static void failClosed(Activity activity) {
        unlocked = false;
        clearSession();
        try {
            activity.moveTaskToBack(true);
            activity.finishAffinity();
        } catch (RuntimeException ignored) {
            // Stay locked even if the activity cannot be closed here.
        }
    }

    /**
     * Tracks when no activity of the app is started any more (the app is in the background) and locks
     * again once the configured timeout has elapsed (0 = lock immediately on return).
     */
    private static void registerLifecycle(Activity activity) {
        if (lifecycleRegistered) return;
        lifecycleRegistered = true;
        activity.getApplication().registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(Activity started) {
                applySecure(started);
                boolean fromBackground = STARTED.isEmpty();
                STARTED.add(started);
                if (fromBackground && backgroundedAt >= 0) {
                    long away = SystemClock.elapsedRealtime() - backgroundedAt;
                    backgroundedAt = -1L;
                    AccountLockStore.Kv kv = kv(started);
                    long limit = AccountLockStore.timeoutMs(kv);
                    if (away >= limit && unlocked && AccountLockStore.isEnabled(kv)) {
                        unlocked = false;
                        clearSession();
                        MorpheLog.i(CHANNEL, "locked again after " + (away / 1000) + " s in the background");
                    }
                }
                if (!unlocked && (dialog == null || !dialog.isShowing())) {
                    showOrFailClosed(started);
                }
            }

            @Override public void onActivityStopped(Activity stopped) {
                if (STARTED.remove(stopped) && STARTED.isEmpty()) backgroundedAt = SystemClock.elapsedRealtime();
            }

            @Override public void onActivityCreated(Activity a, Bundle state) { applySecure(a); }
            @Override public void onActivityResumed(Activity a) {}
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle state) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }

    static void applySecure(Activity activity) {
        try {
            boolean want = isActive(activity);
            Window window = activity.getWindow();
            if (want) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                SECURED.add(activity);
            } else if (SECURED.remove(activity)) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
        } catch (RuntimeException ignored) {
            // Privacy flag only; never disturb the app.
        }
    }

    private static void show(final Activity activity) {
        if (unlocked || activity.isFinishing() || activity.isDestroyed()) return;
        if (dialog != null) {
            try { dialog.dismiss(); } catch (RuntimeException gone) { /* already detached */ }
            dialog = null;
            currentPad = null;
        }
        final AccountLockStore.Kv kv = kv(activity);
        final LockTheme theme = LockTheme.of(activity);
        final Dialog lock = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar);
        lock.setCancelable(false);
        lock.setCanceledOnTouchOutside(false);
        lock.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == KeyEvent.ACTION_UP) activity.moveTaskToBack(true);
            return true;
        });

        final int side = dp(activity, 24);
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setBackgroundColor(theme.background);
        column.setPadding(side, side, side, side);
        column.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(side, side + insets.getSystemWindowInsetTop(), side,
                    side + insets.getSystemWindowInsetBottom());
            return insets;
        });

        column.addView(spacer(activity));
        Drawable appIcon = appIcon(activity);
        if (appIcon != null) {
            ImageView icon = new ImageView(activity);
            icon.setImageDrawable(appIcon);
            icon.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            });
            icon.setClipToOutline(true);
            column.addView(icon, new LinearLayout.LayoutParams(dp(activity, 60), dp(activity, 60)));
        }
        TextView title = text(activity, MorpheStrings.get("account_lock_enter_pin"), 22, theme.text);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(activity, 18), 0, 0);
        column.addView(title);
        TextView subtitle = text(activity, MorpheStrings.get("account_lock_locked_subtitle"), 14, theme.secondary);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, dp(activity, 6), 0, dp(activity, 20));
        column.addView(subtitle);

        final PinPadView pad = new PinPadView(activity, theme, null);
        pad.setListener(pin -> attempt(activity, kv, lock, pad, pin));
        column.addView(pad, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // Let the user switch directly to any saved account that does not have a PIN set.
        Map<String, String> unlockedList = AccountLockSettings.unlockedAccounts(activity);
        if (!unlockedList.isEmpty()) {
            column.addView(buildUnlockedSwitcher(activity, lock, pad, theme, unlockedList));
        }

        column.addView(spacer(activity));

        lock.setContentView(column);
        Window window = lock.getWindow();
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE
                    | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(theme.background);
            window.setNavigationBarColor(theme.background);
            styleBars(window, theme);
        }
        dialog = lock;
        currentPad = pad;
        lock.show();
        column.requestApplyInsets();
        long remaining = AccountLockStore.lockoutRemaining(kv, System.currentTimeMillis());
        if (remaining > 0) pad.setError(waitMessage(remaining));
    }

    private static View buildUnlockedSwitcher(final Activity activity, final Dialog lock, final PinPadView pad,
                                              LockTheme theme, Map<String, String> accounts) {
        LinearLayout section = new LinearLayout(activity);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams sectionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sectionParams.topMargin = dp(activity, 20);
        section.setLayoutParams(sectionParams);

        TextView label = text(activity, MorpheStrings.get("account_lock_open_unlocked"), 12, theme.secondary);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, 0, 0, dp(activity, 10));
        section.addView(label);

        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        int chipGap = dp(activity, 8);
        for (final Map.Entry<String, String> entry : accounts.entrySet()) {
            final String accountId = entry.getKey();
            String accountName = entry.getValue();
            LinearLayout chip = new LinearLayout(activity);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(activity, 8), dp(activity, 6), dp(activity, 12), dp(activity, 6));
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dp(activity, 999));
            bg.setColor(theme.key);
            bg.setStroke(Math.max(1, dp(activity, 1)), theme.border);
            chip.setBackground(bg);
            chip.setClickable(true);
            chip.setFocusable(true);

            View avatar = AccountNames.avatarView(activity, accountId, accountName, dp(activity, 26), theme);
            chip.addView(avatar, new LinearLayout.LayoutParams(dp(activity, 26), dp(activity, 26)));

            TextView name = text(activity, accountName, 13, theme.text);
            name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setMaxWidth(dp(activity, 140));
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nameParams.setMarginStart(dp(activity, 8));
            chip.addView(name, nameParams);

            chip.setOnClickListener(v -> switchToAccount(activity, lock, pad, accountId, false));
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chipParams.setMargins(chipGap / 2, 0, chipGap / 2, 0);
            row.addView(chip, chipParams);
        }
        scroll.addView(row);
        section.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return section;
    }

    private static void attempt(final Activity activity, final AccountLockStore.Kv kv, final Dialog lock,
            final PinPadView pad, final char[] pin) {
        long now = System.currentTimeMillis();
        long remaining = AccountLockStore.lockoutRemaining(kv, now);
        if (remaining > 0) {
            java.util.Arrays.fill(pin, '\0');
            pad.clearPin();
            pad.setError(waitMessage(remaining));
            pad.shake();
            return;
        }
        pad.setBusy(true);
        pad.setError(null);
        // PBKDF2 is deliberately slow: keep it off the UI thread.
        new Thread(() -> {
            final List<String> matches = AccountLockStore.matchAll(kv, pin);
            java.util.Arrays.fill(pin, '\0');
            activity.runOnUiThread(() -> {
                if (matches.isEmpty()) {
                    pad.setBusy(false);
                    pad.clearPin();
                    AccountLockStore.recordFailure(kv, System.currentTimeMillis());
                    long wait = AccountLockStore.lockoutRemaining(kv, System.currentTimeMillis());
                    pad.setError(wait > 0 ? waitMessage(wait) : MorpheStrings.get("account_lock_wrong_pin"));
                    pad.shake();
                    return;
                }
                AccountLockStore.recordSuccess(kv);
                if (matches.size() == 1) {
                    switchToAccount(activity, lock, pad, matches.get(0), true);
                } else {
                    pad.setBusy(false);
                    pad.clearPin();
                    AccountLockSettings.showMatchingAccounts(activity, matches,
                            chosenId -> switchToAccount(activity, lock, pad, chosenId, true));
                }
            });
        }, "morphe-account-lock").start();
    }

    /** Switches to the chosen account and unlocks only once AccountSwitchBridge confirms it. */
    private static void switchToAccount(final Activity activity, final Dialog lock,
                                        final PinPadView pad, final String id,
                                        final boolean authenticatedByPin) {
        pad.setBusy(true);
        pad.clearPin();
        pad.setError(null);
        boolean covered = AccountSwitchBridge.request(activity, id, new AccountSwitchBridge.Callback() {
            @Override public void onConfirmed() {
                unlocked = true;
                if (authenticatedByPin) markAccountAuthenticated(id);
                else clearSession();
                dialog = null;
                currentPad = null;
                MorpheLog.i(CHANNEL, "unlocked");
                try { lock.dismiss(); } catch (RuntimeException gone) { /* already detached */ }
            }

            @Override public void onFailed() {
                unlocked = false;
                clearSession();
                MorpheLog.w(CHANNEL, "account switch unconfirmed; staying locked");
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (dialog != lock || !lock.isShowing()) {
                    showOrFailClosed(activity);
                }
                if (currentPad != null) {
                    currentPad.setBusy(false);
                    currentPad.clearPin();
                    currentPad.setError(MorpheStrings.get("account_lock_switch_failed"));
                    currentPad.shake();
                }
            }
        });
        if (!covered) {
            pad.setBusy(true);
        }
    }

    @android.annotation.TargetApi(30)
    private static void styleBars(Window window, LockTheme theme) {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(theme.dark ? 0 : mask, mask);
            }
        } else {
            int flags = theme.dark ? 0 : (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            window.getDecorView().setSystemUiVisibility(flags);
        }
    }

    private static Drawable appIcon(Context context) {
        try {
            return context.getPackageManager().getApplicationIcon(context.getApplicationInfo());
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private static View spacer(Context context) {
        View space = new View(context);
        space.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
        return space;
    }

    static String waitMessage(long millis) {
        long seconds = (millis + 999) / 1000;
        if (seconds >= 60) {
            return MorpheStrings.get("account_lock_wait_min")
                    .replace("%1", String.valueOf((seconds + 59) / 60));
        }
        return MorpheStrings.get("account_lock_wait_sec")
                .replace("%1", String.valueOf(seconds));
    }

    private static TextView text(Context context, String value, int sp, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        return view;
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
