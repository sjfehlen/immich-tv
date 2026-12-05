package com.fehlenfusion.immichscreensaver;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

/**
 * Harry Potter "moving pictures": an ornate gilt frame around the whole photo, drawn once (it
 * never invalidates itself). {@link #candlelight} is its companion: a warm vignette whose alpha
 * the slideshow breathes slowly, so the photo seems lit by flickering candles.
 *
 * Compact mode (used when the Christmas theme is on too, which already fills the edges with
 * lights and snow) halves the frame and drops the mid-edge diamonds.
 */
final class PortraitFrame extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path diamond = new Path();
    private final GradientDrawable shade = new GradientDrawable();
    private final float d;
    private final boolean compact;

    PortraitFrame(Context c, boolean compact) {
        super(c);
        this.compact = compact;
        d = c.getResources().getDisplayMetrics().density;
        setFocusable(false);
        setClickable(false);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        float k = compact ? 0.5f : 1f;
        float t = 16f * d * k;

        // Inner shadow, so the photo sits behind the frame rather than on it.
        int[] fade = {compact ? 0x40000000 : 0x66000000, 0x00000000};
        float s = 26f * d * k;
        shade.setColors(fade);
        shade.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        shade.setBounds(0, (int) t, w, (int) (t + s));
        shade.draw(canvas);
        shade.setOrientation(GradientDrawable.Orientation.BOTTOM_TOP);
        shade.setBounds(0, (int) (h - t - s), w, (int) (h - t));
        shade.draw(canvas);
        shade.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
        shade.setBounds((int) t, 0, (int) (t + s), h);
        shade.draw(canvas);
        shade.setOrientation(GradientDrawable.Orientation.RIGHT_LEFT);
        shade.setBounds((int) (w - t - s), 0, (int) (w - t), h);
        shade.draw(canvas);

        // Dark wood band.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF3A2312);
        canvas.drawRect(0, 0, w, t, paint);
        canvas.drawRect(0, h - t, w, h, paint);
        canvas.drawRect(0, t, t, h - t, paint);
        canvas.drawRect(w - t, t, w, h - t, paint);

        // Mouldings: dark outer edge, a fine soft-gold line (full size only), then the gold lip.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f * d);
        paint.setColor(0xFF1A0F07);
        canvas.drawRect(0.6f * d, 0.6f * d, w - 0.6f * d, h - 0.6f * d, paint);
        if (!compact) {
            paint.setColor(Hogwarts.GOLD_SOFT);
            paint.setAlpha(190);
            canvas.drawRect(t - 7f * d, t - 7f * d, w - t + 7f * d, h - t + 7f * d, paint);
        }
        paint.setStrokeWidth((compact ? 2f : 3f) * d);
        paint.setColor(Hogwarts.GOLD);
        paint.setAlpha(255);
        float lip = (compact ? 1f : 1.5f) * d;
        canvas.drawRect(t - lip, t - lip, w - t + lip, h - t + lip, paint);

        // Corner bosses, and in full size a diamond at the middle of the top and bottom.
        paint.setStyle(Paint.Style.FILL);
        float[][] corners = {{t, t}, {w - t, t}, {t, h - t}, {w - t, h - t}};
        for (float[] c : corners) {
            paint.setColor(Hogwarts.GOLD);
            canvas.drawCircle(c[0], c[1], 8f * d * k, paint);
            paint.setColor(0xFF3A2312);
            canvas.drawCircle(c[0], c[1], 3.2f * d * k, paint);
        }
        if (compact) return;
        paint.setColor(Hogwarts.GOLD);
        for (int row = 0; row < 2; row++) {
            float cy = row == 0 ? t - 7f * d : h - t + 7f * d;
            diamond.reset();
            diamond.moveTo(w / 2f, cy - 7f * d);
            diamond.lineTo(w / 2f + 11f * d, cy);
            diamond.lineTo(w / 2f, cy + 7f * d);
            diamond.lineTo(w / 2f - 11f * d, cy);
            diamond.close();
            canvas.drawPath(diamond, paint);
        }
    }

    /** A warm vignette; fade its alpha slowly up and down for the candle-lit feel. */
    static View candlelight(Context c) {
        return new View(c) {
            private final Paint p = new Paint();

            @Override
            protected void onSizeChanged(int w, int h, int ow, int oh) {
                float r = (float) Math.hypot(w, h) / 2f;
                p.setShader(new RadialGradient(w / 2f, h / 2f, r,
                        new int[]{0x00000000, 0x00000000, 0x66241000},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            }

            @Override
            protected void onDraw(Canvas canvas) {
                canvas.drawRect(0, 0, getWidth(), getHeight(), p);
            }
        };
    }
}
