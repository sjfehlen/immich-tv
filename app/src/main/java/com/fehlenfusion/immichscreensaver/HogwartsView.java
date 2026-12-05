package com.fehlenfusion.immichscreensaver;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Calendar;
import java.util.Random;

/**
 * Harry Potter overlay, built as easter eggs: most of the time only a little gold dust drifts up.
 * Every so often one visitor crosses the screen (never two kinds at once): a golden snitch that
 * wanders and slips away, a wizard (sometimes two) on a broomstick, an owl towing a banner with
 * the days left until Christmas, or, rarely, a silver stag Patronus. Each kind can be switched off
 * in Settings. Separately, {@link #castSpell} fires a burst of sparks and a spell name from an app
 * tile as it is opened.
 *
 * Draws only while visible and attached; never takes focus or key events. Sits happily with
 * {@link ChristmasView}: when both are on, flyers keep below the string of lights.
 */
final class HogwartsView extends View {
    private static final int DUST = 36;
    private static final int TRAIL = 16;
    private static final long TRAIL_STEP_MS = 30;
    private static final int[] CLOAKS = {0xFF5A1A26, 0xFF1E2F5C, 0xFF1F4A33, 0xFF3A2A12};
    private static final int[] SCARVES = {0xFFD4AF37, 0xFFB3262E, 0xFF2C6BB3, 0xFF2E8B57};

    private static final int EV_NONE = 0, EV_SNITCH = 1, EV_WIZARD = 2, EV_OWL = 3, EV_PATRONUS = 4;

    private static final String[] SPELLS = {"Lumos", "Alohomora", "Accio", "Revelio",
            "Wingardium Leviosa", "Incendio", "Aguamenti", "Expecto Patronum"};
    private static final int[] SPELL_COLORS = {0xFFFFF3B0, 0xFFFFD34E, 0xFF7FC8FF, 0xFFB69CFF,
            0xFFE8F4FF, 0xFFFF8A3D, 0xFF58B7FF, 0xFFCFEFFF};
    private static final String[] OWL_PHRASES = {"Owl post!", "Mischief managed", "Always",
            "Post for you", "Turn to page 394"};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final Random rnd = new Random();
    private final float density;

    // which visitors are switched on
    private boolean evSnitch, evWizard, evOwl, evPatronus;
    private int event = EV_NONE;
    private long nextEventAt;

    // magic dust: 0..1 of the screen
    private final float[] dx = new float[DUST], dy = new float[DUST], dr = new float[DUST],
            dv = new float[DUST], dp = new float[DUST];

    // snitch (pixels)
    private boolean snitchLeaving;
    private long snitchLeaveAt;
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

    // owl with a banner
    private float owlX, owlY, owlSpeed, owlPhase, bannerW;
    private int owlDir;
    private String owlText = "";

    // patronus
    private float patX, patBase, patSpeed, patPhase;
    private int patDir;

    // spell cast from a tile
    private static final int SPARKS = 56;
    private final float[] px = new float[SPARKS], py = new float[SPARKS], pvx = new float[SPARKS],
            pvy = new float[SPARKS], plife = new float[SPARKS], pmax = new float[SPARKS];
    private final int[] pcol = new int[SPARKS];
    private String spellName;
    private int spellColor;
    private float spellX, spellY;
    private long spellAt;

    private long last;
    private boolean running;
    private boolean withLights;

