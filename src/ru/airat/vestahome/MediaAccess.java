package ru.airat.vestahome;

import android.content.ComponentName;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Доступ к уведомлениям нужен для двух вещей: Android отдаёт по нему сведения о плеере,
 * а из уведомления Навигатора берётся ближайший поворот. Остальные уведомления не читаются.
 */
public class MediaAccess extends NotificationListenerService {
    static Route route;
    static Runnable onRoute;

    private static void set(Route r) {
        route = r;
        if (onRoute != null) onRoute.run();
    }

    @Override public void onListenerConnected() {
        StatusBarNotification[] all = getActiveNotifications();
        if (all != null) for (StatusBarNotification s : all) onNotificationPosted(s);
    }

    @Override public void onListenerDisconnected() {
        set(null);
        requestRebind(new ComponentName(this, MediaAccess.class));
    }

    @Override public void onNotificationPosted(StatusBarNotification s) {
        if (Route.isFrom(s)) set(Route.read(this, s.getNotification()));
    }

    @Override public void onNotificationRemoved(StatusBarNotification s) {
        if (Route.isFrom(s)) set(null);
    }
}
