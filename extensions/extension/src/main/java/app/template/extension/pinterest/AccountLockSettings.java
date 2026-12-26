package app.browzomje.extension.pinterest;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Morphe settings row and dialogs to enable the lock and set one password per saved account. */
final class AccountLockSettings {
    private AccountLockSettings() {}

    private static final String SAVED_ACCOUNTS = "PREF_MY_USER_USER_ACCOUNTS_4";
    private static final int TEXT_PRIMARY = Color.WHITE;
    private static final int TEXT_SECONDARY = Color.parseColor("#9A9A9A");
    private static final int ACCENT = Color.parseColor("#7FD4F5");
    private static final int DIVIDER = Color.parseColor("#2A2A2A");

    static void addRow(final Activity activity, LinearLayout parent) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = AccountLock.dp(activity, 14);
        row.setPadding(0, pad, 0, pad);
        row.setClickable(true);
        row.setFocusable(true);

        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(label(activity, "Account lock", 16, TEXT_PRIMARY));
        TextView description = label(activity,
                "Ask for a PIN on launch. Each saved account has its own PIN and opens that account.",
                12, TEXT_SECONDARY);
        description.setPadding(0, AccountLock.dp(activity, 4), AccountLock.dp(activity, 12), 0);
        labels.addView(description);
        row.addView(labels, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView value = label(activity, summary(activity), 14, ACCENT);
        row.addView(value);
        row.setOnClickListener(v -> showAccounts(activity, value));
        parent.addView(row);
        View divider = new View(activity);
        divider.setBackgroundColor(DIVIDER);
        parent.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                AccountLock.dp(activity, 1)));
    }

    private static String summary(Context context) {
        AccountLockStore.Kv kv = AccountLock.kv(context);
        return AccountLockStore.isEnabled(kv) && AccountLockStore.configuredCount(kv) > 0 ? "On" : "Off";
    }

    /** Saved logins keyed by account id, with a best-effort display name. */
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

    /** Depth-limited search for a non-empty string under this key anywhere in a JSON tree. */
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

    private static void showAccounts(final Activity activity, final TextView summary) {
        final AccountLockStore.Kv kv = AccountLock.kv(activity);
        final Map<String, String> accounts = savedAccounts(activity);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = AccountLock.dp(activity, 20);
        content.setPadding(pad, pad / 2, pad, 0);

        final Switch enabled = new Switch(activity);
        enabled.setText("Lock on launch");
        enabled.setChecked(AccountLockStore.isEnabled(kv));
        content.addView(enabled);
        enabled.setOnCheckedChangeListener((button, checked) -> {
            if (checked && AccountLockStore.configuredCount(kv) == 0) {
                button.setChecked(false);
                Toast.makeText(activity, "Set a PIN for an account first", Toast.LENGTH_SHORT).show();
                return;
            }
            AccountLockStore.setEnabled(kv, checked);
            AccountLock.applySecure(activity);
            summary.setText(summary(activity));
        });

        boolean unnamed = false;
        for (Map.Entry<String, String> account : accounts.entrySet()) {
            if (account.getValue().equals("Account " + account.getKey())) unnamed = true;
        }
        if (unnamed) {
            TextView note = label(activity,
                    "Usernames appear after you open your account switcher once (long-press your profile tab).",
                    12, TEXT_SECONDARY);
            note.setPadding(0, AccountLock.dp(activity, 8), 0, AccountLock.dp(activity, 8));
            content.addView(note);
        }
        if (accounts.isEmpty()) {
            content.addView(label(activity, "No saved accounts found. Sign in with an account first.",
                    13, TEXT_SECONDARY));
        }
        final AlertDialog[] holder = new AlertDialog[1];
        for (final Map.Entry<String, String> account : accounts.entrySet()) {
            boolean set = AccountLockStore.hasPassword(kv, account.getKey());
            TextView item = label(activity, account.getValue() + (set ? "  \u2022  PIN set" : "  \u2022  no PIN"),
                    15, TEXT_PRIMARY);
            item.setPadding(0, AccountLock.dp(activity, 14), 0, AccountLock.dp(activity, 14));
            item.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                editPassword(activity, account.getKey(), account.getValue(), summary);
            });
            content.addView(item);
        }
        holder[0] = new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Account lock")
                .setView(content)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        holder[0].setOnDismissListener(d -> summary.setText(summary(activity)));
        holder[0].show();
    }

    private static void editPassword(final Activity activity, final String id, String name, final TextView summary) {
        final AccountLockStore.Kv kv = AccountLock.kv(activity);
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = AccountLock.dp(activity, 16);
        box.setPadding(pad, 0, pad, 0);
        TextView hint = label(activity, "Enter a new PIN of " + AccountLockStore.MIN_LENGTH + " to "
                + AccountLockStore.MAX_LENGTH + " digits, then tap the red key. It will open this account.",
                13, TEXT_SECONDARY);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, 0, 0, AccountLock.dp(activity, 12));
        box.addView(hint);
        PinPadView pinPad = new PinPadView(activity, LockTheme.dark(), null);
        pinPad.setListener(pin -> {
            if (holder[0] != null) holder[0].dismiss();
            new Thread(() -> {
                final AccountLockStore.SetResult result = AccountLockStore.setPassword(kv, id, pin);
                java.util.Arrays.fill(pin, '\0');
                activity.runOnUiThread(() -> {
                    Toast.makeText(activity, resultMessage(result), Toast.LENGTH_LONG).show();
                    showAccounts(activity, summary);
                });
            }, "morphe-account-lock-set").start();
        });
        box.addView(pinPad);
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.addView(box);
        AlertDialog.Builder builder = new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(name)
                .setView(scroll)
                .setNegativeButton(android.R.string.cancel, (d, w) -> showAccounts(activity, summary));
        if (AccountLockStore.hasPassword(kv, id)) {
            builder.setNeutralButton("Remove", (d, w) -> {
                AccountLockStore.clear(kv, id);
                if (AccountLockStore.configuredCount(kv) == 0) AccountLockStore.setEnabled(kv, false);
                AccountLock.applySecure(activity);
                showAccounts(activity, summary);
            });
        }
        holder[0] = builder.create();
        holder[0].show();
    }

    private static String resultMessage(AccountLockStore.SetResult result) {
        switch (result) {
            case OK: return "PIN saved";
            case TOO_SHORT: return "Use at least " + AccountLockStore.MIN_LENGTH + " digits";
            case TOO_LONG: return "Use at most " + AccountLockStore.MAX_LENGTH + " digits";
            case NOT_NUMERIC: return "A PIN can only contain digits";
            case DUPLICATE: return "Another account already uses this PIN";
            default: return "Could not save the PIN";
        }
    }

    private static TextView label(Context context, String text, int sp, int color) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color);
        return view;
    }
}