    HogwartsView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        setFocusable(false);
        setClickable(false);
        text.setTextAlign(Paint.Align.CENTER);
        glow.setShader(new RadialGradient(0f, 0f, 1f,
                new int[]{0x99CFEFFF, 0x33A8D8FF, 0x00A8D8FF}, new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        for (int i = 0; i < DUST; i++) {
            dx[i] = rnd.nextFloat();
            dy[i] = rnd.nextFloat();
            dr[i] = 0.8f + rnd.nextFloat() * 1.4f;
            dv[i] = 0.006f + rnd.nextFloat() * 0.016f;
            dp[i] = rnd.nextFloat() * 6.28f;
        }
    }

    /**
     * @param withChristmasLights true when the Christmas theme is on too (flyers then keep lower)
     * @param p                   which visitors the user has switched on
     */
    void setActive(boolean on, boolean withChristmasLights, Prefs p) {
        withLights = withChristmasLights;
        evSnitch = p.hpSnitch;
        evWizard = p.hpWizards;
        evOwl = p.hpOwl;
        evPatronus = p.hpPatronus;
        setVisibility(on ? VISIBLE : GONE);
    }

    private void reset(long now) {
        last = now;
        event = EV_NONE;
        for (Wizard w : wizards) w.live = false;
        nextEventAt = now + 10_000 + (long) (rnd.nextFloat() * 10_000); // first one comes soon
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        reset(SystemClock.uptimeMillis());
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
            reset(SystemClock.uptimeMillis());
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

        if (event == EV_NONE && now >= nextEventAt) startEvent(w, h, now);
        boolean done = false;
        switch (event) {
            case EV_SNITCH:
                done = stepSnitch(dt, w, h, now);
                drawSnitch(canvas, now);
                break;
            case EV_WIZARD:
                done = stepWizards(canvas, dt, w, now);
                break;
            case EV_OWL:
                done = stepOwl(canvas, dt, w, now);
                break;
            case EV_PATRONUS:
                done = stepPatronus(canvas, dt, w, now);
                break;
            default:
                break;
        }
        if (done) endEvent(now);

        drawSpell(canvas, dt, now);
        if (running && getVisibility() == VISIBLE) postInvalidateOnAnimation();
    }

    // ------------------------------------------------------------ scheduling

    private void endEvent(long now) {
        event = EV_NONE;
        nextEventAt = now + 25_000 + (long) (rnd.nextFloat() * 50_000);
    }

    /** Picks one enabled visitor, weighted so the stag stays rare. */
    private void startEvent(int w, int h, long now) {
        int ws = evSnitch ? 3 : 0, ww = evWizard ? 3 : 0, wo = evOwl ? 2 : 0, wp = evPatronus ? 1 : 0;
        int total = ws + ww + wo + wp;
        if (total == 0) { // everything off: just look again later
            nextEventAt = now + 60_000;
            return;
        }
        int r = rnd.nextInt(total);
        if (r < ws) startSnitch(w, h, now);
        else if (r < ws + ww) startWizards(w, h);
        else if (r < ws + ww + wo) startOwl(w, h);
        else startPatronus(w, h);
    }

    /** Top of the band flyers use: lower when the Christmas string of lights is on. */
    private float flyTop() {
        return withLights ? 0.20f : 0.10f;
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

    private void startWizards(int w, int h) {
        event = EV_WIZARD;
        int count = rnd.nextFloat() < 0.2f ? 2 : 1;
        int dir = rnd.nextBoolean() ? 1 : -1;
        float top = flyTop();
        float baseY = h * (top + (0.62f - top) * rnd.nextFloat());
        float speed = (95f + rnd.nextFloat() * 45f) * density;
        for (int i = 0; i < wizards.length; i++) {
            Wizard wz = wizards[i];
            wz.live = i < count;
            if (!wz.live) continue;
            wz.dir = dir;
            wz.speed = speed * (0.92f + 0.16f * rnd.nextFloat());
            wz.x = dir > 0 ? -90f * density - i * 120f * density : w + 90f * density + i * 120f * density;
            wz.y = clamp(baseY + i * 46f * density * (rnd.nextBoolean() ? 1 : -1), 0.08f * h, 0.7f * h);
            wz.phase = rnd.nextFloat() * 6.28f;
            wz.cloak = CLOAKS[rnd.nextInt(CLOAKS.length)];
            wz.scarf = SCARVES[rnd.nextInt(SCARVES.length)];
        }
    }

    private boolean stepWizards(Canvas canvas, float dt, int w, long now) {
        boolean any = false;
        float margin = 90f * density;
        for (Wizard wz : wizards) {
            if (!wz.live) continue;
            wz.x += wz.dir * wz.speed * dt;
            if ((wz.dir > 0 && wz.x > w + margin) || (wz.dir < 0 && wz.x < -margin)) {
                wz.live = false;
                continue;
            }
            any = true;
            drawWizard(canvas, wz, now);
        }
        return !any;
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

    // ------------------------------------------------------------ owl post

    private void startOwl(int w, int h) {
        event = EV_OWL;
        owlDir = rnd.nextBoolean() ? 1 : -1;
        owlSpeed = (80f + rnd.nextFloat() * 25f) * density;
        owlPhase = rnd.nextFloat() * 6.28f;
        float top = flyTop() + 0.04f;
        owlY = h * (top + (0.40f - top) * rnd.nextFloat());
        owlText = bannerText();
        text.setTypeface(Hogwarts.bold());
        text.setTextSize(17f * density);
        bannerW = text.measureText(owlText) + 34f * density;
        // The owl leaves once the banner's tail has crossed the far edge (see stepOwl).
        bannerReach = (36f + 60f) * density + bannerW;
        owlX = owlDir > 0 ? -60f * density : w + 60f * density;
    }

    private float bannerReach;

    /** Days until Christmas when that theme is on, else a short line. */
    private String bannerText() {
        if (withLights) { // Christmas theme on too
            int days = ChristmasView.daysUntilChristmas(Calendar.getInstance());
            if (days == 0) return "Happy Christmas!";
            return days == 1 ? "1 day until Christmas" : days + " days until Christmas";
        }
        return OWL_PHRASES[rnd.nextInt(OWL_PHRASES.length)];
    }

    private boolean stepOwl(Canvas canvas, float dt, int w, long now) {
        owlX += owlDir * owlSpeed * dt;
        if ((owlDir > 0 && owlX > w + bannerReach) || (owlDir < 0 && owlX < -bannerReach)) return true;
        float d = density;
        float bob = (float) Math.sin(now / 520.0 + owlPhase) * 7f * d;
        float y = owlY + bob;
        drawBanner(canvas, owlX, y, now);

        canvas.save();
        canvas.translate(owlX, y);
        canvas.scale(owlDir, 1f); // drawn facing right
        float flap = -10f + 45f * (float) Math.sin(now / 120.0 + owlPhase);
        drawWing(canvas, flap + 12f, 0xFF9A9486, 255); // far wing
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFDAD3C2); // tail
        path.reset();
        path.moveTo(-14f * d, -2f * d);
        path.lineTo(-28f * d, -6f * d);
        path.lineTo(-28f * d, 3f * d);
        path.lineTo(-14f * d, 4f * d);
        path.close();
        canvas.drawPath(path, paint);
        paint.setColor(0xFFF4F1E8); // body
        rect.set(-16f * d, -8f * d, 14f * d, 6f * d);
        canvas.drawOval(rect, paint);
        paint.setColor(0xFFC9C2B0); // speckles
        for (int k = 0; k < 5; k++) canvas.drawCircle((-9f + k * 5f) * d, (-1f + (k % 2) * 3f) * d, 1.1f * d, paint);
        paint.setColor(0xFFF4F1E8); // head
        canvas.drawCircle(16f * d, -6f * d, 7f * d, paint);
        paint.setColor(0xFFFFB400); // eyes
        canvas.drawCircle(15f * d, -7.5f * d, 2.3f * d, paint);
        canvas.drawCircle(20f * d, -7.5f * d, 2.3f * d, paint);
        paint.setColor(0xFF1A1410);
        canvas.drawCircle(15.4f * d, -7.5f * d, 1f * d, paint);
        canvas.drawCircle(20.4f * d, -7.5f * d, 1f * d, paint);
        paint.setColor(0xFFE0A030); // beak
        path.reset();
        path.moveTo(21.5f * d, -5.5f * d);
        path.lineTo(26.5f * d, -3.2f * d);
        path.lineTo(21.5f * d, -2.5f * d);
        path.close();
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.STROKE); // feet
        paint.setStrokeWidth(1.6f * d);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xFFE0A030);
        canvas.drawLine(-2f * d, 6f * d, -3f * d, 10f * d, paint);
        canvas.drawLine(3f * d, 6f * d, 4f * d, 10f * d, paint);
        paint.setStrokeCap(Paint.Cap.BUTT);
        drawWing(canvas, flap, 0xFFEFEAD9, 255); // near wing
        canvas.restore();
        return false;
    }

