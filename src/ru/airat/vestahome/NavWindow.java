package ru.airat.vestahome;

import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/**
 * Живой Навигатор поверх карточки: обычное приложение в свободном окне точно по её границам.
 * Встроить чужое приложение внутрь своего экрана может только системная оболочка, поэтому окно.
 */
final class NavWindow {
    private static final String MODE = "android.activity.windowingMode";   // ключ ActivityOptions
    private static final int FULLSCREEN = 1, FREEFORM = 5;
    private static final long FAIL_WINDOW = 8_000;

    private final Context c;
    private final SharedPreferences p;
    private long askedAt;

    NavWindow(Context c, SharedPreferences p) {
        this.c = c;
        this.p = p;
    }

    /** Разрешены ли на прошивке свободные окна. */
    boolean supported() {
        return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
                || Settings.Global.getInt(c.getContentResolver(), "enable_freeform_support", 0) != 0;
    }

    /** Окна уже включены, но Android подхватит их только после перезагрузки. */
    boolean needsReboot() {
        return supported() && p.getInt("freeformBoot", -1) == boots();
    }

    private int boots() {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

    /** Порт отладки по сети. Обычно 5555, но прошивка может назначить свой. */
    private static int port() {
        for (String name : new String[]{"service.adb.tcp.port", "persist.adb.tcp.port"}) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(
                    Runtime.getRuntime().exec(new String[]{"getprop", name}).getInputStream()))) {
                int v = Integer.parseInt(String.valueOf(r.readLine()).trim());
                if (v > 0) return v;
            } catch (IOException | NumberFormatException e) {
                // свойства нет, пробуем дальше
            }
        }
        return 5555;
    }

    /** Включает свободные окна через отладку самой магнитолы. Не из главного потока. */
    void enable() throws IOException, GeneralSecurityException {
        enable(port());
    }

    void enable(int port) throws IOException, GeneralSecurityException {
        try (Adb adb = new Adb(port, key(), 60_000)) {
            adb.shell("settings put global enable_freeform_support 1");
            adb.shell("settings put global force_resizable_activities 1");
            String now = adb.shell("settings get global enable_freeform_support");
            if (!now.equals("1")) throw new IOException(now.isEmpty() ? "нет ответа" : now);
        }
        p.edit().putInt("freeformBoot", boots()).putBoolean("navWindow", true)
                .putBoolean("navWindowFailed", false).apply();
    }

    void reboot() throws IOException, GeneralSecurityException {
        try (Adb adb = new Adb(port(), key(), 60_000)) {
            adb.shell("reboot");
        }
    }

    /** Ключ храним, чтобы магнитола спрашивала разрешение только один раз. */
    private RSAPrivateKey key() throws GeneralSecurityException {
        String saved = p.getString("adbKey", null);
        if (saved != null) return (RSAPrivateKey) KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(saved)));
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        PrivateKey k = g.generateKeyPair().getPrivate();
        p.edit().putString("adbKey", Base64.getEncoder().encodeToString(k.getEncoded())).apply();
        return (RSAPrivateKey) k;
    }

    boolean failed() { return p.getBoolean("navWindowFailed", false); }
    boolean wanted() { return p.getBoolean("navWindow", true); }
    boolean active() { return wanted() && supported() && !needsReboot() && !failed(); }

    void want(boolean on) {
        p.edit().putBoolean("navWindow", on).putBoolean("navWindowFailed", false).apply();
    }

    boolean show(Apps apps, Apps.App a, Rect r) {
        ActivityOptions o = ActivityOptions.makeBasic();
        o.setLaunchBounds(r);
        Bundle b = o.toBundle();
        b.putInt(MODE, FREEFORM);
        askedAt = SystemClock.elapsedRealtime();
        return apps.launch(intent(a), b);
    }

    boolean full(Apps apps, Apps.App a) {
        askedAt = 0;
        Bundle b = ActivityOptions.makeBasic().toBundle();
        b.putInt(MODE, FULLSCREEN);
        return apps.launch(intent(a), b);
    }

    private static Intent intent(Apps.App a) {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.cn);
    }

    /** Пользователь сам открыл что-то ещё: наш экран закроется не из-за окна. */
    void userLeft() {
        askedAt = 0;
    }

    /**
     * Главный экран закрылся сразу после запроса окна: прошивка открыла Навигатор целиком.
     * Запоминаем это, иначе кнопка «Домой» каждый раз выбрасывала бы в Навигатор.
     */
    boolean hiddenByWindow() {
        if (askedAt == 0) return false;
        boolean quick = SystemClock.elapsedRealtime() - askedAt < FAIL_WINDOW;
        askedAt = 0;
        // Окно хоть раз удержалось, значит прошивка их умеет и экран закрыл сам пользователь.
        if (!quick) p.edit().putBoolean("navWindowWorks", true).apply();
        boolean bad = quick && !p.getBoolean("navWindowWorks", false);
        if (bad) p.edit().putBoolean("navWindowFailed", true).apply();
        return bad;
    }
}
