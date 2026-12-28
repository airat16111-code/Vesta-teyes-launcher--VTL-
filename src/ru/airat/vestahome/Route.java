package ru.airat.vestahome;

import android.app.Notification;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/**
 * Подсказка маршрута из уведомления Яндекс Навигатора или Яндекс Карт.
 * Формат нигде не описан, поэтому поля ищем по именам view, а если их нет, берём обычный заголовок и текст.
 * Навигатор присылает такое уведомление, только если в нём включена «Фоновая навигация».
 */
final class Route {
    private static final int ICON = 256;

    String distance = "", maneuver = "", eta = "", left = "", time = "";
    Bitmap icon;
    boolean tint;      // одноцветная стрелка, её можно перекрасить в белый

    static boolean isFrom(StatusBarNotification s) {
        String p = s.getPackageName();
        return (p.equals("ru.yandex.yandexnavi") || p.equals("ru.yandex.yandexmaps"))
                && Notification.CATEGORY_NAVIGATION.equals(s.getNotification().category);
    }

    /** Возвращает null, если маршрута нет. Вызывать из главного потока. */
    @SuppressWarnings("deprecation")
    static Route read(Context c, Notification n) {
        RemoteViews views = n.bigContentView != null ? n.bigContentView : n.contentView;
        if (views == null) return null;     // «Навигатор запущен», без ведения
        Map<String, String> texts = new HashMap<>();
        Map<String, Drawable> icons = new HashMap<>();
        try {
            walk(views.apply(c, new FrameLayout(c)), texts, icons);
        } catch (RuntimeException e) {
            // Разметка новой версии не открылась: останутся заголовок и текст.
        }
        Route r = new Route();
        r.distance = first(texts.get("titleView"), n.extras.getCharSequence(Notification.EXTRA_TITLE));
        r.maneuver = first(texts.get("descriptionView"), n.extras.getCharSequence(Notification.EXTRA_TEXT));
        r.eta = first(texts.get("timeOfArrivalView"), null);
        r.left = first(texts.get("remainingDistanceView"), null);
        r.time = first(texts.get("remainingTimeView"), null);
        Drawable d = icons.get("primaryIconTinted");
        r.tint = d != null;
        if (d == null) d = icons.get("primaryIcon");
        if (d != null) {
            r.icon = Bitmap.createBitmap(ICON, ICON, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, ICON, ICON);
            d.draw(new Canvas(r.icon));
        }
        return r.distance.isEmpty() && r.maneuver.isEmpty() ? null : r;
    }

    private static String first(CharSequence a, CharSequence b) {
        if (a != null && a.toString().trim().length() > 0) return a.toString().trim();
        return b == null ? "" : b.toString().trim();
    }

    private static void walk(View v, Map<String, String> texts, Map<String, Drawable> icons) {
        if (v.getId() != View.NO_ID) {
            try {
                String id = v.getResources().getResourceEntryName(v.getId());
                if (v instanceof TextView && !texts.containsKey(id)) texts.put(id, ((TextView) v).getText().toString());
                if (v instanceof ImageView && ((ImageView) v).getDrawable() != null) icons.put(id, ((ImageView) v).getDrawable());
            } catch (Resources.NotFoundException e) {
                // view без имени нам не нужен
            }
        }
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) walk(((ViewGroup) v).getChildAt(i), texts, icons);
    }
}