    /** A wing hinged at the shoulder; {@code angle} swings it between up-forward and down-back. */
    private void drawWing(Canvas canvas, float angle, int color, int alpha) {
        float d = density;
        canvas.save();
        canvas.translate(-2f * d, -6f * d);
        canvas.rotate(angle);
        path.reset();
        path.moveTo(0f, 0f);
        path.quadTo(-6f * d, -26f * d, -22f * d, -30f * d);
        path.quadTo(-16f * d, -12f * d, -12f * d, 0f);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setAlpha(alpha);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f * d);
        paint.setColor(0xFF8A8372);
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    /** A parchment banner towed on two cords behind the owl, rippling; the text is never mirrored. */
    private void drawBanner(Canvas canvas, float ox, float oy, long now) {
        float d = density;
        float dir = owlDir;
        float frontX = ox - dir * 38f * d;
        float cy = oy + 18f * d;
        float bh = 28f * d;
        float feetX = ox, feetY = oy + 10f * d;

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f * d);
        paint.setColor(0xFF6B4423);
        float w0 = (float) Math.sin(now / 260.0 + owlPhase) * 1.5f * d;
        canvas.drawLine(feetX, feetY, frontX, cy - bh / 2 + w0, paint);
        canvas.drawLine(feetX, feetY, frontX, cy + bh / 2 + w0, paint);

