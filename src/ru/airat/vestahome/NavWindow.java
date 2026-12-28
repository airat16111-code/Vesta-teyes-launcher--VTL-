package ru.airat.vestahome;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;

/**
 * Живой Навигатор на карточке, тем же способом, что и у штатной оболочки Teyes: прошивка держит
 * отдельное окно «картинка в картинке» и пускает в него приложение из persist.launcher.packagename,
 * если его запустил пакет com.android.launcher* с пометкой force_pip. Место окна берётся из sys.lsec.pip_rect.
 */
final class NavWindow {
    private static final String PKG = "persist.launcher.packagename", RECT = "sys.lsec.pip_rect",
            EMBEDDED = "persist.launcher.embedded_window";

    private final Context c;
    private final SharedPreferences p;
    private boolean shown;

    NavWindow(Context c, SharedPreferences p) {
        this.c = c;
        this.p = p;
    }

    boolean supported() { return Sys.get.hasPip(); }
    boolean active() { return p.getBoolean("navWindow", true) && supported(); }
    boolean visible() { return shown && Sys.get.pipVisible(); }

    void want(boolean on) {
        if (!on) hide();
        p.edit().putBoolean("navWindow", on).apply();
    }

    boolean show(Apps apps, Apps.App a, Rect r) {
        Sys s = Sys.get;
        String pkg = a.cn.getPackageName(), oldPkg = s.prop(PKG), oldRect = s.prop(RECT);
        String rect = r.left + " " + r.top + " " + r.right + " " + r.bottom;
        boolean same = pkg.equals(oldPkg) && rect.equals(oldRect);
        if (same && visible()) return true;
        if (!same) {
            // Прошивка запоминает место при создании окна, поэтому старое окно надо закрыть.
            if (!oldRect.isEmpty() && !oldPkg.isEmpty()) {
                s.pipVisible(false);
                s.forceStop(c, oldPkg);
            }
            s.prop(PKG, pkg);
            s.prop(RECT, rect);
        }
        s.prop(EMBEDDED, "false");
        s.pipVisible(true);
        shown = apps.start(intent(a).putExtra("force_pip", true));
        return shown;
    }

    void hide() {
        if (!supported()) return;
        shown = false;
        Sys.get.pipVisible(false);
    }

    /** Окно закрыла сама прошивка: Навигатор вышел или упал. */
    void died() { shown = false; }

    boolean full(Apps apps, Apps.App a) {
        shown = false;
        return apps.start(intent(a));
    }

    private static Intent intent(Apps.App a) {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.cn)
                .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }
}
