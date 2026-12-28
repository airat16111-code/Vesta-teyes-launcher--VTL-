package ru.airat.vestahome;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Цвета салона и размеры. Все размеры заданы для экрана 2000x1140 и масштабируются под реальный. */
final class Ui {
    final Context c;
    final float k;
    final boolean night;

    final int bgTop, bgBottom, panel, panelEdge, pressed, text, dim, faint, trim, rail;

    private static Typeface light, regular, medium;

    Ui(Context c, float k, boolean night) {
        this.c = c;
        this.k = k;
        this.night = night;
        // Чёрно-графитовый пластик, серый молдинг, белая подсветка кнопок.
        bgTop = night ? 0xFF080909 : 0xFF151617;
        bgBottom = night ? 0xFF050505 : 0xFF0D0E0F;
        panel = night ? 0xFF101112 : 0xFF1D1F20;
        panelEdge = night ? 0xFF1C1D1F : 0xFF2C2E30;
        pressed = night ? 0xFF222426 : 0xFF313436;
        text = night ? 0xFFCFCFCC : 0xFFF4F4F2;
        dim = night ? 0xFF858789 : 0xFFA6A9AB;
        faint = night ? 0xFF3A3C3E : 0xFF55585B;
        rail = night ? 0xFF0C0D0D : 0xFF1A1C1D;
        trim = night ? 0xFF5C5F62 : 0xFF8F9396;
        if (regular == null) {
            light = Typeface.createFromAsset(c.getAssets(), "fonts/onest-300.ttf");
            regular = Typeface.createFromAsset(c.getAssets(), "fonts/onest-400.ttf");
            medium = Typeface.createFromAsset(c.getAssets(), "fonts/onest-500.ttf");
        }
    }

    int px(float v) {
        return Math.round(v * k);
    }

    Typeface light() { return light; }
    Typeface regular() { return regular; }
    Typeface medium() { return medium; }

    TextView text(CharSequence s, float size, int color, Typeface face) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * k);
        t.setTextColor(color);
        t.setTypeface(face);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    ImageView icon(int res, float size, int color) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setColorFilter(color);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setLayoutParams(new LinearLayout.LayoutParams(px(size), px(size)));
        return v;
    }

    GradientDrawable box(int fill, int edge, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius * k);
        if (edge != 0) d.setStroke(Math.max(1, px(1.5f)), edge);
        return d;
    }

    Drawable panelBg() {
        return box(panel, panelEdge, 22);
    }

    /** Фон кнопки: в покое base, при нажатии и фокусе светлее. */
    Drawable button(int base, int edge, float radius) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, box(pressed, edge, radius));
        s.addState(new int[]{android.R.attr.state_focused}, box(pressed, trim, radius));
        s.addState(new int[]{}, box(base, edge, radius));
        return s;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout col() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    View gap(float w, float h) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(px(w), px(h)));
        return v;
    }
}
