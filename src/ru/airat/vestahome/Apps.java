package ru.airat.vestahome;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Список приложений, их значки и привязка к кнопкам. */
final class Apps {
    static final class App {
        String label;
        ComponentName cn;
        Bitmap icon;
        String id() { return cn.flattenToString(); }
    }

    static final String NAV = "slot_nav", PHONE = "slot_bt", MUSIC = "slot_music", TEYES = "slot_teyes", FAV = "fav_";

    private static final String[] NAV_HINTS = {"ru.yandex.yandexnavi", "ru.yandex.yandexmaps", "ru.dublgis.dgismobile",
            "com.google.android.apps.maps", "com.waze"};
    private static final String[] PHONE_HINTS = {"com.syu.bt", "com.android.dialer", "com.google.android.dialer"};
    private static final String[] FAV_HINTS = {"ru.yandex.yandexnavi", "ru.yandex.yandexmaps", "ru.yandex.music", "com.vkontakte.music",
            "com.zvooq.openplay", "com.spotify.music", "com.google.android.youtube", "com.vk.vkvideo", "ru.rutube.app",
            "com.syu.carlink", "com.syu.music", "com.android.chrome", "com.yandex.browser", "com.android.vending", "com.android.settings"};

    private final Context c;
    private final SharedPreferences p;
    volatile List<App> all = new ArrayList<>();

    Apps(Context c, SharedPreferences p) {
        this.c = c;
        this.p = p;
    }

