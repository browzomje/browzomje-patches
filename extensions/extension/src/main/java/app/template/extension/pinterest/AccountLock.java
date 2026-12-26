package app.browzomje.extension.pinterest;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Full-screen lock shown once per app process, before the Pinterest UI can be used.
 *
 * <p>The PIN typed here selects the account: each saved account has its own PIN
 * (see {@link AccountLockStore}), entered on a number pad, and a correct one unlocks the app and asks
 * {@link AccountSwitchBridge} to make that account the active one.
 *
 * <p>This is an app-level privacy lock, not encryption. Pinterest's own session data is not
 * protected by it.
 */
public final class AccountLock {
    private AccountLock() {}

    static final String PREFS = "morphe_account_lock";
    private static final String CHANNEL = "account-lock";

    /** The app locks again after it has been in the background for this long. */
    static final long RELOCK_AFTER_MS = 5L * 60_000L;

    private static boolean unlocked;
    private static Dialog dialog;
    private static boolean lifecycleRegistered;
    private static long backgroundedAt = -1L;
    private static final Set<Activity> SECURED = Collections.newSetFromMap(new WeakHashMap<Activity, Boolean>());
    private static final Set<Activity> STARTED = Collections.newSetFromMap(new WeakHashMap<Activity, Boolean>());

    /** Replaced with {@code true} by the patch; the settings row stays hidden otherwise. */
    public static boolean isAvailable() { return false; }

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
        try {
            AccountSwitchBridge.install();
            registerLifecycle(activity);
            applySecure(activity);
            if (unlocked) {
                // The main activity was re-created (an account switch does this): forget which account was active.
                AccountNames.clearCurrent(activity);
                AccountSwitchBridge.onMainRecreated(activity);
                return;
            }
            AccountLockStore.Kv kv = kv(activity);
            // Never lock without a usable password: that would lock the owner out.
            if (!AccountLockStore.isEnabled(kv) || AccountLockStore.configuredCount(kv) == 0) {
                unlocked = true;
                return;
            }
            // Show the lock right away so the home screen is never drawn first; only if that is not
            // possible yet, wait for the activity to finish its own start-up.
            try {
                show(activity);
            } catch (RuntimeException early) {
                new Handler(Looper.getMainLooper()).post(() -> show(activity));
            }
        } catch (RuntimeException failure) {
            // A broken lock must never prevent the app from opening.
            MorpheLog.w(CHANNEL, "lock unavailable: " + failure);
            unlocked = true;
        }
    }

    /**
     * Tracks when no activity of the app is started any more (the app is in the background) and locks
     * again if that lasted {@link #RELOCK_AFTER_MS}. The elapsed-realtime clock keeps counting while
     * the phone sleeps. A process that was killed in the meantime starts locked anyway.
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
                    if (away >= RELOCK_AFTER_MS && unlocked) {
                        AccountLockStore.Kv kv = kv(started);
                        if (AccountLockStore.isEnabled(kv) && AccountLockStore.configuredCount(kv) > 0) {
                            unlocked = false;
                            MorpheLog.i(CHANNEL, "locked again after " + (away / 1000) + " s in the background");
                        }
                    }
                }
                if (!unlocked && (dialog == null || !dialog.isShowing())) {
                    try {
                        show(started);
                    } catch (RuntimeException early) {
                        new Handler(Looper.getMainLooper()).post(() -> show(started));
                    }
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

    /**
     * While the lock is on, every window of the app is marked secure: the app shows blank in the recents
     * list and cannot be screenshotted or screen-recorded, like the lock screen itself. Turning the lock
     * off lifts it again.
     */
    static void applySecure(Activity activity) {
        try {
            AccountLockStore.Kv kv = kv(activity);
            boolean want = AccountLockStore.isEnabled(kv) && AccountLockStore.configuredCount(kv) > 0;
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
            column.addView(icon, new LinearLayout.LayoutParams(dp(activity, 64), dp(activity, 64)));
        }
        TextView title = text(activity, "Enter your PIN", 22, theme.text);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(activity, 20), 0, 0);
        column.addView(title);
        TextView subtitle = text(activity, "Pinterest is locked", 14, theme.secondary);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, dp(activity, 6), 0, dp(activity, 24));
        column.addView(subtitle);

        final PinPadView pad = new PinPadView(activity, theme, null);
        pad.setListener(pin -> attempt(activity, kv, lock, pad, pin));
        column.addView(pad, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        column.addView(spacer(activity));

        lock.setContentView(column);
        Window window = lock.getWindow();
        if (window != null) {
            // Keep the lock (and whatever is typed) out of screenshots and the recents preview.
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE
                    | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(theme.background);
            window.setNavigationBarColor(theme.background);
            styleBars(window, theme);
        }
        dialog = lock;
        lock.show();
        column.requestApplyInsets();
        long remaining = AccountLockStore.lockoutRemaining(kv, System.currentTimeMillis());
        if (remaining > 0) pad.setError(waitMessage(remaining));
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
            final String id = AccountLockStore.match(kv, pin);
            java.util.Arrays.fill(pin, '\0');
            activity.runOnUiThread(() -> {
                pad.setBusy(false);
                pad.clearPin();
                if (id == null) {
                    AccountLockStore.recordFailure(kv, System.currentTimeMillis());
                    long wait = AccountLockStore.lockoutRemaining(kv, System.currentTimeMillis());
                    pad.setError(wait > 0 ? waitMessage(wait) : "Wrong PIN. Try again.");
                    pad.shake();
                    return;
                }
                AccountLockStore.recordSuccess(kv);
                unlocked = true;
                dialog = null;
                MorpheLog.i(CHANNEL, "unlocked");
                // Start the switch first: its loading screen is in place before the lock goes away.
                boolean covered = AccountSwitchBridge.request(activity, id);
                Runnable dismissLock = () -> {
                    try { lock.dismiss(); } catch (RuntimeException gone) { /* already detached */ }
                };
                // Let the loading screen draw its first frame before the lock goes away.
                if (covered) new Handler(Looper.getMainLooper()).postDelayed(dismissLock, 150L);
                else dismissLock.run();
            });
        }, "morphe-account-lock").start();
    }

    /** Dark or light system bar icons to match the lock's background. */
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

    private static String waitMessage(long millis) {
        long seconds = (millis + 999) / 1000;
        return seconds >= 60 ? "Too many attempts. Try again in " + ((seconds + 59) / 60) + " min"
                : "Too many attempts. Try again in " + seconds + " s";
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
