package com.mychord.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Latar belakang liquid glass — kesan air cair yang mengalir dan bergerak.
 * Menggunakan gelombang bezier bergerak, bulatan liquid bergerak perlahan,
 * dan pantulan cahaya di permukaan air.
 * Dipaparkan apabila tema iosglass dipilih.
 */
public class GlassWaterView extends View {
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint[] blobs = new Paint[6];
    private final Paint shinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();
    private float phase = 0f;
    private ValueAnimator anim;

    public GlassWaterView(Context context) { this(context, null); }
    public GlassWaterView(Context context, AttributeSet attrs) { this(context, attrs, 0); }
    public GlassWaterView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        for (int i = 0; i < blobs.length; i++) blobs[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(16000); // perlahan untuk kesan liquid tenang
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (anim != null) { anim.cancel(); anim = null; }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;

        // === Latar asas: gradient biru lembut ===
        bgPaint.setShader(new LinearGradient(0, 0, w * 0.3f, h,
                0xFFE8F0FE, 0xFFD0DCEF, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, bgPaint);

        // === Blob liquid 1: biru besar, bergerak perlahan ===
        float bx1 = w * (0.25f + 0.2f * sin(phase, 0));
        float by1 = h * (0.2f + 0.12f * sin(phase, 0.25f));
        blobs[0].setShader(new RadialGradient(bx1, by1, w * 0.55f,
                new int[]{0x4060A0FF, 0x2060A0FF, 0x0060A0FF},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(bx1, by1, w * 0.55f, blobs[0]);

        // === Blob liquid 2: ungu lembut ===
        float bx2 = w * (0.7f + 0.15f * sin(phase, 0.4f));
        float by2 = h * (0.35f + 0.1f * sin(phase, 0.65f));
        blobs[1].setShader(new RadialGradient(bx2, by2, w * 0.45f,
                new int[]{0x30A080FF, 0x18A080FF, 0x00A080FF},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(bx2, by2, w * 0.45f, blobs[1]);

        // === Blob liquid 3: cyan bergerak dari bawah ===
        float bx3 = w * (0.4f + 0.22f * sin(phase, 0.55f));
        float by3 = h * (0.7f + 0.1f * sin(phase, 0.3f));
        blobs[2].setShader(new RadialGradient(bx3, by3, w * 0.5f,
                new int[]{0x3500C8FF, 0x1800C8FF, 0x0000C8FF},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(bx3, by3, w * 0.5f, blobs[2]);

        // === Blob liquid 4: putih lembut (highlight) ===
        float bx4 = w * (0.55f + 0.18f * sin(phase, 0.15f));
        float by4 = h * (0.15f + 0.08f * sin(phase, 0.8f));
        blobs[3].setShader(new RadialGradient(bx4, by4, w * 0.3f,
                new int[]{0x25FFFFFF, 0x10FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(bx4, by4, w * 0.3f, blobs[3]);

        // === Blob liquid 5: teal kecil bergerak cepat ===
        float bx5 = w * (0.15f + 0.3f * sin(phase * 1.3f, 0.1f));
        float by5 = h * (0.55f + 0.15f * sin(phase * 1.1f, 0.7f));
        blobs[4].setShader(new RadialGradient(bx5, by5, w * 0.25f,
                new int[]{0x2040E0D0, 0x1040E0D0, 0x0040E0D0},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(bx5, by5, w * 0.25f, blobs[4]);

        // === Blob liquid 6: merah jambu sangat lembut ===
        float bx6 = w * (0.8f + 0.12f * sin(phase, 0.9f));
        float by6 = h * (0.85f + 0.06f * sin(phase, 0.2f));
        blobs[5].setShader(new RadialGradient(bx6, by6, w * 0.35f,
                new int[]{0x18FFB0C0, 0x08FFB0C0, 0x00FFB0C0},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(bx6, by6, w * 0.35f, blobs[5]);

        // === Gelombang liquid mengalir (3 lapisan) ===
        for (int layer = 0; layer < 3; layer++) {
            float yBase = h * (0.3f + layer * 0.25f);
            float amp = h * (0.03f + layer * 0.01f);
            float speed = 1f + layer * 0.4f;
            float alpha = 0.06f - layer * 0.015f;

            wavePath.reset();
            wavePath.moveTo(0, h);
            wavePath.lineTo(0, yBase + amp * sin(phase * speed, layer * 0.3f));
            for (int x = 1; x <= w; x += 4) {
                float frac = x / (float) w;
                float y = yBase + amp * sin(phase * speed, frac + layer * 0.3f)
                        + amp * 0.5f * sin(phase * speed * 0.7f, frac * 2 + layer * 0.5f);
                wavePath.lineTo(x, y);
            }
            wavePath.lineTo(w, h);
            wavePath.close();

            wavePaint.setColor(Color.argb((int)(alpha * 255), 100, 180, 255));
            canvas.drawPath(wavePath, wavePaint);
        }

        // === Pantulan cahaya berkilau (caustics) ===
        for (int i = 0; i < 6; i++) {
            float cx = w * (0.1f + i * 0.16f) + w * 0.08f * sin(phase * 1.2f, i * 0.2f);
            float cy = h * (0.1f + i * 0.14f) + h * 0.04f * sin(phase, i * 0.15f + 0.3f);
            float r = w * (0.04f + 0.02f * sin(phase, i * 0.25f));
            float a = 0.08f + 0.06f * sin(phase, i * 0.3f + 0.5f);
            shinePaint.setShader(new RadialGradient(cx, cy, r,
                    Color.argb((int)(a * 255), 255, 255, 255), 0x00FFFFFF,
                    Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, r, shinePaint);
        }
    }

    /** sin dengan fasa offset (0..1 → 0..2π) */
    private static float sin(float phase, float offset) {
        return (float) Math.sin((phase + offset) * Math.PI * 2);
    }
}
