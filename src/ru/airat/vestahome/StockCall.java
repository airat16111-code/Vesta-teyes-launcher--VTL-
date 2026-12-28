package ru.airat.vestahome;

import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.util.Log;

/**
 * Штатная панель звонка. Её открывает служба com.syu.ms, когда начинается разговор, и у службы есть
 * предусмотренная для сторонних звонилок просьба не показывать её. Просьба действует один звонок,
 * поэтому повторяется. Снимается она там, где своих кнопок звонка у нас нет.
 */
final class StockCall {
    private static final String ACTION = "com.android.ecar.send", KEY = "ecarSendKey";

    private final Context c;
    private boolean hidden;

    StockCall(Context c) { this.c = c; }

    void hide() {
        hidden = true;
        send("BluetoothMakeCall");
    }

    void restore() {
        if (!hidden) return;
        hidden = false;
        send("HideCallUI");     // название сбивает с толку, но именно оно возвращает панель
    }

    /** Кнопка на карточке не сработала: открыть штатную панель прямо сейчас. */
    void open() {
        hidden = true;
        restore();
        try {
            if (banned()) c.startActivity(new Intent(Intent.ACTION_MAIN).setClassName("com.syu.bt", "com.syu.bt.BtAct")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            else c.startService(new Intent("com.syu.bt.pip").setPackage("com.syu.bt"));
        } catch (RuntimeException e) {
            Log.w("Vesta", "stock call", e);
        }
    }

    /** Панели запретили показ поверх окон в настройках Android: остаётся полный экран звонилки. */
    private boolean banned() {
        try {
            int uid = c.getPackageManager().getApplicationInfo("com.syu.bt", 0).uid;
            int mode = ((AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE))
                    .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, "com.syu.bt");
            return mode == AppOpsManager.MODE_IGNORED || mode == AppOpsManager.MODE_ERRORED;
        } catch (PackageManager.NameNotFoundException | RuntimeException | LinkageError e) {
            return false;
        }
    }

    private void send(String what) {
        c.sendBroadcast(new Intent(ACTION).setPackage("com.syu.ms").putExtra(KEY, what));
    }
}
