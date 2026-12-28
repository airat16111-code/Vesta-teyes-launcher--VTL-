package ru.airat.vestahome;

import android.content.Context;
import android.media.session.MediaSessionManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Что магнитола передаёт при нажатии кнопок руля. Работает, только пока открыт экран «Данные машины»,
 * и только смотрит: команды идут плееру как обычно.
 */
final class WheelKeys implements Link.Sink {
    private static final int BUTTON = 2, LAST = 8, OFTEN = 8;

    private final Context c;
    private final Runnable changed;
    private final Link panel;
    private boolean on;
    private final List<String> log = new ArrayList<>();
    private final Map<String, String> values = new HashMap<>();
    private final Map<String, Integer> times = new HashMap<>();

    WheelKeys(Context c, Runnable changed) {
        this.c = c;
        this.changed = changed;
        panel = new Link(c, "syu", 0, this, new int[]{BUTTON});
    }

    void watch(boolean want) {
        if (want == on) return;
        on = want;
        log.clear();
        values.clear();
        times.clear();
        if (!Sys.get.system()) return;
        listen(want);
        if (want) {
            IBinder b = Sys.get.service("syu");
            if (b != null) panel.onServiceConnected(null, b);
        } else panel.unbind();
    }

    /** Последние нажатия, новые сверху. */
    String text() {
        if (log.isEmpty()) return "нажмите кнопку, её код появится здесь";
        StringBuilder s = new StringBuilder();
        for (String x : log) s.append(s.length() > 0 ? ",   " : "").append(x);
        return s.toString();
    }

    private void add(String s) {
        log.add(0, s);
        if (log.size() > LAST) log.remove(LAST);
        changed.run();
    }

    /** Медиакнопка, которую магнитола послала плееру. */
    void media(KeyEvent e) {
        if (!on || e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() > 0) return;
        int k = e.getKeyCode();
        add("плееру " + (k == KeyEvent.KEYCODE_MEDIA_NEXT ? "«вперёд»" : k == KeyEvent.KEYCODE_MEDIA_PREVIOUS ? "«назад»" : "код " + k));
    }

    /** Обычная кнопка, дошедшая до экрана. */
    void screen(KeyEvent e) {
        if (on && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) add("экрану код " + e.getKeyCode());
    }

    /** Кнопка могла прийти и как значение шины. Обороты и напряжение меняются постоянно, их не показываем. */
    void raw(String bus, int code, String value) {
        if (!on) return;
        String key = bus + " " + code, was = values.put(key, value);
        if (was == null || was.equals(value)) return;
        int n = times.containsKey(key) ? times.get(key) + 1 : 1;
        times.put(key, n);
        if (n <= OFTEN) add(key + "=" + value);
    }

    @Override public void got(Link from, int code, int[] ints, float[] floats, String[] strs) {
        // Второе число: 0 нажали, 1 отпустили.
        if (on && code == BUTTON && ints != null && ints.length > 0 && (ints.length < 2 || ints[1] == 0)) add("панель " + ints[0]);
    }

    /** Закрытый вызов Android: система показывает нам медиакнопку до плеера, ответ false пропускает её дальше. */
    private void listen(boolean want) {
        try {
            Class<?> type = Class.forName("android.media.session.MediaSessionManager$OnMediaKeyListener");
            Object l = !want ? null : Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, new InvocationHandler() {
                @Override public Object invoke(Object self, Method m, Object[] a) {
                    if (m.getName().equals("onMediaKey")) {
                        media((KeyEvent) a[0]);
                        return false;
                    }
                    if (m.getName().equals("equals")) return self == a[0];
                    if (m.getName().equals("hashCode")) return System.identityHashCode(self);
                    return "WheelKeys";
                }
            });
            MediaSessionManager.class.getMethod("setOnMediaKeyListener", type, Handler.class)
                    .invoke(c.getSystemService(Context.MEDIA_SESSION_SERVICE), l, new Handler(Looper.getMainLooper()));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w("Vesta", "media keys", e);
        }
    }
}
