package ru.airat.vestahome;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Путь и время поездки. Время идёт, пока заведён мотор: это видно по оборотам с CAN. Путь складывается из скорости,
 * по спутникам или с CAN, и сверяется с пробегом машины. Без CAN-адаптера остаются одни спутники,
 * тогда время считается только в движении.
 */
final class Trip implements Runnable {
    private static final long STEP = 1000, LONGEST = 3000, NEW_TRIP = 3600_000L, SAVE_EVERY = 30_000;

    private final SharedPreferences p;
    private final Car car;
    private final Gps gps;
    private final Handler h = new Handler(Looper.getMainLooper());
    private long last, savedAt;
    private double meters;
    private long ms;
    private int odometer;       // пробег машины в начале поездки, 0 если ещё не известен

    Trip(SharedPreferences p, Car car, Gps gps) {
        this.p = p;
        this.car = car;
        this.gps = gps;
        meters = p.getFloat("tripMeters", 0);
        ms = p.getLong("tripMoving", 0);
        odometer = p.getInt("tripOdometer", 0);
    }

    void start() {
        last = SystemClock.elapsedRealtime();
        h.removeCallbacks(this);
        h.postDelayed(this, STEP);
    }

    void stop() {
        h.removeCallbacks(this);
        save();
    }

    double km() { return meters / 1000; }
    long minutes() { return ms / 60_000; }

    /** Есть ли чем считать поездку. */
    boolean known() { return ms > 0 || meters > 0 || car.hasEngine() || gps.hasFix(); }

    void reset() {
        meters = 0;
        ms = 0;
        odometer = car.mileage();
        save();
    }

    private float speed() { return gps.hasFix() ? gps.speed : Math.max(0, car.canSpeed()); }

    @Override public void run() {
        h.postDelayed(this, STEP);
        long at = SystemClock.elapsedRealtime(), passed = Math.min(at - last, LONGEST);     // сон магнитолы не считаем
        last = at;
        float v = speed();
        if (!car.engineOn() && v <= 0) return;
        // Часы реальные, а не с момента включения: магнитола между поездками спит или перезагружается.
        long wall = System.currentTimeMillis(), was = p.getLong("tripAt", 0);
        if (Math.abs(wall - was) > NEW_TRIP) reset();
        if (Math.abs(wall - was) > 10_000) p.edit().putLong("tripAt", wall).apply();
        ms += passed;
        meters += v / 3.6 * passed / 1000;
        check(car.mileage());
        if (at - savedAt > SAVE_EVERY) save();
    }

    /** Пробег приходит целыми километрами, поэтому расхождение меньше километра нормально. */
    private void check(int now) {
        if (now <= 0) return;
        int gone = now - odometer;
        if (odometer <= 0 || gone < 0 || gone > 3000) {
            odometer = now - (int) Math.round(km());
            return;
        }
        meters = Math.max((gone - 1) * 1000.0, Math.min((gone + 1) * 1000.0, meters));
    }

    private void save() {
        savedAt = SystemClock.elapsedRealtime();
        p.edit().putFloat("tripMeters", (float) meters).putLong("tripMoving", ms).putInt("tripOdometer", odometer).apply();
    }
}
