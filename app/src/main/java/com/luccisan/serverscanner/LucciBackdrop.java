package com.luccisan.serverscanner;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Animated full-screen character backdrop. The artwork is fitted to the view width
 * (never cropped or stretched) and warped with a small bitmap mesh, so hair and
 * clothes sway while the face stays still. Eye glow and embers are drawn on top.
 */
final class LucciBackdrop extends View {
    private static final int COLS = 18;
    private static final int ROWS = 32;
    // All anchor points are in artwork pixels.
    private static final float ART_W = 756f;
    private static final float ART_H = 1344f;
    private static final float[][] HUMAN_EYES = {{508f, 130f}, {625f, 191f}};
    private static final float[][] HYBRID_EYES = {{497f, 150f}, {625f, 202f}};
    // x, y, radius, sway x, sway y, phase
    private static final float[][] SWAY = {
            {190f, 230f, 150f, 7f, 3f, 0f},     // hair, left
            {690f, 420f, 110f, 6f, 3f, 1.7f},   // hair, right
            {110f, 700f, 230f, 6f, 2f, 2.6f},   // coat, left
            {700f, 830f, 190f, 5f, 2f, 4.1f},   // coat, right
            {515f, 640f, 110f, 3f, 1f, 5.0f},   // tie
    };

    private final Paint art = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fx = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint();
    private final Bitmap human;
    private final Bitmap hybrid;
    private final float[] mesh = new float[(COLS + 1) * (ROWS + 1) * 2];
    private final long started = SystemClock.uptimeMillis();
    private boolean active;
    private float hybridMix;
    private ValueAnimator transition;

    LucciBackdrop(Context context) {
        super(context);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        human = BitmapFactory.decodeResource(getResources(), R.drawable.lucci_human_bg, options);
        hybrid = BitmapFactory.decodeResource(getResources(), R.drawable.lucci_hybrid_bg, options);
        fx.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
    }

    void setActive(boolean value) {
        if (active == value) return;
        active = value;
        if (transition != null) transition.cancel();
        transition = ValueAnimator.ofFloat(hybridMix, value ? 1f : 0f);
        transition.setDuration(900L);
        transition.setInterpolator(new DecelerateInterpolator());
        transition.addUpdateListener(a -> hybridMix = (Float) a.getAnimatedValue());
        transition.start();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        float artBottom = w * ART_H / ART_W;
        float end = Math.min(artBottom, h);
        shade.setShader(new LinearGradient(0f, end * .55f, 0f, end,
                new int[]{0x00040A1C, 0x99040A1C, 0xFF040A1C},
                new float[]{0f, .65f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float t = (SystemClock.uptimeMillis() - started) / 1000f;
        float scale = w / ART_W;

        canvas.drawColor(0xFF040A1C);
        buildMesh(t, scale);
        if (hybridMix < 1f) drawArt(canvas, human, 255);
        if (hybridMix > 0f) drawArt(canvas, hybrid, Math.round(255f * hybridMix));
        canvas.drawRect(0f, w * ART_H / ART_W * .4f, w, h, shade);

        drawEyes(canvas, HUMAN_EYES, 0xFF2A35, (1f - hybridMix), t, scale, false);
        drawEyes(canvas, HYBRID_EYES, 0x39A0FF, hybridMix, t, scale, true);
        drawEmbers(canvas, t, w, Math.min(h, ART_H * scale));
        // Short royal-blue flash while the form changes.
        float flash = 4f * hybridMix * (1f - hybridMix);
        if (flash > .01f) canvas.drawColor(((int) (70f * flash) << 24) | 0x2F6BFF);

        postInvalidateOnAnimation();
    }

    private void drawArt(Canvas canvas, Bitmap bitmap, int alpha) {
        if (bitmap == null) return;
        art.setAlpha(alpha);
        canvas.drawBitmapMesh(bitmap, COLS, ROWS, mesh, 0, null, 0, art);
    }

    private void buildMesh(float t, float scale) {
        float breath = (float) Math.sin(t * 1.5f);
        int i = 0;
        for (int row = 0; row <= ROWS; row++) {
            for (int col = 0; col <= COLS; col++) {
                float x = ART_W * col / COLS;
                float y = ART_H * row / ROWS;
                float dx = 0f;
                float dy = 0f;
                for (float[] s : SWAY) {
                    float weight = falloff(x - s[0], y - s[1], s[2]);
                    float wave = t * 1.9f + s[5] + y * .012f;
                    dx += weight * s[3] * (float) Math.sin(wave);
                    dy += weight * s[4] * (float) Math.cos(wave);
                }
                dy -= breath * 4f * falloff(x - 450f, y - 700f, 380f);
                // Keep the face still and the outer border closed.
                float free = 1f - falloff(x - 545f, y - 220f, 150f);
                if (col == 0 || col == COLS) dx = 0f;
                if (row == 0 || row == ROWS) dy = 0f;
                mesh[i++] = (x + dx * free) * scale;
                mesh[i++] = (y + dy * free) * scale;
            }
        }
    }

    private static float falloff(float dx, float dy, float radius) {
        return (float) Math.exp(-(dx * dx + dy * dy) / (radius * radius));
    }

    private void drawEyes(Canvas canvas, float[][] eyes, int rgb, float strength,
                          float t, float scale, boolean flames) {
        if (strength <= .01f) return;
        float pulse = .65f + .25f * (float) Math.sin(t * 2.6f) + .10f * (float) Math.sin(t * 11f);
        for (float[] eye : eyes) {
            float x = eye[0] * scale;
            float y = eye[1] * scale;
            glow(canvas, x, y, (26f + 10f * pulse) * scale, rgb, .75f * pulse * strength);
            if (!flames) continue;
            for (int i = 0; i < 7; i++) {
                float life = (t * .9f + i / 7f) % 1f;
                float fxX = x - life * 55f * scale + (float) Math.sin(t * 7f + i) * 4f * scale;
                float fxY = y - life * 38f * scale;
                glow(canvas, fxX, fxY, (13f - 9f * life) * scale, rgb, (1f - life) * .8f * strength);
            }
        }
    }

    private void drawEmbers(Canvas canvas, float t, float w, float h) {
        int count = 16 + Math.round(14f * hybridMix);
        for (int i = 0; i < count; i++) {
            float life = (t * (.05f + (i % 5) * .012f) + i * .137f) % 1f;
            float x = ((i * 0.618f) % 1f) * w + (float) Math.sin(t + i) * w * .02f;
            float y = h * (1f - life);
            float radius = w * (.004f + (i % 3) * .002f);
            int rgb = i % 4 == 0 ? 0xC9D6EA : 0x3D8BFF;
            glow(canvas, x, y, radius * 2.4f, rgb, (float) Math.sin(life * Math.PI) * .8f);
        }
    }

    private void glow(Canvas canvas, float x, float y, float radius, int rgb, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
        if (a == 0 || radius <= 0f) return;
        fx.setShader(new RadialGradient(x, y, radius,
                (a << 24) | rgb, rgb, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, fx);
    }

    @Override protected void onDetachedFromWindow() {
        if (transition != null) transition.cancel();
        super.onDetachedFromWindow();
    }
}
