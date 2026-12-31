package app.browzomje.extension.pinterest;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

/**
 * Learns the display name and avatar thumbnail of each saved account from Pinterest's own
 * account picker.
 *
 * <p>The saved-login store has no reliable name/avatar format, so every time the picker binds,
 * the visible text and first profile ImageView drawable of each account row are cached privately
 * on device (never logged or exported).
 */
final class AccountNames {
    private AccountNames() {}

    private static final String PREFIX = "name_";
    private static final String CURRENT = "current_id";
    private static final String SAVED_ACCOUNTS = "PREF_MY_USER_USER_ACCOUNTS_4";
    private static final String USER_REP = "com.pinterest.ui.components.users.UserRep";
    private static final String AVATAR_DIR = "morphe_lock_avatars";
    private static final int AVATAR_SIZE_PX = 128;
    private static final Pattern HANDLE = Pattern.compile("@?[A-Za-z0-9_.]{3,30}");
    private static final long SETTLE_MS = 700L;
    private static final long MANUAL_PICKER_WINDOW_MS = 15_000L;
    private static final Map<View, String> ROWS = new WeakHashMap<>();
    private static volatile long manualPickerOpenedAt;
    private static volatile String pendingManualTargetId;
    private static volatile long pendingManualTargetAt;

    /** Returns true once if the user recently opened Pinterest's native account switcher manually. */
    static boolean consumeRecentManualPicker() {
        long at = manualPickerOpenedAt;
        manualPickerOpenedAt = 0L;
        return at > 0L && (SystemClock.elapsedRealtime() - at) < MANUAL_PICKER_WINDOW_MS;
    }

    /** Records the specific account row the user tapped in Pinterest's native account switcher. */
    static void recordManualSwitchTarget(String id) {
        if (!AccountLockStore.validId(id)) return;
        pendingManualTargetId = id;
        pendingManualTargetAt = SystemClock.elapsedRealtime();
    }

    /** Returns the tapped target account id once if recorded within the switch window. */
    static String consumeManualSwitchTarget() {
        String id = pendingManualTargetId;
        long at = pendingManualTargetAt;
        pendingManualTargetId = null;
        pendingManualTargetAt = 0L;
        if (id != null && at > 0L && (SystemClock.elapsedRealtime() - at) < MANUAL_PICKER_WINDOW_MS) {
            manualPickerOpenedAt = 0L;
            return id;
        }
        return null;
    }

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

    /** Loads the locally cached circular-ready avatar bitmap for this account id, if any. */
    static Bitmap loadAvatar(Context context, String id) {
        if (!AccountLockStore.validId(id)) return null;
        File file = new File(new File(context.getFilesDir(), AVATAR_DIR), id + ".png");
        if (!file.isFile()) return null;
        try {
            return BitmapFactory.decodeFile(file.getAbsolutePath());
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    /**
     * Builds a circular profile avatar view showing the cached photo when available, or a clean
     * monogram badge using the first letter of {@code displayName}.
     */
    static View avatarView(Context context, String id, String displayName, int sizePx, LockTheme theme) {
        Bitmap bitmap = loadAvatar(context, id);
        if (bitmap != null) {
            ImageView image = new ImageView(context);
            image.setImageBitmap(bitmap);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            });
            image.setClipToOutline(true);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            image.setLayoutParams(new ViewGroup.LayoutParams(sizePx, sizePx));
            return image;
        }
        TextView badge = new TextView(context);
        badge.setText(initial(displayName));
        badge.setGravity(Gravity.CENTER);
        badge.setIncludeFontPadding(false);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        badge.setTextColor(theme.text);
        float density = context.getResources().getDisplayMetrics().density;
        float sizeDp = sizePx / Math.max(density, 1f);
        badge.setTextSize(Math.max(11f, sizeDp * 0.42f));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(theme.dark ? 0xFF222222 : 0xFFE6E6E2);
        circle.setStroke(Math.max(1, Math.round(density)), theme.dark ? 0xFF383838 : 0xFFCECEC9);
        badge.setBackground(circle);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        badge.setLayoutParams(new ViewGroup.LayoutParams(sizePx, sizePx));
        return badge;
    }

    private static String initial(String displayName) {
        if (displayName == null) return "?";
        String trimmed = displayName.trim();
        if (trimmed.isEmpty()) return "?";
        if (trimmed.startsWith("@") && trimmed.length() > 1) trimmed = trimmed.substring(1);
        return trimmed.substring(0, 1).toUpperCase(Locale.ROOT);
    }

