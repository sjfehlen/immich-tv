package com.fehlenfusion.immichscreensaver;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * Harry Potter overlay for the home screen: a golden snitch that darts about the screen leaving
 * a fading trail, floating candles drifting near the top and a little golden magic dust. Draws
 * only while visible and attached; never takes focus or key events.
 *
 * Sits happily with {@link ChristmasView}: when both are on, the candles hang lower so they clear
 * the string of lights along the top edge, and the snow keeps falling behind the snitch.
 */
final class HogwartsView extends View {
    private static final int DUST = 42;
    private static final int TRAIL = 20;
    private static final int CANDLES = 6;
    private static final long TRAIL_STEP_MS = 22;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path flame = new Path();
    private final RectF rect = new RectF();
    private final Random rnd = new Random();
    private final float density;

    // magic dust: 0..1 of the screen
    private final float[] dx = new float[DUST], dy = new float[DUST], dr = new float[DUST],
            dv = new float[DUST], dp = new float[DUST];
    // candles
    private final float[] cx = new float[CANDLES], cy = new float[CANDLES], cp = new float[CANDLES],
            ch = new float[CANDLES];
    // snitch (pixels)
    private float sx = -1, sy, vx, vy, tx, ty;
    private long retargetAt, boostUntil, lastTrail;
    private final float[] trailX = new float[TRAIL], trailY = new float[TRAIL];
    private int trailHead, trailCount;

    private long last;
    private boolean running;
    private boolean withLights;

