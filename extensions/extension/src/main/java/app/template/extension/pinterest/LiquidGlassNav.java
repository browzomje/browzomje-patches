package app.browzomje.extension.pinterest;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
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
 * tiles and the {@code main_container} feed behind it. Nothing obfuscated is touched. A draw
 * listener re-applies the glass if Pinterest sets a new background and redraws the tiles whenever
 * the screen draws, so the glass follows the feed while it scrolls. Android 12 and newer only.
 */
public final class LiquidGlassNav {
    private LiquidGlassNav() {}

    private static final String CHANNEL = "liquid-glass";
    private static final String NAV_CLASS = "com.pinterest.navigation.view.FloatingBottomNavBar";
    private static final String TILE_ID = "tab_item_root";
    private static final String SOURCE_ID = "main_container";
    private static final long RESCAN_MS = 500L;
    private static final int MAX_FAILURES = 3;

    public static void onMainCreate(Object owner, Object savedState) {
        if (!(owner instanceof Activity) || Build.VERSION.SDK_INT < 31) return;
        final Activity activity = (Activity) owner;
        new Handler(Looper.getMainLooper()).post(() -> attach(activity));
    }

    private static void attach(Activity activity) {
        try {
            final View decor = activity.getWindow().getDecorView();
            final Frame frame = new Frame(decor);
            decor.getViewTreeObserver().addOnPreDrawListener(frame);
            decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {}
                @Override public void onViewDetachedFromWindow(View v) { frame.stop(); }
            });
            MorpheLog.ok(CHANNEL, "waiting for the bottom navigation");
        } catch (RuntimeException failure) {
            MorpheLog.w(CHANNEL, "could not start: " + failure);
        }
    }

    private static final class Frame implements ViewTreeObserver.OnPreDrawListener {
        private final View decor;
        private final List<View> tiles = new ArrayList<>();
        private View nav;
        private View source;
        private long lastScan;
        private long lastTiles;
        private int failures;
        private boolean reported;
        private boolean stopped;

        Frame(View decor) { this.decor = decor; }

        @Override
        public boolean onPreDraw() {
            if (stopped) return true;
            try {
                step();
            } catch (RuntimeException failure) {
                if (++failures >= MAX_FAILURES) {
                    MorpheLog.w(CHANNEL, "disabled after errors: " + failure);
                    stop();
                    restore();
                }
            }
            return true;
        }

        private void step() {
            if (!decor.hasWindowFocus()) return;
            long now = SystemClock.uptimeMillis();
            if (nav == null || !nav.isAttachedToWindow()) {
                if (now - lastScan < RESCAN_MS) return;
                lastScan = now;
                nav = find(decor, NAV_CLASS, null);
                tiles.clear();
                if (nav == null) return;
            }
            if (source == null || !source.isAttachedToWindow()) {
                source = find(decor, null, SOURCE_ID);
                if (source == null) return;
            }
            if (!nav.isShown()) return;
            if (tiles.isEmpty() || now - lastTiles >= RESCAN_MS) {
                lastTiles = now;
                tiles.clear();
                collectTiles(nav);
            }
            for (View tile : tiles) {
                if (!tile.isAttachedToWindow()) continue;
                Drawable background = tile.getBackground();
                if (background instanceof LiquidGlassDrawable) {
                    ((LiquidGlassDrawable) background).setSource(source);
                } else {
                    tile.setBackground(new LiquidGlassDrawable(tile, source, background, radiusOf(background, tile)));
                    if (!reported) {
                        reported = true;
                        MorpheLog.ok(CHANNEL, "glass applied to " + tiles.size() + " tiles"
                                + (Build.VERSION.SDK_INT >= 33 ? " (lens shader)" : " (blur only)"));
                    }
                }
                tile.invalidate();
            }
        }

        private void collectTiles(View root) {
            if (TILE_ID.equals(idName(root))) {
                tiles.add(root);
                return;
            }
            if (!(root instanceof ViewGroup)) return;
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) collectTiles(group.getChildAt(i));
        }

        void stop() {
            stopped = true;
            decor.getViewTreeObserver().removeOnPreDrawListener(this);
        }

        /** Puts Pinterest's own white tiles back. */
        private void restore() {
            for (View tile : tiles) {
                Drawable background = tile.getBackground();
                if (background instanceof LiquidGlassDrawable) {
                    tile.setBackground(((LiquidGlassDrawable) background).original());
                }
            }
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
