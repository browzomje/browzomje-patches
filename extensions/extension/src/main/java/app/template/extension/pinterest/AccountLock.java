package app.browzomje.extension.pinterest;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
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
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Full-screen per-account PIN lock.
 *
 * <p>Opens directly into the last active account when it has no PIN or its session is still open;
 * otherwise shows the lock screen for that specific account (avatar, name, PIN pad) and verifies
 * only that account's PIN. A "Switch account" button lets the user pick another saved account,
 * asking for a PIN only if the chosen account has one and its session has expired.
 */
public final class AccountLock {
    private AccountLock() {}

    static final String PREFS = "morphe_account_lock";
    private static final String CHANNEL = "account-lock";

    private static boolean unlocked;
    private static final Map<String, Long> SESSIONS = new HashMap<>();
    private static Dialog dialog;
    private static PinPadView currentPad;
    private static String currentTargetId;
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
        if (AccountLockStore.validId(id)) {
            SESSIONS.put(id, SystemClock.elapsedRealtime());
        }
    }

    static void clearAccountSession(String id) {
        SESSIONS.remove(id);
    }

    static void clearAllSessions() {
        SESSIONS.clear();
    }

    static boolean isAccountSessionOpen(Context context, String id) {
        if (id == null) return false;
        Long at = SESSIONS.get(id);
        if (at == null) return false;
        long limit = AccountLockStore.timeoutMs(kv(context));
        return limit > 0L && (SystemClock.elapsedRealtime() - at) < limit;
    }

    static boolean requiresPin(Context context, String id) {
        return AccountLockStore.hasPassword(kv(context), id) && !isAccountSessionOpen(context, id);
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
                // Switch initiated and authorized by the lock screen itself: keep currentHint intact.
                unlocked = true;
                return;
            }
            if (!active) {
                unlocked = true;
                return;
            }
            String manualTarget = (savedState == null) ? AccountNames.consumeManualSwitchTarget() : null;
            if (manualTarget != null) {
                AccountNames.setCurrent(activity, manualTarget);
                if (!requiresPin(activity, manualTarget)) {
                    unlocked = true;
                    currentTargetId = manualTarget;
                    return;
                }
                unlocked = false;
                showOrFailClosed(activity, manualTarget);
                return;
            }
            boolean manualSwitch = (savedState == null) && AccountNames.consumeRecentManualPicker();
            if (manualSwitch) {
                // Do not trust stale currentHint after the user switched accounts via Pinterest's native picker.
                AccountNames.clearCurrent(activity);
            }
            String activeId = manualSwitch ? null : AccountNames.currentHint(activity);
            if (activeId != null) {
                if (!requiresPin(activity, activeId)) {
                    unlocked = true;
                    return;
                }
                unlocked = false;
                showOrFailClosed(activity, activeId);
                return;
            }
            String fallbackId = AccountLockSettings.firstLockedAccountId(activity);
            if (fallbackId == null) {
                unlocked = true;
                return;
            }
            if (!manualSwitch && isAccountSessionOpen(activity, fallbackId)) {
                unlocked = true;
                return;
            }
            unlocked = false;
            showOrFailClosed(activity, fallbackId);
        } catch (RuntimeException failure) {
            MorpheLog.w(CHANNEL, "lock setup failed");
            if (active) failClosed(activity);
            else unlocked = true;
        }
    }

    private static void showOrFailClosed(final Activity activity, final String targetId) {
        try {
            show(activity, targetId);
        } catch (RuntimeException early) {
            new Handler(Looper.getMainLooper()).post(() -> {
                if (unlocked || activity.isFinishing() || activity.isDestroyed()) return;
                try {
                    show(activity, targetId);
                } catch (RuntimeException retryFailed) {
                    MorpheLog.w(CHANNEL, "lock UI unavailable");
                    failClosed(activity);
                }
            });
        }
    }

    private static void failClosed(Activity activity) {
        unlocked = false;
        try {
            activity.moveTaskToBack(true);
            activity.finishAffinity();
        } catch (RuntimeException ignored) {
            // Stay locked even if the activity cannot be closed here.
        }
    }

    /**
     * Tracks when no activity of the app is started any more (app in background). When returning
     * after the configured timeout, expires open sessions and locks only if the active account
     * requires a PIN (or is unknown while any account has a PIN).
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
                    if (away >= limit && AccountLockStore.isEnabled(kv)) {
                        clearAllSessions();
                        String activeId = AccountNames.currentHint(started);
                        boolean needLock = activeId == null || requiresPin(started, activeId);
                        if (needLock && unlocked) {
                            unlocked = false;
                            currentTargetId = activeId != null
                                    ? activeId
                                    : AccountLockSettings.firstLockedAccountId(started);
                            MorpheLog.i(CHANNEL, "locked again after " + (away / 1000) + " s in the background");
                        }
                    }
                }
                if (!unlocked && (dialog == null || !dialog.isShowing())) {
                    String target = currentTargetId != null
                            ? currentTargetId
                            : AccountNames.currentHint(started);
                    if (target == null) target = AccountLockSettings.firstLockedAccountId(started);
                    if (target != null) showOrFailClosed(started, target);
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

    private static void show(final Activity activity, final String initialTargetId) {
        if (unlocked || activity.isFinishing() || activity.isDestroyed()) return;
        if (dialog != null) {
            try { dialog.dismiss(); } catch (RuntimeException gone) { /* already detached */ }
            dialog = null;
            currentPad = null;
        }
        final AccountLockStore.Kv kv = kv(activity);
        final LockTheme theme = LockTheme.of(activity);
        final String[] targetHolder = { initialTargetId };
        currentTargetId = initialTargetId;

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

        final FrameLayout avatarSlot = new FrameLayout(activity);
        column.addView(avatarSlot, new LinearLayout.LayoutParams(dp(activity, 64), dp(activity, 64)));

        final TextView title = text(activity, "", 22, theme.text);
        title.setTypeface(AccountLockSettings.boldFont(activity));
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(activity, 16), 0, 0);
        column.addView(title);

        TextView subtitle = text(activity, MorpheStrings.get("account_lock_enter_pin"), 14, theme.secondary);
        subtitle.setTypeface(AccountLockSettings.regularFont(activity));
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, dp(activity, 6), 0, dp(activity, 20));
        column.addView(subtitle);

        final PinPadView pad = new PinPadView(activity, theme, null);
        final Runnable renderTarget = () -> {
            String tid = targetHolder[0];
            currentTargetId = tid;
            String displayName = AccountLockSettings.accountDisplayName(activity, tid);
            avatarSlot.removeAllViews();
            View avatar = AccountNames.avatarView(activity, tid, displayName, dp(activity, 64), theme);
            avatarSlot.addView(avatar, new FrameLayout.LayoutParams(dp(activity, 64), dp(activity, 64)));
            title.setText(displayName);
            pad.clearPin();
            long remaining = AccountLockStore.lockoutRemaining(kv, System.currentTimeMillis());
            pad.setError(remaining > 0 ? waitMessage(remaining) : null);
        };
        renderTarget.run();

        pad.setListener(pin -> attempt(activity, kv, lock, pad, targetHolder[0], pin));
        column.addView(pad, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // Single clean "Switch account" pill button (never reveals which accounts have a PIN).
        TextView switchBtn = text(activity, MorpheStrings.get("account_lock_switch_account"), 14, theme.text);
        switchBtn.setTypeface(AccountLockSettings.boldFont(activity));
        switchBtn.setGravity(Gravity.CENTER);
        switchBtn.setPadding(dp(activity, 20), dp(activity, 10), dp(activity, 20), dp(activity, 10));
        GradientDrawable switchBg = new GradientDrawable();
        switchBg.setShape(GradientDrawable.RECTANGLE);
        switchBg.setCornerRadius(dp(activity, 999));
        switchBg.setColor(theme.key);
        switchBg.setStroke(Math.max(1, dp(activity, 1)), theme.border);
        switchBtn.setBackground(switchBg);
        switchBtn.setClickable(true);
        switchBtn.setFocusable(true);
        switchBtn.setOnClickListener(v -> AccountLockSettings.showAccountSwitcher(activity, targetHolder[0], chosenId -> {
            if (chosenId == null || chosenId.equals(targetHolder[0])) return;
            if (!requiresPin(activity, chosenId)) {
                // Chosen account has no PIN or its own session is still open: switch directly.
                switchToAccount(activity, lock, pad, chosenId, false);
            } else {
                // Chosen account is locked and its session expired: ask for its PIN.
                targetHolder[0] = chosenId;
                renderTarget.run();
            }
        }));
        LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        switchParams.topMargin = dp(activity, 22);
        column.addView(switchBtn, switchParams);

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
    }

    private static void attempt(final Activity activity, final AccountLockStore.Kv kv, final Dialog lock,
                                final PinPadView pad, final String targetId, final char[] pin) {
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
            final boolean ok = AccountLockStore.verifyAccount(kv, targetId, pin);
            java.util.Arrays.fill(pin, '\0');
            activity.runOnUiThread(() -> {
                if (!ok) {
                    pad.setBusy(false);
                    pad.clearPin();
                    AccountLockStore.recordFailure(kv, System.currentTimeMillis());
                    long wait = AccountLockStore.lockoutRemaining(kv, System.currentTimeMillis());
                    pad.setError(wait > 0 ? waitMessage(wait) : MorpheStrings.get("account_lock_wrong_pin"));
                    pad.shake();
                    return;
                }
                AccountLockStore.recordSuccess(kv);
                switchToAccount(activity, lock, pad, targetId, true);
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
                currentTargetId = id;
                AccountNames.setCurrent(activity, id);
                if (authenticatedByPin) markAccountAuthenticated(id);
                dialog = null;
                currentPad = null;
                MorpheLog.i(CHANNEL, "unlocked");
                try { lock.dismiss(); } catch (RuntimeException gone) { /* already detached */ }
            }

            @Override public void onFailed() {
                unlocked = false;
                MorpheLog.w(CHANNEL, "account switch unconfirmed; staying locked");
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (dialog != lock || !lock.isShowing()) {
                    showOrFailClosed(activity, id);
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
