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
    /** Все надписи только этих размеров: единицы в верхней строке, подписи, обычный текст, заголовки и значения, расстояние до поворота. */
    static final float XS = 24, S = 28, M = 34, L = 44, XL = 104;
    /** Скругление карточек и кнопок. */
    static final float R = 10;

    final Context c;
    final float k;
    final boolean night;

    final int bgTop, bgBottom, panel, panelEdge, pressed, text, dim, faint, trim, rail, alarm;

    private static Typeface regular, medium;

    Ui(Context c, float k, boolean night) {
        this.c = c;
        this.k = k;
        this.night = night;
        // Как на приборке: чёрное поле, белые цифры и тонкие линии, красный только для тревоги.
        bgTop = night ? 0xFF030303 : 0xFF08090A;
        bgBottom = night ? 0xFF000000 : 0xFF040405;
        panel = night ? 0xFF070808 : 0xFF0E0F10;
        panelEdge = night ? 0xFF2A2C2E : 0xFF45484B;
        pressed = night ? 0xFF1B1D1F : 0xFF2A2D2F;
        text = night ? 0xFFD2D3D3 : 0xFFFFFFFF;
        dim = night ? 0xFF85888B : 0xFFA9ADB0;
        faint = night ? 0xFF303335 : 0xFF4A4E51;
        rail = night ? 0xFF050505 : 0xFF0A0B0B;
        trim = night ? 0xFF8A8D8F : 0xFFE6E8E9;
        alarm = night ? 0xFFB8302A : 0xFFE5382F;
        if (regular == null) {
            regular = Typeface.createFromAsset(c.getAssets(), "fonts/exo2-400.ttf");
            medium = Typeface.createFromAsset(c.getAssets(), "fonts/exo2-500.ttf");
        }
    }

    int px(float v) {
        return Math.round(v * k);
    }

    Typeface regular() { return regular; }
    Typeface medium() { return medium; }

    TextView text(CharSequence s, float size, int color, Typeface face) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * k);
        t.setTextColor(color);
        t.setTypeface(face);
        t.setIncludeFontPadding(false);
        t.setFontFeatureSettings("tnum");       // все цифры одной ширины, строка не дёргается при смене значения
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
        return box(panel, panelEdge, R);
    }

    /** Фон кнопки: в покое base, при нажатии и фокусе светлее. */
    Drawable button(int base, int edge, float radius) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, box(pressed, edge, radius));
        s.addState(new int[]{android.R.attr.state_focused}, box(pressed, trim, radius));
        s.addState(new int[]{}, box(base, edge, radius));
        return s;
    }

    /** Плавно показать или убрать; убранное не ловит нажатий. */
    static void fade(final View v, boolean show, long ms) {
        v.animate().cancel();
        if (!v.isAttachedToWindow()) {
            v.setVisibility(show ? View.VISIBLE : View.GONE);
        } else if (show) {
            if (v.getVisibility() != View.VISIBLE) v.setAlpha(0);
            v.setVisibility(View.VISIBLE);
            v.animate().alpha(1).setDuration(ms).withEndAction(null);
        } else if (v.getVisibility() == View.VISIBLE) {
            v.animate().alpha(0).setDuration(ms).withEndAction(new Runnable() {
                @Override public void run() { v.setVisibility(View.GONE); }
            });
        }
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
