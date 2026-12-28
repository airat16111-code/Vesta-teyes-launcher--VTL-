package ru.airat.vestahome;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.Map;
import java.util.TreeMap;

/**
 * Данные машины от службы прошивки com.syu.ms: провод подсветки (загорается с габаритами и ближним светом)
 * и напряжение сети. Остальное приходит через CAN-адаптер, если он установлен. Коды у адаптеров разные,
 * поэтому расшифрованы только два: с номером протокола 51 и WC2 с номером 352,
 * где есть отдельный профиль «LADA VESTA 23». Для остальных экран «Данные машины» показывает сырые коды.
 */
final class Car implements Link.Sink {
    interface Listener { void onCar(); }

    static final int LIGHTS = 4, VOLTS = 114, CAN_ID = 1000;
    private static final int CAN_MODULE = 7;
    private static final long SETTLE = 1500;

    private final Listener listener;
    private final Handler h = new Handler(Looper.getMainLooper());

    /** 1 свет включён, 0 выключен, -1 магнитола ещё не сообщала. */
    int lights = -1;
    private int volts = -1, nextLights = -1;

    /** Всё, что прислала шина, пока открыт экран данных. */
    final Map<Integer, String> mainData = new TreeMap<>(), canData = new TreeMap<>();

    private final Link main, can;
    WheelKeys wheel;

    Car(Context c, Listener l) {
        this.listener = l;
        main = new Link(c, "com.syu.ms.main", -1, this, new int[]{LIGHTS, VOLTS});
        can = new Link(c, "com.syu.ms.toolkit", CAN_MODULE, this, new int[]{CAN_ID});
    }

    void start() {
        main.bind();
        can.codes = new int[]{CAN_ID};
        can.bind();
    }

    void stop() {
        main.unbind();
        can.unbind();
        h.removeCallbacksAndMessages(null);
    }

    boolean connected() { return main.module != null; }

    /** Вольты или 0, если данных нет. add: поправка в десятых, у штатной оболочки она +0,4. */
    float voltage(int add) {
        return volts < 50 || volts > 200 ? 0 : (volts + add) / 10f;
    }

    /** Подписка на все коды сразу, только для экрана данных. */
    void watch(boolean on) {
        for (int i = 0; i <= 256; i++) {
            main.watch(i, on);
            can.watch(i, on);
        }
    }

    // ---------- CAN ----------

    private static final int BOX_51 = 51, WC2 = 352;
    private final Map<Integer, Integer> canInts = new TreeMap<>();
    int canId;

    private void canFound(int id) {
        if (id == canId) return;
        canId = id;
        canInts.clear();
        int box = id & 0xFFFF;
        can.codes = box == BOX_51 ? new int[]{CAN_ID, 6, 7, 8, 11, 12, 22, 45}
                : box == WC2 ? new int[]{CAN_ID, 101, 102, 103, 107} : new int[]{CAN_ID};
        for (int code : can.codes) if (code != CAN_ID) can.watch(code, true);
    }

    /** Значение кода или 0, если адаптер другой, молчит или прислал «нет данных». */
    private int can(int box, int code) {
        Integer v = (canId & 0xFFFF) == box ? canInts.get(code) : null;
        return v == null || v == 0xFFFF || v == 0xFFFFFF ? 0 : v;
    }

    /** Температура двигателя, °C. Отрицательная приходит шестнадцатью битами со знаком. */
    int engineTemp() { return (short) can(BOX_51, 45); }

    /** Топливо в баке, литры. В баке Весты 55 литров, большее значение неверно. */
    int fuel() {
        int v = can(BOX_51, 6);
        return v > 55 ? 0 : v;
    }

    int rpm() { return can(BOX_51, 12); }

    private static final long SILENT = 60_000;
    private long rpmAt;

    boolean hasEngine() { return (canId & 0xFFFF) == BOX_51 && canInts.containsKey(12); }

    /** Мотор заведён. На холостых обороты всё время чуть меняются; если они замерли, адаптер замолчал вместе с зажиганием. */
    boolean engineOn() { return rpm() > 0 && SystemClock.elapsedRealtime() - rpmAt < SILENT; }

    /** Скорость с CAN, км/ч: на стоянке 0, -1 если адаптер её не присылает. */
    int canSpeed() {
        Integer v = can.module != null && (canId & 0xFFFF) == BOX_51 ? canInts.get(11) : null;
        return v == null || v < 0 || v >= 0xFFFF ? -1 : Math.round(v / 100f);
    }
    int mileage() { return can(BOX_51, 8); }
    int faults() { return can(BOX_51, 22); }
    float canVolts() { return can(BOX_51, 7) / 100f; }

    /** Средний расход, л/100 км. */
    float consumption() { return can(WC2, 101) / 10f; }
    float averageSpeed() { return can(WC2, 102) / 10f; }
    float distance() { return can(WC2, 103) / 10f; }
    float range() { return can(WC2, 107) / 10f; }

    @Override public void got(Link from, int code, int[] ints, float[] floats, String[] strs) {
        StringBuilder s = new StringBuilder();
        if (ints != null) for (int i : ints) s.append(s.length() > 0 ? "," : "").append(i);
        if (floats != null) for (float f : floats) s.append(s.length() > 0 ? "," : "").append(f);
        if (strs != null) for (String x : strs) s.append(s.length() > 0 ? "," : "").append(x);
        String value = s.length() > 24 ? s.substring(0, 24) + "…" : s.toString();
        (from == main ? mainData : canData).put(code, value);
        if (wheel != null) wheel.raw(from == main ? "магнитола" : "CAN", code, value);
        if (from == can && ints != null && ints.length > 0) {
            if (code == CAN_ID) canFound(ints[0]); else canInts.put(code, ints[0]);
            if (code == 12) rpmAt = SystemClock.elapsedRealtime();
        }
        if (from == main && ints != null && ints.length > 0) {
            if (code == VOLTS) volts = ints[0];
            if (code == LIGHTS) {
                nextLights = ints[0] != 0 ? 1 : 0;
                h.removeCallbacks(settle);
                // Первое значение сразу, дальше с паузой, чтобы моргание фарами не дёргало экран.
                if (lights < 0) lights = nextLights; else h.postDelayed(settle, SETTLE);
            }
        }
        listener.onCar();
    }

    private final Runnable settle = new Runnable() {
        @Override public void run() {
            lights = nextLights;
            listener.onCar();
        }
    };
}
