package ru.airat.vestahome;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.SystemClock;

/**
 * Скорость по GPS, путь и время текущей поездки. Обычная сборка слушает GPS, только пока открыт главный экран;
 * системная слушает всегда, поэтому поездка считается и под другими приложениями.
 */
final class Gps implements LocationListener {
    interface Listener { void onGps(); }

    private static final long STALE = 5000, NEW_TRIP = 3600_000L, SAVE_EVERY = 30_000;

    private final Context c;
    private final SharedPreferences p;
    private final Listener listener;
    private boolean running;
    private long lastAt, savedAt;
    private double meters;
    private long moving;     // мс в движении

    float speed;            // км/ч
    double lat, lon;
    boolean known;

    Gps(Context c, SharedPreferences p, Listener l) {
        this.c = c;
        this.p = p;
        this.listener = l;
        lat = p.getFloat("lat", 0);
        lon = p.getFloat("lon", 0);
        known = p.contains("lat");
        meters = p.getFloat("tripMeters", 0);
        moving = p.getLong("tripMoving", 0);
    }

    boolean allowed() {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    void start() {
        if (running || !allowed()) return;
        try {
            manager().requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0, this);
            running = true;
        } catch (RuntimeException e) {
            running = false;   // на устройстве нет GPS-провайдера
        }
    }

    void stop() {
        if (running) manager().removeUpdates(this);
        running = false;
        save();
    }

    private void save() {
        savedAt = SystemClock.elapsedRealtime();
        if (known) p.edit().putFloat("lat", (float) lat).putFloat("lon", (float) lon)
                .putFloat("tripMeters", (float) meters).putLong("tripMoving", moving).apply();
    }

    double km() { return meters / 1000; }
    long minutes() { return moving / 60_000; }

    void resetTrip() {
        meters = 0;
        moving = 0;
        save();
    }

    /** Часы реальные, а не с момента включения: магнитола между поездками спит или перезагружается. */
    private void trip(float kmh, long passed) {
        if (kmh <= 0) return;
        long wall = System.currentTimeMillis();
        if (Math.abs(wall - p.getLong("tripAt", 0)) > NEW_TRIP) resetTrip();
        if (Math.abs(wall - p.getLong("tripAt", 0)) > 10_000) p.edit().putLong("tripAt", wall).apply();
        long ms = Math.min(passed, 3000);       // тоннель и пропажу спутников не дорисовываем
        meters += kmh / 3.6 * ms / 1000;
        moving += ms;
    }

    private LocationManager manager() {
        return (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
    }

    boolean hasFix() {
        return lastAt != 0 && SystemClock.elapsedRealtime() - lastAt < STALE;
    }

    @Override public void onLocationChanged(Location l) {
        float v = l.hasSpeed() ? l.getSpeed() * 3.6f : 0;
        speed = v < 3 ? 0 : v;      // дрожание GPS на месте
        long at = SystemClock.elapsedRealtime();
        if (lastAt != 0) trip(speed, at - lastAt);
        lastAt = at;
        lat = l.getLatitude();
        lon = l.getLongitude();
        known = true;
        if (at - savedAt > SAVE_EVERY) save();
        listener.onGps();
    }

    @Override public void onStatusChanged(String s, int i, Bundle b) { }
    @Override public void onProviderEnabled(String s) { }
    @Override public void onProviderDisabled(String s) { lastAt = 0; listener.onGps(); }
}
