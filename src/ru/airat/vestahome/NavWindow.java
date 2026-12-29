package ru.airat.vestahome;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

/**
 * Живой Навигатор на карточке, тем же способом, что и у штатной оболочки Teyes: прошивка держит
 * отдельное окно «картинка в картинке» и пускает в него приложение из persist.launcher.packagename,
 * если его запустил пакет com.android.launcher* с пометкой force_pip. Место окна берётся из sys.lsec.pip_rect.
 */
final class NavWindow {
    private static final String PKG = "persist.launcher.packagename", RECT = "sys.lsec.pip_rect",
            EMBEDDED = "persist.launcher.embedded_window", POLICY = "policy_control";

    /** Сколько ждать известия о закрытии Навигатора, который мы закрыли сами. */
    private static final long DEATH = 4000;

    private final Context c;
    private final SharedPreferences p;
    private boolean shown;
    private long stoppedAt = -DEATH;
    private boolean ours;       // окно прошивки создано с нашими размерами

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

    private static String text(Rect r) { return r.left + " " + r.top + " " + r.right + " " + r.bottom; }

    private void stop(String pkg) {
        stoppedAt = SystemClock.uptimeMillis();
        Sys.get.forceStop(c, pkg);
    }

    /** Окно уже стоит на этом месте, перезапускать Навигатор не придётся. */
    boolean stays(Apps.App a, Rect r) {
        return visible() && a.cn.getPackageName().equals(Sys.get.prop(PKG)) && text(r).equals(Sys.get.prop(RECT));
    }

    /** Навигатор закрылся, потому что мы его перезапускаем. */
    boolean expected() { return SystemClock.uptimeMillis() - stoppedAt < DEATH; }

    boolean show(Apps apps, Apps.App a, Rect r) {
        Sys s = Sys.get;
        String pkg = a.cn.getPackageName(), oldPkg = s.prop(PKG), oldRect = s.prop(RECT);
        String rect = text(r);
        boolean same = pkg.equals(oldPkg) && rect.equals(oldRect);
        ours = true;
        noBar(pkg);
        if (same && visible()) return true;
        // Чьё место было до нас: его вернём, когда откроется другая оболочка.
        if (!oldRect.isEmpty() && !oldRect.equals(p.getString("ownRect", ""))) p.edit().putString("stockRect", oldRect).apply();
        p.edit().putString("ownRect", rect).apply();
        if (!same) {
            // Прошивка запоминает место при создании окна, поэтому старое окно надо закрыть.
            if (!oldRect.isEmpty() && !oldPkg.isEmpty()) {
                s.pipVisible(false);
                stop(oldPkg);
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

    boolean ours() { return ours; }

    /**
     * Окно стоит выше нижнего края строки состояния, поэтому Android велит Навигатору отступить под неё, хотя её не видно.
     * Настройка policy_control отменяет отступ для одной программы. Она нужна только в окне: на весь экран всё как обычно.
     */
    private void noBar(String pkg) {
        String now = global(), mine = "immersive.status=" + pkg;
        if (now.equals(p.getString("ownPolicy", "")) && now.contains(pkg)) return;
        away();
        now = global();
        if (now.contains("immersive.")) return;        // кто-то уже настроил по-своему
        if (!now.isEmpty()) mine = now + ":" + mine;
        p.edit().putString("stockPolicy", now).putString("ownPolicy", mine).apply();
        global(mine);
    }

    /** Навигатор больше не в окне: возвращаем настройку, какой она была. */
    void away() {
        String own = p.getString("ownPolicy", "");
        if (own.isEmpty()) return;
        if (global().equals(own)) global(p.getString("stockPolicy", ""));
        p.edit().remove("ownPolicy").remove("stockPolicy").apply();
    }

    private String global() {
        String s = Settings.Global.getString(c.getContentResolver(), POLICY);
        return s == null || s.equals("null") ? "" : s;
    }

    private void global(String v) {
        try {
            Settings.Global.putString(c.getContentResolver(), POLICY, v.isEmpty() ? null : v);
        } catch (RuntimeException e) {
            Log.w("Vesta", POLICY, e);
        }
    }

    /**
     * Открывается другая оболочка. Прошивка не меняет размер уже созданного окна, поэтому Навигатор надо закрыть
     * совсем: тогда другая оболочка откроет его заново на своём месте.
     */
    void release() {
        if (!ours) return;
        ours = false;
        hide();
        away();
        Sys s = Sys.get;
        if (s.prop(RECT).equals(p.getString("ownRect", ""))) s.prop(RECT, p.getString("stockRect", ""));
        String pkg = s.prop(PKG);
        if (!pkg.isEmpty()) stop(pkg);
    }

    /** Окно закрыла сама прошивка: Навигатор вышел или упал. */
    void died() { shown = false; }

    boolean full(Apps apps, Apps.App a) {
        shown = false;
        away();
        return apps.start(intent(a));
    }

    private static Intent intent(Apps.App a) {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.cn)
                .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }
}
