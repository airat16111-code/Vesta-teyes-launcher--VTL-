package ru.airat.vestahome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Шкала из отрезков, как у температуры и топлива на приборке: набранное белое, остальное серое, тревожное красное. */
final class Gauge extends Drawable {
    private static final int PARTS = 8;

    private final Ui ui;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float share;
    private boolean alarm;

    Gauge(Ui ui) { this.ui = ui; }

    void set(float value, float from, float to, boolean alarm) {
        float s = Math.max(0, Math.min(1, (value - from) / (to - from)));
        if (s == share && alarm == this.alarm) return;
        share = s;
        this.alarm = alarm;
        invalidateSelf();
    }

    @Override public void draw(Canvas g) {
        if (!isVisible()) return;
        Rect b = getBounds();
        float left = b.left + ui.px(22), right = b.right - ui.px(22), bottom = b.bottom - ui.px(6);
        float tall = ui.px(15), bar = ui.px(8), line = Math.max(1, ui.px(2)), w = right - left, gap = ui.px(3);
        int on = alarm ? ui.alarm : ui.text;
        p.setColor(ui.faint);
        g.drawRect(left, bottom - bar, right, bottom, p);
        p.setColor(on);
        g.drawRect(left, bottom - bar, left + w * share, bottom, p);
        p.setColor(ui.bgTop);
        for (int i = 1; i < PARTS; i++) {
            float x = left + w * i / PARTS;
            g.drawRect(x - gap / 2, bottom - bar, x + gap / 2, bottom, p);
        }
        // Высокие засечки по краям и на текущем значении.
        p.setColor(on);
        for (float x : new float[]{left, left + (w - line) * share, right - line}) g.drawRect(x, bottom - tall, x + line, bottom, p);
    }

    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