        final int n = 10;
        path.reset();
        for (int i = 0; i <= n; i++) {
            float t = i / (float) n;
            float wave = (float) Math.sin(now / 260.0 - t * 5.0 + owlPhase) * 5f * d * (0.25f + t);
            float x = frontX - dir * t * bannerW;
            if (i == 0) path.moveTo(x, cy - bh / 2 + wave);
            else path.lineTo(x, cy - bh / 2 + wave);
        }
        for (int i = n; i >= 0; i--) {
            float t = i / (float) n;
            float wave = (float) Math.sin(now / 260.0 - t * 5.0 + owlPhase) * 5f * d * (0.25f + t);
            path.lineTo(frontX - dir * t * bannerW, cy + bh / 2 + wave);
        }
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Hogwarts.PARCHMENT_TOP);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f * d);
        paint.setColor(0xFF8A6A12);
        canvas.drawPath(path, paint);

        float wmid = (float) Math.sin(now / 260.0 - 2.5 + owlPhase) * 5f * d * 0.75f;
        text.setTypeface(Hogwarts.bold()); // the spell text shares this paint
        text.setTextSize(17f * d);
        text.setColor(Hogwarts.INK);
        canvas.drawText(owlText, frontX - dir * bannerW / 2f, cy + wmid + 6f * d, text);
    }

    // ------------------------------------------------------------ patronus

    private void startPatronus(int w, int h) {
        event = EV_PATRONUS;
        patDir = rnd.nextBoolean() ? 1 : -1;
        patSpeed = (68f + rnd.nextFloat() * 22f) * density;
        patBase = h * (0.52f + 0.18f * rnd.nextFloat());
        patPhase = rnd.nextFloat() * 6.28f;
        patX = patDir > 0 ? -140f * density : w + 140f * density;
    }

    private boolean stepPatronus(Canvas canvas, float dt, int w, long now) {
        patX += patDir * patSpeed * dt;
        float margin = 260f * density;
        if ((patDir > 0 && patX > w + margin) || (patDir < 0 && patX < -margin)) return true;
        float d = density, s = 2.1f * d;
        float t = now / 1000f;
        float y = patBase - (float) Math.abs(Math.sin(t * 3.2f + patPhase)) * 14f * d; // gallop arc
        // Glow and a trail of mist.
        for (int k = 0; k < 9; k++) {
            float f = 1f - k / 9f;
            float mx = patX - patDir * (50f + k * 22f) * d;
            float my = y + (float) Math.sin(now / 300.0 + k) * 8f * d;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFBFE3FF);
            paint.setAlpha((int) (70 * f * f));
            canvas.drawCircle(mx, my, (5f + 9f * f) * d, paint);
        }
        canvas.save();
        canvas.translate(patX, y);
        canvas.save();
        canvas.translate(0f, -12f * s);
        canvas.scale(92f * d, 92f * d);
        canvas.drawCircle(0f, 0f, 1f, glow);
        canvas.restore();
        canvas.scale(patDir * s, s);
        drawStag(canvas, t * 6.4f + patPhase);
        canvas.restore();
        return false;
    }

    /** A silver stag, galloping, in a 1-unit-per-pixel space facing right; ground at y = 22. */
    private void drawStag(Canvas canvas, float ph) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFEAF6FF);
        paint.setAlpha(238);
        rect.set(-22f, -10f, 14f, 6f); // body
        canvas.drawOval(rect, paint);
        path.reset(); // neck
        path.moveTo(8f, -8f);
        path.lineTo(18f, -27f);
        path.lineTo(25f, -24f);
        path.lineTo(17f, 0f);
        path.close();
        canvas.drawPath(path, paint);
        rect.set(19f, -33f, 32f, -22f); // head
        canvas.drawOval(rect, paint);
        rect.set(28f, -29f, 39f, -22f); // muzzle
        canvas.drawOval(rect, paint);
        path.reset(); // ear
        path.moveTo(21f, -31f);
        path.lineTo(17f, -39f);
        path.lineTo(26f, -33f);
        path.close();
        canvas.drawPath(path, paint);
        path.reset(); // tail
        path.moveTo(-21f, -7f);
        path.lineTo(-31f, -13f);
        path.lineTo(-23f, 0f);
        path.close();
        canvas.drawPath(path, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(1.8f); // antlers
        canvas.drawLine(24f, -31f, 20f, -46f, paint);
        canvas.drawLine(20f, -46f, 27f, -59f, paint);
        canvas.drawLine(22f, -40f, 14f, -45f, paint);
        canvas.drawLine(21f, -47f, 14f, -53f, paint);
        canvas.drawLine(28f, -31f, 32f, -46f, paint);
        canvas.drawLine(32f, -46f, 39f, -57f, paint);
        canvas.drawLine(31f, -40f, 38f, -41f, paint);

        paint.setStrokeWidth(3.2f); // legs: rear pair then front pair, a gallop apart
        float[] hips = {-18f, -12f, 8f, 13f};
        float[] off = {3.1f, 3.7f, 0f, 0.6f};
        for (int i = 0; i < 4; i++) {
            float a = ph + off[i];
            float fx = hips[i] + 12f * (float) Math.sin(a);
            float fy = 22f - Math.max(0f, (float) Math.cos(a)) * 7f;
            float kx = hips[i] + 4f * (float) Math.sin(a) + (i < 2 ? -3f : 3f);
            path.reset();
            path.moveTo(hips[i], 3f);
            path.lineTo(kx, 13f);
            path.lineTo(fx, fy);
            canvas.drawPath(path, paint);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    // ------------------------------------------------------------ spells from a tile

    /** Sparks and a spell name rising from (cx, cy) in this view's own pixel coordinates. */
    void castSpell(float cx, float cy) {
        int pick = rnd.nextInt(SPELLS.length);
        spellName = SPELLS[pick];
        spellColor = SPELL_COLORS[pick];
        spellX = cx;
        spellY = cy;
        spellAt = SystemClock.uptimeMillis();
        for (int i = 0; i < SPARKS; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            float v = (70f + rnd.nextFloat() * 230f) * density;
            px[i] = cx;
            py[i] = cy;
            pvx[i] = (float) Math.cos(a) * v;
            pvy[i] = (float) Math.sin(a) * v - 40f * density;
            pmax[i] = plife[i] = 0.5f + rnd.nextFloat() * 0.45f;
            int r = rnd.nextInt(4);
            pcol[i] = r == 0 ? 0xFFFFFFFF : r == 1 ? Hogwarts.GOLD_SOFT : spellColor;
        }
    }

    private void drawSpell(Canvas canvas, float dt, long now) {
        if (spellName == null) return;
        boolean any = false;
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < SPARKS; i++) {
            if (plife[i] <= 0f) continue;
            any = true;
            plife[i] -= dt;
            float drag = Math.max(0f, 1f - 2.2f * dt);
            pvx[i] *= drag;
            pvy[i] = pvy[i] * drag + 160f * density * dt; // a little gravity
            px[i] += pvx[i] * dt;
            py[i] += pvy[i] * dt;
            float f = Math.max(0f, plife[i] / pmax[i]);
            paint.setColor(pcol[i]);
            paint.setAlpha((int) (255 * f));
            canvas.drawCircle(px[i], py[i], (1.2f + 2.2f * f) * density, paint);
        }
        float age = (now - spellAt) / 1000f;
        if (age < 1.3f) {
            any = true;
            float a = age < 0.15f ? age / 0.15f : age > 1.0f ? Math.max(0f, (1.3f - age) / 0.3f) : 1f;
            text.setTypeface(Hogwarts.bold());
            text.setTextSize(24f * density);
            text.setColor(spellColor);
            text.setAlpha((int) (255 * a));
            text.setShadowLayer(8f * density, 0f, 0f, 0xFF000000);
            canvas.drawText(spellName + "!", spellX, spellY - 64f * density - age * 22f * density, text);
            text.setShadowLayer(0f, 0f, 0f, 0);
        }
        if (!any) spellName = null;
    }

    // ------------------------------------------------------------ golden snitch

    private void startSnitch(int w, int h, long now) {
        event = EV_SNITCH;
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

    /** @return true once it has left the screen */
    private boolean stepSnitch(float dt, int w, int h, long now) {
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
        return snitchLeaving && (sx < -40f * density || sx > w + 40f * density);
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
