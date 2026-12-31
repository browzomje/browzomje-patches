package app.browzomje.extension.pinterest;

import android.graphics.Canvas;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

/**
 * A rounded "liquid glass" surface: the feed behind it is captured into a render node, blurred a
 * little and bent toward the centre near the rim with a slight colour split (an AGSL shader on
 * Android 13+, blur only on Android 12), then topped with a faint veil and a bright rim.
 *
 * <p>The backdrop is the view passed as {@code source}. It is drawn into the node every time the
 * surface is drawn, offset by where the tile sits over it, so the glass follows scrolling.
 */
@android.annotation.TargetApi(31)
final class LiquidGlassDrawable extends Drawable {
    private static final String SHADER = ""
            + "uniform shader content;\n"
            + "uniform float2 size;\n"
            + "uniform float radius;\n"
            + "uniform float refraction;\n"
            + "uniform float dispersion;\n"
            + "half4 main(float2 p) {\n"
            + "  float2 c = size * 0.5;\n"
            + "  float2 q = abs(p - c) - (c - float2(radius));\n"
            + "  float d = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;\n"
            + "  float inside = clamp(-d / radius, 0.0, 1.0);\n"
            + "  float edge = 1.0 - inside;\n"
            + "  float2 toCenter = c - p;\n"
            + "  float len = max(length(toCenter), 0.001);\n"
            + "  float2 dir = toCenter / len;\n"
            + "  float bend = edge * edge * refraction;\n"
            + "  float2 uv = p + dir * bend;\n"
            + "  float2 lo = float2(0.5);\n"
            + "  float2 hi = size - float2(0.5);\n"
            + "  half r = content.eval(clamp(uv + dir * bend * dispersion, lo, hi)).r;\n"
            + "  half g = content.eval(clamp(uv, lo, hi)).g;\n"
            + "  half b = content.eval(clamp(uv - dir * bend * dispersion, lo, hi)).b;\n"
            + "  half3 col = half3(r, g, b);\n"
            + "  half l = dot(col, half3(0.299, 0.587, 0.114));\n"
            + "  col = half3(l) + (col - half3(l)) * 1.25;\n"
            + "  col = col * 1.04 + 0.03;\n"
            + "  col += half(smoothstep(0.55, 1.0, edge) * 0.35);\n"
            + "  return half4(clamp(col, 0.0, 1.0), 1.0);\n"
            + "}\n";

    private final View tile;
    private final Drawable original;
    private final float radius;
    private final float density;
    private final View source;
    private final Runnable onFailure;
    private boolean failed;
    private final RectF rimRect = new RectF();
    private final RenderNode node = new RenderNode("liquid-glass");
    private final Paint veil = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint frost = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rect = new RectF();
    private final int[] tileAt = new int[2];
    private final int[] sourceAt = new int[2];
    private int effectWidth = -1;
    private int effectHeight = -1;

    LiquidGlassDrawable(View tile, View source, Drawable original, float radius, Runnable onFailure) {
        this.onFailure = onFailure;
        this.tile = tile;
        this.source = source;
        this.original = original;
        this.radius = radius;
        this.density = tile.getResources().getDisplayMetrics().density;
        veil.setStyle(Paint.Style.FILL);
        veil.setColor(0x1FFFFFFF);
        frost.setStyle(Paint.Style.FILL);
        frost.setColor(0xCCFFFFFF);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(1.5f * density);
        node.setClipToBounds(true);
    }

    Drawable original() { return original; }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        int w = bounds.width();
        int h = bounds.height();
        if (w <= 0 || h <= 0) return;
        rect.set(0f, 0f, w, h);
        clip.reset();
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW);

        canvas.save();
        canvas.translate(bounds.left, bounds.top);
        boolean glass = false;
        View backdrop = source;
        if (!failed && canvas.isHardwareAccelerated() && backdrop != null && backdrop.isAttachedToWindow()) {
            try {
                recordBackdrop(backdrop, bounds, w, h);
                int saved = canvas.save();
                try {
                    canvas.clipPath(clip);
                    canvas.drawRenderNode(node);
                } finally {
                    canvas.restoreToCount(saved);
                }
                glass = true;
            } catch (RuntimeException failure) {
                failed = true;
                MorpheLog.w("liquid-glass", "Rendering failed, restoring native navigation");
                onFailure.run();
            }
        }
        if (!glass) canvas.drawPath(clip, frost);
        canvas.drawPath(clip, veil);
        float inset = rim.getStrokeWidth() / 2f;
        if (rim.getShader() == null || rimRect.right != w - inset || rimRect.bottom != h - inset) {
            rimRect.set(inset, inset, w - inset, h - inset);
            rim.setShader(new LinearGradient(0f, 0f, w, h,
                    new int[] {0xE6FFFFFF, 0x33FFFFFF, 0x99FFFFFF}, new float[] {0f, 0.5f, 1f},
                    Shader.TileMode.CLAMP));
        }
        canvas.drawRoundRect(rimRect, radius - inset, radius - inset, rim);
        canvas.restore();
    }

    private void recordBackdrop(View backdrop, Rect bounds, int w, int h) {
        tile.getLocationInWindow(tileAt);
        backdrop.getLocationInWindow(sourceAt);
        float dx = tileAt[0] - sourceAt[0] + bounds.left;
        float dy = tileAt[1] - sourceAt[1] + bounds.top;
        if (w != effectWidth || h != effectHeight) {
            node.setRenderEffect(buildEffect(w, h));
            effectWidth = w;
            effectHeight = h;
        }
        node.setPosition(0, 0, w, h);
        Canvas recording = node.beginRecording(w, h);
        try {
            // Where the feed is transparent the window background shows through, so paint that first
            // (otherwise those pixels are captured as black).
            recording.drawColor(backdropColor(backdrop));
            recording.translate(-dx, -dy);
            backdrop.draw(recording);
        } finally {
            node.endRecording();
        }
    }

    private static int backdropColor(View anchor) {
        Drawable background = anchor.getRootView().getBackground();
        if (background instanceof ColorDrawable) return 0xFF000000 | ((ColorDrawable) background).getColor();
        TypedValue value = new TypedValue();
        if (anchor.getContext().getTheme().resolveAttribute(android.R.attr.colorBackground, value, true)
                && value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return 0xFF000000 | value.data;
        }
        return 0xFFFFFFFF;
    }

    private RenderEffect buildEffect(int w, int h) {
        float blurPx = 1f * density;
        RenderEffect blur = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP);
        if (Build.VERSION.SDK_INT < 33) return blur;
        return Agsl.chain(blur, SHADER, w, h, radius);
    }

    /** Kept in its own class so Android 12 never loads the Android 13 shader types. */
    @android.annotation.TargetApi(33)
    private static final class Agsl {
        static RenderEffect chain(RenderEffect blur, String source, int w, int h, float radius) {
            RuntimeShader shader = new RuntimeShader(source);
            shader.setFloatUniform("size", w, h);
            shader.setFloatUniform("radius", radius);
            shader.setFloatUniform("refraction", radius * 0.55f);
            shader.setFloatUniform("dispersion", 0.05f);
            RenderEffect lens = RenderEffect.createRuntimeShaderEffect(shader, "content");
            return RenderEffect.createChainEffect(lens, blur);
        }
    }

    @Override public void setAlpha(int alpha) { /* fixed look */ }
    @Override public void setColorFilter(ColorFilter colorFilter) { /* fixed look */ }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
