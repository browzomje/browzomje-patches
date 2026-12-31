package app.browzomje.extension.pinterest;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewParent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Replaces the white rounded tiles of Pinterest's floating bottom navigation with liquid glass.
 *
 * <p>Found by stable names only: the {@code FloatingBottomNavBar} class, its {@code tab_item_root}
 * tiles and the sibling feed. Redraw only on scroll or layout, never on every frame.
 */
public final class LiquidGlassNav {
    private LiquidGlassNav() {}

    private static final String CHANNEL = "liquid-glass";
    private static final String NAV_CLASS = "com.pinterest.navigation.view.FloatingBottomNavBar";
    private static final String TILE_ID = "tab_item_root";
    private static final String SOURCE_ID = "main_container";
    public static boolean isAvailable() { return false; }
    private static final int MAX_FAILURES = 3;

    public static void onMainCreate(Object owner, Object savedState) {
        if (!(owner instanceof Activity) || Build.VERSION.SDK_INT < 31) return;
        final Activity activity = (Activity) owner;
        new Handler(Looper.getMainLooper()).post(() -> attach(activity));
    }

    private static void attach(Activity activity) {
        try {
            final View decor = activity.getWindow().getDecorView();
            if (activity.isFinishing() || activity.isDestroyed()) return;
            SharedPreferences prefs = activity.getSharedPreferences(MorpheSettingsStore.PREFS_NAME, Activity.MODE_PRIVATE);
            Frame frame = new Frame(decor, prefs);
            decor.addOnAttachStateChangeListener(frame);
            if (decor.isAttachedToWindow()) frame.onViewAttachedToWindow(decor);
        } catch (RuntimeException failure) {
            MorpheLog.w(CHANNEL, "Could not attach navigation observer");
        }
    }

    private static final class Frame implements View.OnAttachStateChangeListener,
            SharedPreferences.OnSharedPreferenceChangeListener, ViewTreeObserver.OnGlobalLayoutListener,
            ViewTreeObserver.OnScrollChangedListener, ViewTreeObserver.OnWindowFocusChangeListener {
        private final View decor;
        private final SharedPreferences prefs;
        private final List<View> tiles = new ArrayList<>();
        private View nav;
        private View source;
        private int failures;
        private boolean active;
        private boolean reported;

        Frame(View decor, SharedPreferences prefs) {
            this.decor = decor;
            this.prefs = prefs;
        }

        @Override public void onViewAttachedToWindow(View view) {
            prefs.registerOnSharedPreferenceChangeListener(this);
            onSharedPreferenceChanged(prefs, null);
        }

        @Override public void onViewDetachedFromWindow(View view) {
            prefs.unregisterOnSharedPreferenceChangeListener(this);
            stop();
        }

        @Override public void onSharedPreferenceChanged(SharedPreferences preferences, String key) {
            if (key != null && !MorpheSettingsStore.KEY_LIQUID_GLASS.equals(key)) return;
            if (!decor.isAttachedToWindow() || !MorpheSettingsStore.selected(MorpheSettingsStore.KEY_LIQUID_GLASS)) {
                stop();
            } else if (!active) {
                active = true;
                failures = 0;
                ViewTreeObserver observer = decor.getViewTreeObserver();
                observer.addOnGlobalLayoutListener(this);
                observer.addOnScrollChangedListener(this);
                observer.addOnWindowFocusChangeListener(this);
                onGlobalLayout();
            }
        }

        @Override public void onWindowFocusChanged(boolean focused) {
            if (focused) onGlobalLayout();
        }

        @Override public void onScrollChanged() {
            if (!active || !decor.hasWindowFocus()) return;
            for (View tile : tiles) if (tile.isShown()) tile.invalidate();
        }

        @Override public void onGlobalLayout() {
            if (!active || !decor.hasWindowFocus()) return;
            try {
                step();
                failures = 0;
            } catch (RuntimeException failure) {
                if (++failures >= MAX_FAILURES) stop();
            }
        }

        private void step() {
            if (nav == null || !nav.isAttachedToWindow() || source == null || !source.isAttachedToWindow()) {
                restore();
                nav = find(decor, NAV_CLASS, null);
                source = find(decor, null, SOURCE_ID);
                if (nav == null || source == null) return;
                // Never draw an ancestor into one of its own descendants.
                for (ViewParent p = nav.getParent(); p != null; p = p.getParent()) {
                    if (p == source) {
                        stop();
                        return;
                    }
                }
            }
            if (!nav.isShown()) return;
            for (int i = tiles.size() - 1; i >= 0; i--) {
                if (!tiles.get(i).isAttachedToWindow()) restoreTile(tiles.remove(i));
            }
            collectTiles(nav);
            for (View tile : tiles) {
                Drawable background = tile.getBackground();
                if (!(background instanceof LiquidGlassDrawable)) {
                    tile.setBackground(new LiquidGlassDrawable(tile, source, background, radiusOf(background, tile),
                            () -> decor.post(this::stop)));
                    if (!reported) {
                        reported = true;
                        MorpheLog.ok(CHANNEL, "glass applied to " + tiles.size() + " tiles");
                    }
                }
            }
            onScrollChanged();
        }

        private void collectTiles(View root) {
            if (TILE_ID.equals(idName(root))) {
                if (!tiles.contains(root)) tiles.add(root);
                return;
            }
            if (!(root instanceof ViewGroup)) return;
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) collectTiles(group.getChildAt(i));
        }

        private void stop() {
            if (!active) return;
            active = false;
            ViewTreeObserver observer = decor.getViewTreeObserver();
            if (observer.isAlive()) {
                observer.removeOnGlobalLayoutListener(this);
                observer.removeOnScrollChangedListener(this);
                observer.removeOnWindowFocusChangeListener(this);
            }
            restore();
            nav = source = null;
            reported = false;
        }

        private void restoreTile(View tile) {
            Drawable background = tile.getBackground();
            if (background instanceof LiquidGlassDrawable) tile.setBackground(((LiquidGlassDrawable) background).original());
        }

        private void restore() {
            for (View tile : tiles) restoreTile(tile);
            tiles.clear();
        }
    }

    @android.annotation.TargetApi(24)
    private static float radiusOf(Drawable background, View tile) {
        float radius = 0f;
        if (background instanceof GradientDrawable) {
            try {
                radius = ((GradientDrawable) background).getCornerRadius();
            } catch (RuntimeException ignored) {
                // use the default below
            }
        }
        return radius > 0f ? radius : 16f * tile.getResources().getDisplayMetrics().density;
    }

    private static View find(View root, String className, String idName) {
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            View view = queue.poll();
            if (className != null && className.equals(view.getClass().getName())) return view;
            if (idName != null && idName.equals(idName(view))) return view;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
        }
        return null;
    }

    private static String idName(View view) {
        if (view.getId() == View.NO_ID) return null;
        try {
            return view.getResources().getResourceEntryName(view.getId());
        } catch (RuntimeException unnamed) {
            return null;
        }
    }
}