    HogwartsView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        setFocusable(false);
        setClickable(false);
        for (int i = 0; i < DUST; i++) {
            dx[i] = rnd.nextFloat();
            dy[i] = rnd.nextFloat();
            dr[i] = 0.8f + rnd.nextFloat() * 1.6f;
            dv[i] = 0.008f + rnd.nextFloat() * 0.02f;
            dp[i] = rnd.nextFloat() * 6.28f;
        }
        for (int i = 0; i < CANDLES; i++) {
            // The clock panel owns the top-left, so the candles drift over the right-hand side.
            cx[i] = 0.40f + 0.56f * (i + rnd.nextFloat() * 0.6f) / CANDLES;
            cp[i] = rnd.nextFloat() * 6.28f;
            ch[i] = 0.8f + rnd.nextFloat() * 0.5f;
        }
        placeCandles();
    }

    /** @param withChristmasLights true when the Christmas theme is on too (candles then hang lower). */
    void setActive(boolean on, boolean withChristmasLights) {
        withLights = withChristmasLights;
        placeCandles();
        setVisibility(on ? VISIBLE : GONE);
    }

    private void placeCandles() {
        float base = withLights ? 0.17f : 0.07f; // below the Christmas wire when it is there
        for (int i = 0; i < CANDLES; i++) cy[i] = base + 0.09f * ((i * 5) % CANDLES) / CANDLES;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        last = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility == VISIBLE && running) {
            last = SystemClock.uptimeMillis();
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.1f, (now - last) / 1000f);
        last = now;
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) {
            postInvalidateOnAnimation();
            return;
        }
        drawDust(canvas, w, h, dt, now);
        drawCandles(canvas, w, h, now);
        stepSnitch(dt, w, h, now);
        drawSnitch(canvas, now);
        if (running && getVisibility() == VISIBLE) postInvalidateOnAnimation();
    }

    // ------------------------------------------------------------ magic dust

    private void drawDust(Canvas canvas, int w, int h, float dt, long now) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFE9A0);
        for (int i = 0; i < DUST; i++) {
            dy[i] -= dv[i] * dt; // rises slowly
            if (dy[i] < -0.02f) {
                dy[i] = 1.02f;
                dx[i] = rnd.nextFloat();
            }
            float tw = 0.5f + 0.5f * (float) Math.sin(now / 520.0 + dp[i]);
            paint.setAlpha((int) (40 + 150 * tw));
            canvas.drawCircle(dx[i] * w, dy[i] * h, dr[i] * density * (0.7f + 0.5f * tw), paint);
        }
    }

    // ------------------------------------------------------------ candles

    private void drawCandles(Canvas canvas, int w, int h, long now) {
        float bodyW = 7f * density, bodyH = 30f * density;
        for (int i = 0; i < CANDLES; i++) {
            float x = cx[i] * w;
            float top = cy[i] * h + (float) Math.sin(now / 1500.0 + cp[i]) * 6f * density;
            float bh = bodyH * ch[i];

            // wax, with a shaded side
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFF6EBCB);
            paint.setAlpha(235);
            rect.set(x - bodyW / 2, top, x + bodyW / 2, top + bh);
            canvas.drawRoundRect(rect, 2f * density, 2f * density, paint);
            paint.setColor(0xFFD9C79A);
            paint.setAlpha(200);
            rect.set(x + bodyW * 0.1f, top, x + bodyW / 2, top + bh);
            canvas.drawRoundRect(rect, 2f * density, 2f * density, paint);

            // flame, flickering
            float fl = 0.85f + 0.15f * (float) Math.sin(now / 90.0 + cp[i] * 3)
                    + 0.08f * (float) Math.sin(now / 37.0 + cp[i]);
            float fh = 13f * density * fl, fw = 4.6f * density;
            float lean = (float) Math.sin(now / 410.0 + cp[i]) * 1.6f * density;
            float fy = top - 2f * density;
            paint.setColor(0xFFFFC857);
            paint.setAlpha(38);
            canvas.drawCircle(x + lean * 0.5f, fy - fh * 0.45f, 22f * density * fl, paint); // glow
            drawFlame(canvas, x, fy, fw, fh, lean, 0xFFFF9F1C, 235);
            drawFlame(canvas, x, fy, fw * 0.55f, fh * 0.62f, lean * 0.6f, 0xFFFFF1A8, 255);
        }
    }

    private void drawFlame(Canvas canvas, float x, float base, float w, float h, float lean,
                           int color, int alpha) {
        flame.reset();
        flame.moveTo(x, base);
        flame.quadTo(x - w, base - h * 0.35f, x + lean, base - h);
        flame.quadTo(x + w, base - h * 0.35f, x, base);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setAlpha(alpha);
        canvas.drawPath(flame, paint);
    }

    // ------------------------------------------------------------ golden snitch

    private void pickTarget(int w, int h, long now) {
        float r = rnd.nextFloat();
        if (r < 0.18f) { // hover: a short, lazy hop
            tx = clamp(sx + (rnd.nextFloat() - 0.5f) * 140f * density, 0.05f * w, 0.95f * w);
            ty = clamp(sy + (rnd.nextFloat() - 0.5f) * 100f * density, 0.08f * h, 0.92f * h);
            retargetAt = now + 700 + (long) (rnd.nextFloat() * 700);
        } else {
            tx = w * (0.05f + 0.9f * rnd.nextFloat());
            ty = h * (0.08f + 0.84f * rnd.nextFloat());
            retargetAt = now + 1100 + (long) (rnd.nextFloat() * 2400);
            if (r > 0.72f) boostUntil = now + 450; // a sudden dart
        }
    }

    private void stepSnitch(float dt, int w, int h, long now) {
        if (sx < 0) { // first frame: enter from a side edge
            sx = rnd.nextBoolean() ? -20f * density : w + 20f * density;
            sy = h * (0.2f + 0.5f * rnd.nextFloat());
            pickTarget(w, h, now);
        }
        float ddx = tx - sx, ddy = ty - sy;
        float dist = (float) Math.hypot(ddx, ddy);
        if (now >= retargetAt || dist < 30f * density) pickTarget(w, h, now);
        if (dist < 1f) dist = 1f;
        boolean dart = now < boostUntil;
        float top = (dart ? 1000f : 240f) * density;
        float ease = Math.min(1f, dt * (dart ? 9f : 2.6f));
        vx += (ddx / dist * top - vx) * ease;
        vy += (ddy / dist * top - vy) * ease;
        // Nervous wobble across the line of flight.
        float speed = Math.max(1f, (float) Math.hypot(vx, vy));
        float wob = (float) Math.sin(now / 130.0) * 55f * density;
        sx += (vx - vy / speed * wob) * dt;
        sy += (vy + vx / speed * wob) * dt;

        if (now - lastTrail >= TRAIL_STEP_MS) {
            lastTrail = now;
            trailX[trailHead] = sx;
            trailY[trailHead] = sy;
            trailHead = (trailHead + 1) % TRAIL;
            if (trailCount < TRAIL) trailCount++;
        }
    }

    private void drawSnitch(Canvas canvas, long now) {
        paint.setStyle(Paint.Style.FILL);
        // Trail, oldest first.
        for (int k = 0; k < trailCount; k++) {
            int idx = (trailHead - trailCount + k + TRAIL * 2) % TRAIL;
            float f = (k + 1f) / trailCount;
            paint.setColor(0xFFFFE08A);
            paint.setAlpha((int) (150 * f * f));
            canvas.drawCircle(trailX[idx], trailY[idx], (1.5f + 5f * f) * density, paint);
        }

        float body = 8f * density;
        paint.setColor(0xFFFFD34E);
        paint.setAlpha(46);
        canvas.drawCircle(sx, sy, body * 3.2f, paint); // glow

        // Wings beat very fast, mirrored about the ball.
        float flap = (float) Math.sin(now / 38.0);
        float len = 30f * density, thick = 9f * density * (0.55f + 0.45f * Math.abs(flap));
        for (int side = -1; side <= 1; side += 2) {
            canvas.save();
            canvas.translate(sx, sy);
            canvas.rotate(side * (-20f + 26f * flap));
            float inner = body * 0.7f;
            if (side > 0) rect.set(inner, -thick / 2, inner + len, thick / 2);
            else rect.set(-inner - len, -thick / 2, -inner, thick / 2);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha(165);
            canvas.drawOval(rect, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1f * density);
            paint.setColor(Hogwarts.GOLD_SOFT);
            paint.setAlpha(230);
            canvas.drawOval(rect, paint);
            canvas.restore();
        }

        // The ball: gold, a bright highlight and a fine engraved band.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Hogwarts.GOLD);
        paint.setAlpha(255);
        canvas.drawCircle(sx, sy, body, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f * density);
        paint.setColor(0xFF8A6A12);
        canvas.drawCircle(sx, sy, body * 0.62f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFF6C4);
        canvas.drawCircle(sx - body * 0.32f, sy - body * 0.36f, body * 0.3f, paint);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
