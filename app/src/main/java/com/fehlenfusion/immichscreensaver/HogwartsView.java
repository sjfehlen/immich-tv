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
 * Harry Potter overlay for the home screen, built as easter eggs: most of the time only a little
 * gold dust drifts up. Every so often a golden snitch drops in, wanders slowly for a few seconds
 * and slips off the screen again; and now and then a wizard (sometimes two) on a broomstick
 * sweeps across. Draws only while visible and attached; never takes focus or key events.
 *
 * Sits happily with {@link ChristmasView}: when both are on, the wizards fly below the string of
 * lights along the top edge, and the snow keeps falling behind them.
 */
final class HogwartsView extends View {
    private static final int DUST = 36;
    private static final int TRAIL = 16;
    private static final long TRAIL_STEP_MS = 30;
    private static final int[] CLOAKS = {0xFF5A1A26, 0xFF1E2F5C, 0xFF1F4A33, 0xFF3A2A12};
    private static final int[] SCARVES = {0xFFD4AF37, 0xFFB3262E, 0xFF2C6BB3, 0xFF2E8B57};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final Random rnd = new Random();
    private final float density;

    // magic dust: 0..1 of the screen
    private final float[] dx = new float[DUST], dy = new float[DUST], dr = new float[DUST],
            dv = new float[DUST], dp = new float[DUST];

    // snitch (pixels); present only between its entrance and exit
    private boolean snitch;
    private boolean snitchLeaving;
    private long snitchLeaveAt, nextSnitchAt;
    private float sx, sy, vx, vy, tx, ty;
    private long retargetAt, lastTrail;
    private final float[] trailX = new float[TRAIL], trailY = new float[TRAIL];
    private int trailHead, trailCount;

    // wizards on brooms
    private static final class Wizard {
        float x, y, speed, phase;
        int dir, cloak, scarf;
        boolean live;
    }

