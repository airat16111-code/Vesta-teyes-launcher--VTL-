package ru.airat.vestahome;

import android.content.Context;
import android.graphics.PixelFormat;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/** Полоса звонка внизу экрана, пока открыто другое приложение или Навигатор на весь экран. */
final class CallBar {
    private final Context c;
    private View view;

    CallBar(Context c) { this.c = c.getApplicationContext(); }

    /** Разрешено ли рисовать поверх других приложений: системной сборке да, обычной по настройке Android. */
    boolean possible() { return Settings.canDrawOverlays(c); }

    boolean shown() { return view != null; }

    void show(View v, Ui ui) {
        if (view != null) return;
        int w = Math.min(ui.px(1240), c.getResources().getDisplayMetrics().widthPixels - ui.px(48));
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, ui.px(210),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        p.y = ui.px(24);
        p.setTitle("VestaCall");
        try {
            manager().addView(v, p);
        } catch (RuntimeException e) {
            Log.w("Vesta", "call bar", e);
            return;
        }
        view = v;
        v.setAlpha(0);
        v.setTranslationY(ui.px(60));
        v.animate().alpha(1).translationY(0).setDuration(260);
    }

    void hide() {
        if (view == null) return;
        try {
            manager().removeViewImmediate(view);
        } catch (RuntimeException e) {
            Log.w("Vesta", "call bar", e);
        }
        view = null;
    }

    private WindowManager manager() { return (WindowManager) c.getSystemService(Context.WINDOW_SERVICE); }
}
