package ru.airat.vestahome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Скошенная плитка навигации внизу левой полосы, с белой линией по верхнему краю. */
final class NavTile extends Drawable {
    private final Ui ui;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    NavTile(Ui ui) {
        this.ui = ui;
    }

    @Override public void draw(Canvas g) {
        Rect b = getBounds();
        float cut = b.height() * 0.24f;
        Path path = new Path();
        path.moveTo(b.left, b.top + cut);
        path.lineTo(b.right, b.top);
        float r = ui.px(Ui.R);      // нижние углы повторяют углы полосы
        path.lineTo(b.right, b.bottom - r);
        path.quadTo(b.right, b.bottom, b.right - r, b.bottom);
        path.lineTo(b.left + r, b.bottom);
        path.quadTo(b.left, b.bottom, b.left, b.bottom - r);
        path.close();
        boolean down = false;
        for (int s : getState()) if (s == android.R.attr.state_pressed || s == android.R.attr.state_focused) down = true;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, b.top, 0, b.bottom, down ? ui.trim : ui.faint, ui.pressed, Shader.TileMode.CLAMP));
        g.drawPath(path, p);
        p.setShader(null);
        p.setColor(ui.trim);
        p.setStrokeWidth(Math.max(1, ui.px(3)));
        g.drawLine(b.left, b.top + cut, b.right, b.top, p);
    }

    @Override public boolean isStateful() { return true; }
    @Override protected boolean onStateChange(int[] s) { invalidateSelf(); return true; }
    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
