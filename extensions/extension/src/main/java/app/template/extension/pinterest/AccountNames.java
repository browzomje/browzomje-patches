package app.browzomje.extension.pinterest;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

/**
 * Learns the display name of each saved account from Pinterest's own account picker.
 *
 * <p>The saved-login store has no name format this patch can rely on, but the picker shows each
 * account's name. Every time the picker binds, the visible text of each account row is stored next
 * to its id in the lock's own preferences. The active account is not reported as a row, so it is
 * found by elimination: the one picker row that no inactive account claimed belongs to the one saved
 * id that no inactive row used.
 */
final class AccountNames {
    private AccountNames() {}

    private static final String PREFIX = "name_";
    private static final String CURRENT = "current_id";
    private static final String SAVED_ACCOUNTS = "PREF_MY_USER_USER_ACCOUNTS_4";
    private static final String USER_REP = "com.pinterest.ui.components.users.UserRep";
    private static final Pattern HANDLE = Pattern.compile("@?[A-Za-z0-9_.]{3,30}");
    private static final long SETTLE_MS = 700L;
    private static final Map<View, String> ROWS = new WeakHashMap<>();

    /** The id last observed as the active account, or null when unknown. */
    static String currentHint(Context context) {
        String id = AccountLock.kv(context).get(CURRENT);
        return AccountLockStore.validId(id) ? id : null;
    }

    static void setCurrent(Context context, String id) {
        if (!AccountLockStore.validId(id)) return;
        AccountLockStore.Kv kv = AccountLock.kv(context);
        if (!id.equals(kv.get(CURRENT))) kv.put(CURRENT, id);
    }

    static void clearCurrent(Context context) {
        AccountLock.kv(context).remove(CURRENT);
    }

    /** Visible account rows of the picker below this root. */
    static List<View> visibleRows(View root) {
        List<View> rows = new ArrayList<>();
        if (root == null) return rows;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            View view = queue.poll();
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
            if (USER_REP.equals(view.getClass().getName()) && view.isShown()) rows.add(view);
        }
        return rows;
    }

    static boolean isClaimed(View row) {
        return ROWS.containsKey(row);
    }

    static String get(Context context, String id) {
        return AccountLock.kv(context).get(PREFIX + id);
    }

    /** Called for every saved-account row Pinterest binds (inactive rows, or any row with its flag). */
    static void onRow(final View row, final String id, boolean current) {
        ROWS.put(row, id);
        row.postDelayed(() -> {
            try {
                remember(row.getContext(), id, bestName(row));
                if (current) setCurrent(row.getContext(), id);
                scan(row);
            } catch (RuntimeException ignored) {
                // Names are cosmetic; never disturb the picker.
            }
        }, SETTLE_MS);
    }

    /** Finds the active account's row, which no bind callback reported. */
    private static void scan(View anyRow) {
        Context context = anyRow.getContext();
        Set<String> saved = new HashSet<>();
        for (String key : context.getSharedPreferences(SAVED_ACCOUNTS, Context.MODE_PRIVATE).getAll().keySet()) {
            if (AccountLockStore.validId(key)) saved.add(key);
        }
        List<View> unclaimed = new ArrayList<>();
        Set<String> claimed = new HashSet<>();
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(anyRow.getRootView());
        while (!queue.isEmpty()) {
            View view = queue.poll();
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
            if (!USER_REP.equals(view.getClass().getName())) continue;
            String id = ROWS.get(view);
            if (id != null) claimed.add(id);
            else unclaimed.add(view);
        }
        saved.removeAll(claimed);
        if (unclaimed.size() == 1 && saved.size() == 1) {
            String activeId = saved.iterator().next();
            remember(context, activeId, bestName(unclaimed.get(0)));
            setCurrent(context, activeId);
        }
    }

    private static void remember(Context context, String id, String name) {
        if (name == null || name.isEmpty()) return;
        AccountLockStore.Kv kv = AccountLock.kv(context);
        if (!name.equals(kv.get(PREFIX + id))) kv.put(PREFIX + id, name);
    }

    /** The first handle-like text in the row (a username), otherwise its first text (a full name). */
    static String bestName(View row) {
        List<String> texts = new ArrayList<>();
        collect(row, texts);
        for (String text : texts) {
            if (HANDLE.matcher(text).matches()) return text.startsWith("@") ? text.substring(1) : text;
        }
        return texts.isEmpty() ? null : texts.get(0);
    }

    private static void collect(View view, List<String> out) {
        if (view instanceof TextView) {
            CharSequence value = ((TextView) view).getText();
            String text = value == null ? "" : value.toString().trim();
            if (!text.isEmpty() && text.length() <= 40 && !text.matches("[0-9]+")) out.add(text);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), out);
        }
    }
}
