package ru.airat.vestahome;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** Тонкая дуга, которая спокойно бежит по кругу, пока что-то загружается. С подписью или без неё. */
final class Loader extends View {
    private static final int TURN = 1400, FADE = 250;

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint words = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String label;
    private final float radius, gap;    // radius 0: круг по размеру самого вида
    private boolean on;

    Loader(Ui ui, String label, float radius, float stroke) {
        super(ui.c);
        this.label = label;
        this.radius = ui.px(radius);
        gap = ui.px(78);
        for (Paint p : new Paint[]{ring, arc}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(ui.px(stroke));
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        ring.setColor(ui.faint);
        arc.setColor(ui.text);
        words.setColor(ui.dim);
        words.setTypeface(ui.regular());
        words.setTextSize(ui.px(34));
        words.setTextAlign(Paint.Align.CENTER);
        setVisibility(GONE);
    }

    void show(boolean show) {
        if (on == show) return;
        on = show;
        Ui.fade(this, show, FADE);
    }

    boolean on() { return on; }

    @Override protected void onDraw(Canvas g) {
        float x = getWidth() / 2f, y = getHeight() / 2f - (label == null ? 0 : gap / 2);
        float r = radius > 0 ? radius : Math.min(x, y) - arc.getStrokeWidth() / 2;
        float t = SystemClock.uptimeMillis() % TURN / (float) TURN;
        if (label != null) g.drawText(label, x, y + r + gap, words);
        g.drawCircle(x, y, r, ring);
        g.drawArc(x - r, y - r, x + r, y + r, t * 360 - 90, 80, false, arc);
        if (isShown()) postInvalidateOnAnimation();
    }
}