    /** Вызывать не из главного потока: значки читаются с диска. */
    List<App> load(int iconPx) {
        PackageManager pm = c.getPackageManager();
        Map<String, App> old = new HashMap<>();
        for (App a : all) old.put(a.id(), a);
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<App> out = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(q, 0)) {
            if (r.activityInfo.packageName.equals(c.getPackageName())) continue;
            App a = new App();
            a.cn = new ComponentName(r.activityInfo.packageName, r.activityInfo.name);
            a.label = String.valueOf(r.loadLabel(pm)).trim();
            boolean link = carLink(a);
            if (link) a.label = "Android Auto/Car Play";
            App o = old.get(a.id());
            a.icon = o != null && o.icon.getWidth() == iconPx ? o.icon
                    : render(link ? c.getDrawable(R.drawable.ic_carlink) : icon(pm, r), iconPx);
            out.add(a);
        }
        final Collator col = Collator.getInstance(new Locale("ru"));
        Collections.sort(out, new Comparator<App>() {
            @Override public int compare(App a, App b) { return col.compare(a.label, b.label); }
        });
        return out;
    }

    /** Штатная программа связи с телефоном: в разных прошивках разный пакет, но всегда «Car Link» в названии. */
    private static boolean carLink(App a) {
        return a.cn.getPackageName().equals("com.syu.carlink")
                || a.label.toLowerCase(Locale.ROOT).replace(" ", "").startsWith("carlink");
    }

    /** У магнитолы плотность экрана 160, обычный запрос вернул бы мелкие размытые значки. */
    private static Drawable icon(PackageManager pm, ResolveInfo r) {
        try {
            int id = r.getIconResource();
            Drawable d = id == 0 ? null : pm.getResourcesForApplication(r.activityInfo.applicationInfo)
                    .getDrawableForDensity(id, android.util.DisplayMetrics.DENSITY_XXHIGH, null);
            if (d != null) return d;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            // берём обычный значок
        }
        return r.loadIcon(pm);
    }

    /**
     * Все значки приводятся к одному скруглённому квадрату и занимают его целиком. У старых приложений картинка
     * бывает с прозрачными полями: поля срезаются, а квадратная или круглая картинка растягивается до краёв.
     */
    static Bitmap render(Drawable d, int s) {
        Bitmap src = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(src);
        if (d instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable a = (AdaptiveIconDrawable) d;
            int pad = Math.round(s * 0.25f);
            for (Drawable layer : new Drawable[]{a.getBackground(), a.getForeground()}) {
                if (layer == null) continue;
                layer.setBounds(-pad, -pad, s + pad, s + pad);
                layer.draw(g);
            }
        } else {
            d.setBounds(0, 0, s, s);
            d.draw(g);
        }
        return round(fill(src), s * 0.24f);
    }

    private static final int PLATE = 0xFF3A3D40;

    private static Bitmap fill(Bitmap src) {
        int s = src.getWidth();
        int[] px = new int[s * s];
        src.getPixels(px, 0, s, 0, 0, s, s);
        int left = s, top = s, right = -1, bottom = -1, solid = 0;
        for (int i = 0; i < px.length; i++) {
            if (px[i] >>> 24 < 128) continue;
            solid++;
            left = Math.min(left, i % s);
            right = Math.max(right, i % s);
            top = Math.min(top, i / s);
            bottom = Math.max(bottom, i / s);
        }
        if (solid == 0 || solid > px.length * 0.98f) return src;
        int w = right - left + 1, h = bottom - top + 1;
        boolean plate = solid > w * h * 0.72f && w < h * 1.2f && h < w * 1.2f;     // квадрат или круг, а не отдельный рисунок
        Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(out);
        g.drawColor(plate ? rim(px, s, left, top, right, bottom) : PLATE);
        float k = (plate ? s : s * 0.7f) / (plate ? Math.min(w, h) : Math.max(w, h));
        g.translate(s / 2f, s / 2f);
        g.scale(k, k);
        g.drawBitmap(src, -(left + w / 2f), -(top + h / 2f), new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    /** Средний цвет у середины каждого края: им заполняются углы, которых у картинки нет. */
    private static int rim(int[] px, int s, int left, int top, int right, int bottom) {
        int x = (left + right) / 2, y = (top + bottom) / 2, in = Math.max(2, (right - left) / 20), r = 0, g = 0, b = 0;
        for (int at : new int[]{y * s + left + in, y * s + right - in, (top + in) * s + x, (bottom - in) * s + x}) {
            r += px[at] >> 16 & 255;
            g += px[at] >> 8 & 255;
            b += px[at] & 255;
        }
        return 0xFF000000 | r / 4 << 16 | g / 4 << 8 | b / 4;
    }

    static Bitmap round(Bitmap src, float r) {
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setShader(new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(out).drawRoundRect(new RectF(0, 0, src.getWidth(), src.getHeight()), r, r, paint);
        return out;
    }

    App byId(String id) {
        for (App a : all) if (a.id().equals(id)) return a;
        return null;
    }

    private App byPkg(String[] hints) {
        for (String h : hints) for (App a : all) if (a.cn.getPackageName().equals(h)) return a;
        return null;
    }

    /** Приложение на кнопке: выбранное вручную или подходящее из установленных. */
    App slot(String key) {
        App a = byId(p.getString(key, ""));
        if (a != null && !(key.equals(PHONE) && btPlayer(a))) return a;
        if (key.equals(NAV)) return byPkg(NAV_HINTS);
        if (key.equals(PHONE)) {
            for (String h : PHONE_HINTS) for (App x : all) if (x.cn.getPackageName().equals(h) && !btPlayer(x)) return x;
            return null;
        }
        if (key.equals(TEYES)) return byPkg(new String[]{"com.syu.settings"});
        return null;
    }

    /** В штатном Bluetooth два значка из одного пакета: звонилка BtAct и проигрыватель ActBtAvStart. */
    private static boolean btPlayer(App a) {
        return a.cn.getPackageName().equals("com.syu.bt") && a.cn.getShortClassName().contains("BtAv");
    }

    boolean isAssigned(String key) {
        return byId(p.getString(key, "")) != null;
    }

    void assign(String key, App a) {
        p.edit().putString(key, a == null ? "" : a.id()).apply();
    }

    /** При первом запуске ставим на главный экран то, что уже установлено. */
    void seedFavourites(int n) {
        if (p.getBoolean("seeded", false) || all.isEmpty()) return;
        SharedPreferences.Editor e = p.edit().putBoolean("seeded", true);
        int i = 0;
        for (String h : FAV_HINTS) {
            App a = i < n ? byPkg(new String[]{h}) : null;
            if (a != null) e.putString(FAV + i++, a.id());
        }
        e.apply();
    }

    boolean launch(App a) {
        return launch(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.cn));
    }

    boolean launch(Intent i) {
        if (onLaunch != null) onLaunch.run();
        return start(i.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
    }

    /** Вызывается перед запуском другого приложения, кроме Навигатора на карточке. */
    Runnable onLaunch;

    boolean start(Intent i) {
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
