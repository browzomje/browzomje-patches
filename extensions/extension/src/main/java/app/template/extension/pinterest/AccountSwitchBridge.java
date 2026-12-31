package app.browzomje.extension.pinterest;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Switches to the account chosen by the lock screen, through Pinterest's own account switcher.
 *
 * <p>No session data is read or written here. The bridge opens the native account picker (the
 * profile-tab long press), waits for the native row of the wanted account to bind, and performs
 * that row's own click, which is exactly what tapping it would do. {@link AccountSwitcherActions}
 * reports every bound saved-account row through {@link AccountSwitcherActions#rowListener}.
 *
 * <p>Every step is written to the "account-lock" line of the Morphe Diagnostics screen without
 * logging account IDs or usernames. The caller is only notified via {@link Callback#onConfirmed()}
 * once the target account is verified active or its switch row closed the picker.
 */
final class AccountSwitchBridge {
    private AccountSwitchBridge() {}

    interface Callback {
        void onConfirmed();
        void onFailed();
    }

    private static final String CHANNEL = "account-lock";
    private static final long WAIT_MS = 3500L;
    private static final long CLICK_DELAY_MS = 250L;
    private static final long VERIFY_MS = 2000L;
    private static final long CLOSE_STEP_MS = 600L;
    private static final long SETTLE_MS = 1000L;
    private static final String PROFILE_TAB_ID = "profile_menu_view";
    private static final long MAX_LOADING_MS = 12000L;
    private static final long RECREATE_LOADING_MS = 2500L;
    private static final long HIDE_DELAY_MS = 450L;
    private static final String COVER_TAG = "account-lock-cover";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Pattern PROFILE_TAB = Pattern.compile("(?i).*profile.*");

    private static boolean installed;
    private static String pending;
    private static boolean awaiting;
    private static boolean switchTriggered;
    private static int settleToken;
    private static WeakReference<View> modalRoot = new WeakReference<>(null);
    private static Activity owner;
    private static boolean inProgress;
    private static Callback callback;
    private static Dialog loading;
    private static int loadingToken;

    static boolean isInProgress() { return inProgress; }

    static void install() {
        if (installed) return;
        installed = true;
        AccountSwitcherActions.rowListener = (row, id, current) -> {
            AccountNames.onRow(row, id, current);
            onRowBound(row, id, current);
        };
        AccountSwitcherActions.switchClickListener = id -> {
            if (!inProgress) AccountNames.recordManualSwitchTarget(id);
        };
    }

    /** Starts a switch to the saved account with this id. */
    static boolean request(final Activity activity, final String id, final Callback cb) {
        if (!AccountLockStore.validId(id)) {
            if (cb != null) cb.onFailed();
            return false;
        }
        pending = id;
        owner = activity;
        callback = cb;
        switchTriggered = false;
        modalRoot = new WeakReference<>(null);
        inProgress = true;
        showLoading(activity, MAX_LOADING_MS);
        status("verifying target account; opening the account picker");
        // Let the loading cover draw before the native picker is opened.
        MAIN.postDelayed(() -> open(activity, id), 300L);
        return loading != null;
    }

    private static void notifyConfirmed() {
        final Callback cb = callback;
        callback = null;
        if (cb != null) MAIN.post(cb::onConfirmed);
    }

    private static void notifyFailed() {
        final Callback cb = callback;
        callback = null;
        if (cb != null) MAIN.post(cb::onFailed);
    }

    private static void open(final Activity activity, final String id) {
        if (!id.equals(pending) || activity.isFinishing() || activity.isDestroyed()) {
            if (id.equals(pending)) {
                pending = null;
                awaiting = false;
                endFlow();
                notifyFailed();
            }
            return;
        }
        View tab = findProfileTab(activity.getWindow().getDecorView());
        boolean byId = tab != null && PROFILE_TAB_ID.equals(idOf(tab));
        // Rows can bind while the long press is still being handled, so listen before firing it.
        awaiting = true;
        boolean fired = tab != null && tab.performLongClick();
        if (!fired) {
            awaiting = false;
            pending = null;
            endFlow();
            status(tab == null ? "profile tab not found; staying locked"
                    : "profile tab ignored the long press; staying locked");
            notifyFailed();
            return;
        }
        status("picker opened (" + (byId ? "profile tab by id" : "profile tab by search") + "); waiting for the account rows");
        MAIN.postDelayed(() -> finish(activity, id), WAIT_MS);
    }

    /** Receives each saved-account row as Pinterest binds it. Inactive rows only switch. */
    static void onRowBound(final View row, String id, boolean current) {
        if (pending == null || !awaiting) return;
        // Runs before the picker window's first frame, so the picker is never seen.
        row.post(() -> {
            modalRoot = new WeakReference<>(row.getRootView());
            addCover(row);
        });
        boolean matches = pending.equals(id);
        MorpheLog.i(CHANNEL, "picker row bound (" + (matches ? (current ? "active" : "target") : "other") + ")");
        if (current || !matches) {
            scheduleSettle();
            return;
        }
        final String target = pending;
        pending = null;
        awaiting = false;
        status("native row found; switching");
        // Give the picker a moment to settle before using its callback.
        row.postDelayed(() -> {
            boolean clicked = clickNative(row);
            status(clicked ? "clicked the native account row" : "the native row had nothing to click");
            if (!clicked) {
                closePicker(0, false);
                return;
            }
            switchTriggered = true;
            row.postDelayed(() -> {
                if (row.isAttachedToWindow()) {
                    status("picker still open after the click; closing it");
                    switchTriggered = false;
                    closePicker(0, false);
                } else {
                    AccountNames.setCurrent(row.getContext(), target);
                    status("switch requested; picker closed");
                    notifyConfirmed();
                    hideLoadingSoon();
                }
            }, VERIFY_MS);
        }, CLICK_DELAY_MS);
    }

    /**
     * Once the picker has shown other accounts and nothing new binds for a moment, the wanted account is
     * not among them: it is the active one. This avoids waiting for the full timeout.
     */
    private static void scheduleSettle() {
        final int token = ++settleToken;
        final String want = pending;
        final Activity activity = owner;
        MAIN.postDelayed(() -> {
            if (token == settleToken && want != null && want.equals(pending) && awaiting && activity != null) {
                finish(activity, want);
            }
        }, SETTLE_MS);
    }

    /** No inactive row appeared for the account: confirm only if the picker actually showed other accounts. */
    private static void finish(Activity activity, String id) {
        if (!id.equals(pending)) return;
        pending = null;
        awaiting = false;
        boolean verifiedActive = !pickerRows(activity).isEmpty();
        if (verifiedActive) {
            // The picker is on screen and none of its other accounts is this one: it is the active one.
            AccountNames.setCurrent(activity, id);
            status("this account is already active; closing the picker");
            closePicker(0, true);
        } else {
            status("the picker never showed its accounts");
            endFlow();
            notifyFailed();
        }
    }

    /** The row's own click first; then any clickable child or close ancestor that owns the callback. */
    private static boolean clickNative(View row) {
        if (row.performClick()) return true;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(row);
        while (!queue.isEmpty()) {
            View view = queue.poll();
            if (view != row && view.hasOnClickListeners() && view.performClick()) return true;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
        }
        Object parent = row.getParent();
        for (int depth = 0; depth < 2 && parent instanceof View; depth++) {
            View view = (View) parent;
            if (view.hasOnClickListeners() && view.performClick()) return true;
            parent = view.getParent();
        }
        return false;
    }

    /** Picker account rows currently on screen, in the activity window and in the picker's own window. */
    private static List<View> pickerRows(Activity activity) {
        List<View> rows = new ArrayList<>(AccountNames.visibleRows(activity.getWindow().getDecorView()));
        View root = modalRoot.get();
        if (root != null && root != activity.getWindow().getDecorView() && root.isAttachedToWindow()) {
            rows.addAll(AccountNames.visibleRows(root));
        }
        return rows;
    }

    /**
     * Closes the picker with the Back key sent to the picker's own window root (found through a
     * bound row once it is attached), then to the activity. It never taps or clicks anything, so it
     * cannot select an account by accident.
     */
    private static void closePicker(final int step, final boolean confirmWhenClosed) {
        final Activity activity = owner;
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            endFlow();
            notifyFailed();
            return;
        }
        if (pickerRows(activity).isEmpty()) {
            status("picker closed");
            if (confirmWhenClosed) {
                notifyConfirmed();
                hideLoadingSoon();
            } else {
                endFlow();
                notifyFailed();
            }
            return;
        }
        if (step >= 3) {
            status("could not close the picker automatically");
            endFlow();
            notifyFailed();
            return;
        }
        View decor = activity.getWindow().getDecorView();
        View root = modalRoot.get();
        View window = root != null && root.isAttachedToWindow() ? root : decor;
        status("closing the picker: Back (" + (window == decor ? "activity" : "picker window") + ")");
        window.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
        window.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
        if (window == decor) activity.onBackPressed();
        MAIN.postDelayed(() -> closePicker(step + 1, confirmWhenClosed), CLOSE_STEP_MS);
    }

    /**
     * Called when the main activity is created again during a switch.
     * Returns {@code true} only when a target row click triggered the recreation.
     */
    static boolean onMainRecreated(final Activity activity) {
        if (!inProgress || !switchTriggered) return false;
        switchTriggered = false;
        owner = activity;
        notifyConfirmed();
        try {
            showLoading(activity, RECREATE_LOADING_MS);
        } catch (RuntimeException early) {
            MAIN.post(() -> showLoading(activity, RECREATE_LOADING_MS));
        }
        return true;
    }

    private static void endFlow() {
        inProgress = false;
        switchTriggered = false;
        pending = null;
        awaiting = false;
        hideLoading();
    }

    /** Full-screen "Loading" screen shown for the whole switch, then removed after a safety timeout at the latest. */
    private static void showLoading(Activity activity, long maxMs) {
        hideLoading();
        try {
            Dialog dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            dialog.setCancelable(false);
            dialog.setCanceledOnTouchOutside(false);
            dialog.setOnKeyListener((d, keyCode, event) -> true);
            dialog.setContentView(buildCover(activity));
            if (dialog.getWindow() != null) {
                dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
            dialog.show();
            loading = dialog;
        } catch (RuntimeException failure) {
            MorpheLog.w(CHANNEL, "loading screen unavailable");
        }
        final int token = ++loadingToken;
        MAIN.postDelayed(() -> {
            if (token == loadingToken) {
                boolean hadCallback = callback != null;
                endFlow();
                if (hadCallback) notifyFailed();
            }
        }, maxMs);
    }

    private static void hideLoading() {
        loadingToken++;
        if (loading != null) {
            try {
                loading.dismiss();
            } catch (RuntimeException gone) {
                // The activity that owned it is already gone.
            }
            loading = null;
        }
    }

    /** Hides the loading screen once the picker's close animation is over, unless a newer one started. */
    private static void hideLoadingSoon() {
        final int token = loadingToken;
        MAIN.postDelayed(() -> {
            if (token == loadingToken) endFlow();
        }, HIDE_DELAY_MS);
    }

    /** Covers the picker's own window (a sheet dialog is above the loading screen otherwise). */
    private static void addCover(View row) {
        Activity activity = owner;
        View root = row.getRootView();
        if (activity == null || !(root instanceof ViewGroup)) return;
        if (root == activity.getWindow().getDecorView()) return; // the loading screen already covers it
        ViewGroup group = (ViewGroup) root;
        View last = group.getChildCount() == 0 ? null : group.getChildAt(group.getChildCount() - 1);
        if (last != null && COVER_TAG.equals(last.getTag())) return;
        View cover = buildCover(root.getContext());
        cover.setTag(COVER_TAG);
        group.addView(cover, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        MorpheLog.i(CHANNEL, "picker window covered");
    }

    private static View buildCover(Context context) {
        LockTheme theme = LockTheme.of(context);
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(theme.background);
        box.setClickable(true);
        ProgressBar spinner = new ProgressBar(context);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(theme.accent));
        box.addView(spinner);
        TextView label = new TextView(context);
        label.setText(MorpheStrings.get("account_lock_loading"));
        label.setTextColor(theme.secondary);
        label.setTextSize(16);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, AccountLock.dp(context, 16), 0, 0);
        box.addView(label);
        return box;
    }

    private static void status(String message) {
        MorpheLog.ok(CHANNEL, message);
    }

    private static String idOf(View view) {
        if (view.getId() == View.NO_ID) return null;
        try {
            return view.getResources().getResourceEntryName(view.getId());
        } catch (RuntimeException unnamed) {
            return null;
        }
    }

    /**
     * The profile tab is found by its resource id first, whether or not it is on screen: on pages where
     * the floating bar is hidden the view still exists and its long-press handler still opens the picker.
     * Otherwise the lowest visible long-clickable view whose resource name mentions profile.
     */
    private static View findProfileTab(View root) {
        ArrayDeque<View> scan = new ArrayDeque<>();
        scan.add(root);
        View hidden = null;
        while (!scan.isEmpty()) {
            View view = scan.poll();
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) scan.add(group.getChildAt(i));
            }
            if (!PROFILE_TAB_ID.equals(idOf(view)) || !view.isLongClickable()) continue;
            if (view.isShown()) return view;
            if (hidden == null) hidden = view;
        }
        if (hidden != null) return hidden;
        int screenHeight = root.getResources().getDisplayMetrics().heightPixels;
        View best = null;
        int bestY = -1;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        int[] where = new int[2];
        while (!queue.isEmpty()) {
            View view = queue.poll();
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
            if (view.getId() == View.NO_ID || !view.isShown() || !view.isLongClickable()) continue;
            String name;
            try {
                name = view.getResources().getResourceEntryName(view.getId());
            } catch (RuntimeException unnamed) {
                continue;
            }
            if (!PROFILE_TAB.matcher(name).matches()) continue;
            view.getLocationOnScreen(where);
            if (where[1] < screenHeight * 6 / 10 || where[1] < bestY) continue;
            best = view;
            bestY = where[1];
        }
        return best;
    }
}