    /** Called for every saved-account row Pinterest binds (inactive rows, or any row with its flag). */
    static void onRow(final View row, final String id, boolean current) {
        if (!AccountSwitchBridge.isInProgress()) {
            manualPickerOpenedAt = SystemClock.elapsedRealtime();
        }
        ROWS.put(row, id);
        row.postDelayed(() -> {
            try {
                remember(row.getContext(), id, bestName(row));
                saveAvatar(row.getContext(), id, row);
                if (current) setCurrent(row.getContext(), id);
                scan(row);
            } catch (RuntimeException ignored) {
                // Names and avatars are cosmetic; never disturb the picker.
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
            View activeRow = unclaimed.get(0);
            remember(context, activeId, bestName(activeRow));
            saveAvatar(context, activeId, activeRow);
            setCurrent(context, activeId);
        }
    }

    private static void remember(Context context, String id, String name) {
        if (name == null || name.isEmpty()) return;
        AccountLockStore.Kv kv = AccountLock.kv(context);
        if (!name.equals(kv.get(PREFIX + id))) kv.put(PREFIX + id, name);
    }

    /** Captures the first sufficiently large ImageView drawable from a picker row into a private PNG. */
    private static void saveAvatar(Context context, String id, View row) {
        if (!AccountLockStore.validId(id)) return;
        ImageView avatar = findAvatarImage(row);
        if (avatar == null) return;
        Drawable drawable = avatar.getDrawable();
        if (drawable == null) return;
        int w = drawable.getIntrinsicWidth();
        int h = drawable.getIntrinsicHeight();
        if (w < 24 || h < 24) {
            w = avatar.getWidth();
            h = avatar.getHeight();
        }
        if (w < 24 || h < 24) return;
        Bitmap source = null;
        Bitmap scaled = null;
        try {
            int maxSide = 256;
            int rw = w;
            int rh = h;
            if (rw > maxSide || rh > maxSide) {
                float factor = Math.min((float) maxSide / rw, (float) maxSide / rh);
                rw = Math.max(24, Math.round(rw * factor));
                rh = Math.max(24, Math.round(rh * factor));
            }
            source = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(source);
            int prevLeft = drawable.getBounds().left;
            int prevTop = drawable.getBounds().top;
            int prevRight = drawable.getBounds().right;
            int prevBottom = drawable.getBounds().bottom;
            drawable.setBounds(0, 0, rw, rh);
            drawable.draw(canvas);
            drawable.setBounds(prevLeft, prevTop, prevRight, prevBottom);

            // Center-crop into AVATAR_SIZE_PX x AVATAR_SIZE_PX.
            int crop = Math.min(rw, rh);
            int cx = (rw - crop) / 2;
            int cy = (rh - crop) / 2;
            Bitmap square = Bitmap.createBitmap(source, cx, cy, crop, crop);
            scaled = square.getWidth() == AVATAR_SIZE_PX
                    ? square
                    : Bitmap.createScaledBitmap(square, AVATAR_SIZE_PX, AVATAR_SIZE_PX, true);
            if (scaled != square) square.recycle();

            File dir = new File(context.getFilesDir(), AVATAR_DIR);
            if (!dir.isDirectory() && !dir.mkdirs()) return;
            File target = new File(dir, id + ".png");
            File temp = new File(dir, id + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp)) {
                if (scaled.compress(Bitmap.CompressFormat.PNG, 90, out)) {
                    out.flush();
                    //noinspection ResultOfMethodCallIgnored
                    temp.renameTo(target);
                }
            } finally {
                if (temp.exists()) //noinspection ResultOfMethodCallIgnored
                    temp.delete();
            }
        } catch (IOException | RuntimeException ignored) {
            // Avatar cache is best-effort only.
        } finally {
            if (scaled != null && scaled != source && !scaled.isRecycled()) scaled.recycle();
            if (source != null && !source.isRecycled()) source.recycle();
        }
    }

    private static ImageView findAvatarImage(View root) {
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            View view = queue.poll();
            if (view instanceof ImageView) {
                ImageView iv = (ImageView) view;
                Drawable d = iv.getDrawable();
                if (d != null && (iv.getWidth() >= 24 || d.getIntrinsicWidth() >= 24)) {
                    return iv;
                }
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
        }
        return null;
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