    private final Wizard[] wizards = {new Wizard(), new Wizard()};
    private long nextWizardAt;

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
            dr[i] = 0.8f + rnd.nextFloat() * 1.4f;
            dv[i] = 0.006f + rnd.nextFloat() * 0.016f;
            dp[i] = rnd.nextFloat() * 6.28f;
        }
    }

    /** @param withChristmasLights true when the Christmas theme is on too (wizards then fly lower). */
    void setActive(boolean on, boolean withChristmasLights) {
        withLights = withChristmasLights;
        setVisibility(on ? VISIBLE : GONE);
    }

    /** First visits come soon, so the effect is easy to find; after that they are rare. */
    private void scheduleFirst(long now) {
        nextSnitchAt = now + 12_000 + (long) (rnd.nextFloat() * 18_000);
        nextWizardAt = now + 25_000 + (long) (rnd.nextFloat() * 25_000);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        last = SystemClock.uptimeMillis();
        snitch = false;
        for (Wizard w : wizards) w.live = false;
        scheduleFirst(last);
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
            snitch = false;
            for (Wizard w : wizards) w.live = false;
            scheduleFirst(last);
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

        if (!snitch && now >= nextSnitchAt) startSnitch(w, h, now);
        if (snitch) {
            stepSnitch(dt, w, h, now);
            drawSnitch(canvas, now);
        }

        if (now >= nextWizardAt && !anyWizard()) startWizards(w, h, now);
        for (Wizard wz : wizards) {
            if (!wz.live) continue;
            wz.x += wz.dir * wz.speed * dt;
            float margin = 90f * density;
            if ((wz.dir > 0 && wz.x > w + margin) || (wz.dir < 0 && wz.x < -margin)) {
                wz.live = false;
                if (!anyWizard()) nextWizardAt = now + 45_000 + (long) (rnd.nextFloat() * 75_000);
                continue;
            }
            drawWizard(canvas, wz, now);
        }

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
            paint.setAlpha((int) (30 + 120 * tw));
            canvas.drawCircle(dx[i] * w, dy[i] * h, dr[i] * density * (0.7f + 0.5f * tw), paint);
        }
    }

    // ------------------------------------------------------------ wizards on broomsticks

    private boolean anyWizard() {
        for (Wizard w : wizards) if (w.live) return true;
        return false;
    }

    private void startWizards(int w, int h, long now) {
        int count = rnd.nextFloat() < 0.2f ? 2 : 1;
        int dir = rnd.nextBoolean() ? 1 : -1;
        float top = withLights ? 0.20f : 0.10f; // clear of the Christmas wire when it is there
        float baseY = h * (top + (0.62f - top) * rnd.nextFloat());
        float speed = (95f + rnd.nextFloat() * 45f) * density;
        for (int i = 0; i < count; i++) {
            Wizard wz = wizards[i];
            wz.live = true;
            wz.dir = dir;
            wz.speed = speed * (0.92f + 0.16f * rnd.nextFloat());
            wz.x = dir > 0 ? -90f * density - i * 120f * density : w + 90f * density + i * 120f * density;
            wz.y = clamp(baseY + i * 46f * density * (rnd.nextBoolean() ? 1 : -1), 0.08f * h, 0.7f * h);
            wz.phase = rnd.nextFloat() * 6.28f;
            wz.cloak = CLOAKS[rnd.nextInt(CLOAKS.length)];
            wz.scarf = SCARVES[rnd.nextInt(SCARVES.length)];
        }
    }

    /** A small silhouette on a broom, facing its direction of travel, with a spark trail. */
    private void drawWizard(Canvas canvas, Wizard wz, long now) {
        float d = density;
        float bob = (float) Math.sin(now / 420.0 + wz.phase) * 5f * d;
        canvas.save();
        canvas.translate(wz.x, wz.y + bob);
        canvas.scale(wz.dir, 1f); // drawn facing right
        canvas.rotate((float) Math.sin(now / 650.0 + wz.phase) * 3f);

        // sparkles behind the broom
        paint.setStyle(Paint.Style.FILL);
        for (int k = 0; k < 7; k++) {
            float f = 1f - k / 7f;
            float sxk = (-40f - k * 10f) * d;
            float syk = (3f + (float) Math.sin(now / 140.0 + k * 1.3 + wz.phase) * 3.5f) * d;
            paint.setColor(0xFFFFE08A);
            paint.setAlpha((int) (200 * f * f));
            canvas.drawCircle(sxk, syk, (1f + 1.8f * f) * d, paint);
        }

        // broom: bristles, then the handle
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(1.4f * d);
        paint.setColor(0xFFB98B4B);
        paint.setAlpha(255);
        for (int k = -1; k <= 1; k++) {
            canvas.drawLine(-24f * d, 3f * d, -38f * d, (3f + k * 4f) * d, paint);
        }
        paint.setStrokeWidth(2.6f * d);
        paint.setColor(0xFF6B4423);
        canvas.drawLine(-24f * d, 3f * d, 24f * d, 1f * d, paint);

        // cloak streaming behind
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(wz.cloak);
        paint.setAlpha(245);
        path.reset();
        path.moveTo(2f * d, -17f * d);
        path.quadTo(-14f * d, -16f * d + (float) Math.sin(now / 160.0 + wz.phase) * 2f * d, -27f * d, -6f * d);
        path.quadTo(-12f * d, -4f * d, -2f * d, -1f * d);
        path.close();
        canvas.drawPath(path, paint);

        // torso and legs
        rect.set(-3.5f * d, -17f * d, 4.5f * d, -1f * d);
        canvas.drawRoundRect(rect, 3f * d, 3f * d, paint);
        paint.setStrokeWidth(3f * d);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawLine(0f, -2f * d, 9f * d, 3f * d, paint);

        // scarf: a band at the neck with a tail in the house colours
        paint.setColor(wz.scarf);
        paint.setStrokeWidth(2.2f * d);
        canvas.drawLine(-1f * d, -17f * d, -13f * d, -12f * d + (float) Math.sin(now / 130.0 + wz.phase) * 1.5f * d, paint);

        // arm to the handle
        paint.setColor(wz.cloak);
        paint.setStrokeWidth(2.6f * d);
        canvas.drawLine(2f * d, -13f * d, 12f * d, 0f, paint);

        // head
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFF1C9A0);
        canvas.drawCircle(2.5f * d, -21f * d, 4.4f * d, paint);

        // pointed hat, tip swept back
        paint.setColor(0xFF1A1420);
        rect.set(-3.5f * d, -25.2f * d, 9.5f * d, -23f * d);
        canvas.drawOval(rect, paint); // brim
        path.reset();
        path.moveTo(-1.5f * d, -24.5f * d);
        path.quadTo(1f * d, -33f * d, -9f * d, -36f * d);
        path.quadTo(4f * d, -32f * d, 7f * d, -24.5f * d);
        path.close();
        canvas.drawPath(path, paint);
        paint.setColor(0xFFD4AF37);
        rect.set(0.5f * d, -27f * d, 6.5f * d, -25.5f * d);
        canvas.drawRect(rect, paint); // hat band

        canvas.restore();
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    // ------------------------------------------------------------ golden snitch (easter egg)

    private void startSnitch(int w, int h, long now) {
        snitch = true;
        snitchLeaving = false;
        snitchLeaveAt = now + 9_000 + (long) (rnd.nextFloat() * 5_000);
        sx = rnd.nextBoolean() ? -20f * density : w + 20f * density;
        sy = h * (0.2f + 0.5f * rnd.nextFloat());
        vx = vy = 0f;
        trailCount = 0;
        pickTarget(w, h, now);
    }

    private void pickTarget(int w, int h, long now) {
        if (snitchLeaving) {
            // Out through the nearest side.
            tx = sx < w / 2f ? -60f * density : w + 60f * density;
            ty = sy;
            retargetAt = Long.MAX_VALUE;
            return;
        }
        if (rnd.nextFloat() < 0.25f) { // hover: a short, lazy hop
            tx = clamp(sx + (rnd.nextFloat() - 0.5f) * 120f * density, 0.05f * w, 0.95f * w);
            ty = clamp(sy + (rnd.nextFloat() - 0.5f) * 90f * density, 0.1f * h, 0.9f * h);
            retargetAt = now + 900 + (long) (rnd.nextFloat() * 800);
        } else {
            tx = w * (0.08f + 0.84f * rnd.nextFloat());
            ty = h * (0.12f + 0.76f * rnd.nextFloat());
            retargetAt = now + 1800 + (long) (rnd.nextFloat() * 2600);
        }
    }

    private void stepSnitch(float dt, int w, int h, long now) {
        if (!snitchLeaving && now >= snitchLeaveAt) {
            snitchLeaving = true;
            pickTarget(w, h, now);
        }
        float ddx = tx - sx, ddy = ty - sy;
        float dist = (float) Math.hypot(ddx, ddy);
        if (!snitchLeaving && (now >= retargetAt || dist < 30f * density)) {
            pickTarget(w, h, now);
            ddx = tx - sx;
            ddy = ty - sy;
            dist = (float) Math.hypot(ddx, ddy);
        }
        if (dist < 1f) dist = 1f;
        float top = (snitchLeaving ? 170f : 85f) * density; // unhurried
        float ease = Math.min(1f, dt * 1.6f);
        vx += (ddx / dist * top - vx) * ease;
        vy += (ddy / dist * top - vy) * ease;
        // A gentle wobble across the line of flight.
        float speed = Math.max(1f, (float) Math.hypot(vx, vy));
        float wob = (float) Math.sin(now / 260.0) * 22f * density;
        sx += (vx - vy / speed * wob) * dt;
        sy += (vy + vx / speed * wob) * dt;

        if (now - lastTrail >= TRAIL_STEP_MS) {
            lastTrail = now;
            trailX[trailHead] = sx;
            trailY[trailHead] = sy;
            trailHead = (trailHead + 1) % TRAIL;
            if (trailCount < TRAIL) trailCount++;
        }

        if (snitchLeaving && (sx < -40f * density || sx > w + 40f * density)) {
            snitch = false;
            nextSnitchAt = now + 50_000 + (long) (rnd.nextFloat() * 90_000);
        }
    }

    private void drawSnitch(Canvas canvas, long now) {
        paint.setStyle(Paint.Style.FILL);
        // Trail, oldest first.
        for (int k = 0; k < trailCount; k++) {
            int idx = (trailHead - trailCount + k + TRAIL * 2) % TRAIL;
            float f = (k + 1f) / trailCount;
            paint.setColor(0xFFFFE08A);
            paint.setAlpha((int) (120 * f * f));
            canvas.drawCircle(trailX[idx], trailY[idx], (1.2f + 4f * f) * density, paint);
        }

        float body = 7f * density;
        paint.setColor(0xFFFFD34E);
        paint.setAlpha(42);
        canvas.drawCircle(sx, sy, body * 3f, paint); // glow

        // Wings beat very fast, mirrored about the ball.
        float flap = (float) Math.sin(now / 38.0);
        float len = 26f * density, thick = 8f * density * (0.55f + 0.45f * Math.abs(flap));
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
