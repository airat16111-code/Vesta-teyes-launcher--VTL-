package ru.airat.vestahome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * Прозрачное окно ровно над живой картой: пока Навигатор открывается, закрывает его заставку загрузкой,
 * потом слегка затемняет карту под яркость интерфейса. Нажатия проходят сквозь него в Навигатор.
 */
final class NavMask {
    private final Context c;
    private FrameLayout view;
    private Loader loader;
    private ValueAnimator anim;
    private int color, dim;
    private Rect at;

    NavMask(Context c) { this.c = c.getApplicationContext(); }

    boolean shown() { return view != null; }
    boolean covering() { return view != null && loader.on(); }

    /** alpha от 0 до 255: насколько затемнять карту; cover: сначала показать загрузку. */
    void show(Rect r, Ui ui, int alpha, boolean cover) {
        dim = Color.argb(alpha, 0, 0, 0);
        if (view != null) {
            if (cover == covering() && r.equals(at)) { if (!cover) to(dim, 300); return; }
            hide();
        }
        FrameLayout v = new FrameLayout(c);
        loader = new Loader(ui, "Загружаю карту", 44, 6);
        v.addView(loader, new FrameLayout.LayoutParams(r.width(), r.height()));
        color = cover ? ui.panel : Color.TRANSPARENT;
        v.setBackgroundColor(color);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(r.width(), r.height(), r.left, r.top,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.setTitle("VestaMask");
        try {
            manager().addView(v, p);
        } catch (RuntimeException e) {
            Log.w("Vesta", "mask", e);      // без маски карта просто останется яркой
            return;
        }
        view = v;
        at = new Rect(r);
        if (cover) loader.show(true); else to(dim, 300);
    }

    /** Карта готова: загрузка плавно тает до лёгкого затемнения. */
    void reveal() {
        if (!covering()) return;
        loader.show(false);
        to(dim, 600);
    }

    void hide() {
        if (view == null) return;
        if (anim != null) anim.cancel();
        try {
            manager().removeViewImmediate(view);
        } catch (RuntimeException e) {
            Log.w("Vesta", "mask", e);
        }
        view = null;
    }

    private void to(int target, long ms) {
        if (anim != null) anim.cancel();
        if (color == target) return;
        anim = ValueAnimator.ofArgb(color, target).setDuration(ms);
        final FrameLayout v = view;
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                color = (Integer) a.getAnimatedValue();
                v.setBackgroundColor(color);
            }
        });
        anim.start();
    }

    private WindowManager manager() { return (WindowManager) c.getSystemService(Context.WINDOW_SERVICE); }
}
