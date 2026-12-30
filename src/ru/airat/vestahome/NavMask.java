package ru.airat.vestahome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.util.Log;
import android.view.Display;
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

    NavMask(Context c) {
        this.c = c.getApplicationContext();
        hole.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC));
    }

    /**
     * Пока карта закрыта загрузкой, маска в отдельных точках чуть прозрачна: ровно настолько, что белое под ней
     * выглядит как сама маска, а тёмное ещё темнее. Глазу точки не видны, а на снимке экрана по ним понятно,
     * что под маской: заставка Навигатора или уже карта.
     */
    private static final int COLS = 20, ROWS = 12;
    private int light;      // как на снимке выглядит белое под такой точкой
    private final Paint hole = new Paint();

    private static int spotX(int w, int i) { return w * (2 * (i % COLS) + 1) / (2 * COLS); }
    private static int spotY(int h, int i) { return h * (2 * (i / COLS) + 1) / (2 * ROWS); }

    /** 1 под маской карта, 0 ещё заставка или пустое окно, -1 снять экран нельзя. */
    int look() {
        if (!covering()) return -1;
        Display d = manager().getDefaultDisplay();
        Point size = new Point();
        d.getRealSize(size);
        Bitmap b = Sys.get.screen(size.x, size.y, d.getRotation());
        if (b == null) return -1;
        if (b.getConfig() != Bitmap.Config.ARGB_8888) b = b.copy(Bitmap.Config.ARGB_8888, false);
        if (b == null || b.getWidth() < at.right || b.getHeight() < at.bottom) return -1;
        int[] c = new int[COLS * ROWS];
        for (int i = 0; i < c.length; i++) c[i] = b.getPixel(at.left + spotX(at.width(), i), at.top + spotY(at.height(), i));
        return drawn(c, light) ? 1 : 0;
    }

    /** Заставка больше чем наполовину белая или почти вся одного цвета, на карте цветов много. */
    static boolean drawn(int[] c, int light) {
        int white = 0, most = 0;
        for (int a : c) {
            if (Math.min(Color.red(a), Math.min(Color.green(a), Color.blue(a))) >= light) white++;
            int same = 0;
            for (int b : c) if (a == b) same++;
            most = Math.max(most, same);
        }
        return white * 2 < c.length && most < c.length * 0.85f;
    }

    boolean shown() { return view != null; }
    boolean covering() { return view != null && loader.on(); }

    /** alpha от 0 до 255: насколько затемнять карту; cover: сначала показать загрузку. */
    void show(Rect r, Ui ui, int alpha, boolean cover) {
        dim = Color.argb(alpha, 0, 0, 0);
        if (view != null) {
            if (cover == covering() && r.equals(at)) { if (!cover) to(dim, 300); return; }
            hide();
        }
        FrameLayout v = new FrameLayout(c) {
            @Override protected void dispatchDraw(Canvas g) {
                super.dispatchDraw(g);
                if (covering()) for (int i = 0; i < COLS * ROWS; i++) {
                    int x = spotX(getWidth(), i), y = spotY(getHeight(), i);
                    g.drawRect(x, y, x + 1, y + 1, hole);
                }
            }
        };
        loader = new Loader(ui, "Загружаю карту", 44, 6);
        v.addView(loader, new FrameLayout.LayoutParams(r.width(), r.height()));
        light = Math.min(Color.red(ui.panel), Math.min(Color.green(ui.panel), Color.blue(ui.panel)));
        hole.setColor(Color.argb(255 - light, 0, 0, 0));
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
