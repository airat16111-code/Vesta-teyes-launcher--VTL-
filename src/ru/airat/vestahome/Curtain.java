package ru.airat.vestahome;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Снимок главного экрана поверх всего, вместе с картой. За ним на пару секунд открывается плеер, который
 * не умеет начинать играть из фона, и сразу уходит обратно. Окно выше строки состояния и кнопок Android,
 * которые плеер показывает на своём экране.
 */
final class Curtain {
    private FrameLayout view;
    private WindowManager wm;

    /** map: место живой карты или null; spin: где крутится загрузка. */
    boolean show(Activity a, Ui ui, Rect map, Rect spin) {
        View all = a.getWindow().getDecorView();
        if (view != null || all.getWidth() == 0) return false;
        Bitmap b = Sys.get.screen(all.getWidth(), all.getHeight(), a.getWindowManager().getDefaultDisplay().getRotation());
        if (b == null) {
            // Снять экран нельзя: рисуем свой, а карту на это время закрываем пустой карточкой.
            b = Bitmap.createBitmap(all.getWidth(), all.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas g = new Canvas(b);
            all.draw(g);
            Paint fill = new Paint();
            fill.setColor(ui.panel);
            if (map != null) g.drawRect(map, fill);
        }
        FrameLayout v = new FrameLayout(a.getApplicationContext());
        ImageView i = new ImageView(a.getApplicationContext());
        i.setImageBitmap(b);
        i.setScaleType(ImageView.ScaleType.FIT_XY);
        v.addView(i, new FrameLayout.LayoutParams(all.getWidth(), all.getHeight()));
        Loader l = new Loader(ui, null, 0, 6);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(spin.width(), spin.height());
        at.leftMargin = spin.left;
        at.topMargin = spin.top;
        v.addView(l, at);
        // Нажатия окно забирает себе, иначе они попали бы в плеер, которого не видно.
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(all.getWidth(), all.getHeight(), 0, 0,
                WindowManager.LayoutParams.TYPE_SYSTEM_ERROR,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_FULLSCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.OPAQUE);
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
