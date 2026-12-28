package ru.airat.vestahome;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Снимок главного экрана поверх всего. За ним на пару секунд открывается плеер, который не умеет начинать
 * играть из фона, и сразу уходит обратно. На месте живой карты в снимке окно, чтобы она не пропадала.
 */
final class Curtain {
    private FrameLayout view;
    private WindowManager wm;

    /** hole: место живой карты или null; spin: где крутится загрузка. */
    boolean show(Activity a, Ui ui, Rect hole, Rect spin) {
        View all = a.getWindow().getDecorView();
        if (view != null || all.getWidth() == 0) return false;
        Bitmap b = Bitmap.createBitmap(all.getWidth(), all.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(b);
        all.draw(g);
        if (hole != null) {
            Paint clear = new Paint();
            clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            g.drawRect(hole, clear);
        }
        FrameLayout v = new FrameLayout(a.getApplicationContext());
        ImageView i = new ImageView(a.getApplicationContext());
        i.setImageBitmap(b);
        v.addView(i, new FrameLayout.LayoutParams(b.getWidth(), b.getHeight()));
        Loader l = new Loader(ui, null, 0, 6);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(spin.width(), spin.height());
        at.leftMargin = spin.left;
        at.topMargin = spin.top;
        v.addView(l, at);
        // Нажатия окно забирает себе, иначе они попали бы в плеер, которого не видно.
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(b.getWidth(), b.getHeight(), 0, 0,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_FULLSCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.setTitle("VestaCurtain");
        wm = (WindowManager) a.getApplicationContext().getSystemService(Activity.WINDOW_SERVICE);
        try {
            wm.addView(v, p);
        } catch (RuntimeException e) {
            Log.w("Vesta", "curtain", e);
            return false;
        }
        view = v;
        l.show(true);
        return true;
    }

    boolean shown() { return view != null; }

    void hide() {
        if (view == null) return;
        try {
            wm.removeViewImmediate(view);
        } catch (RuntimeException e) {
            Log.w("Vesta", "curtain", e);
        }
        view = null;
    }
}
