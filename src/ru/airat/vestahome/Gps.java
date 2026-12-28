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
 * Скорость и место по спутникам. Обычная сборка слушает их, только пока открыт главный экран;
 * системная слушает всегда, поэтому путь считается и под другими приложениями.
 */
final class Gps implements LocationListener {
    interface Listener { void onGps(); }

    private static final long STALE = 5000, SAVE_EVERY = 30_000;

    private final Context c;
    private final SharedPreferences p;
    private final Listener listener;
    private boolean running;
    private long lastAt, savedAt;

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
        if (known) p.edit().putFloat("lat", (float) lat).putFloat("lon", (float) lon).apply();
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
