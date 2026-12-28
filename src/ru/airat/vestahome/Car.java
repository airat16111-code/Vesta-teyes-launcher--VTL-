package ru.airat.vestahome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.util.Map;
import java.util.TreeMap;

/**
 * Данные машины от службы прошивки com.syu.ms: провод подсветки (загорается с габаритами и ближним светом)
 * и напряжение сети. Остальные коды зависят от CAN-адаптера, их показывает экран «Данные машины».
 */
final class Car {
    interface Listener { void onCar(); }

    static final int LIGHTS = 4, VOLTS = 114, CAN_ID = 1000;
    private static final String PKG = "com.syu.ms", MODULE = "com.syu.ipc.IRemoteModule",
            TOOLKIT = "com.syu.ipc.IRemoteToolkit", CALLBACK = "com.syu.ipc.IModuleCallback";
    private static final int CAN_MODULE = 7;
    private static final long SETTLE = 1500, RETRY = 5000;

    private final Context c;
    private final Listener listener;
    private final Handler h = new Handler(Looper.getMainLooper());

    /** 1 свет включён, 0 выключен, -1 магнитола ещё не сообщала. */
    int lights = -1;
    private int volts = -1, nextLights = -1;

    /** Всё, что прислала шина, пока открыт экран данных. */
    final Map<Integer, String> mainData = new TreeMap<>(), canData = new TreeMap<>();

    private final Link main, can;

    Car(Context c, Listener l) {
        this.c = c;
        this.listener = l;
        main = new Link("com.syu.ms.main", -1, mainData, new int[]{LIGHTS, VOLTS});
        can = new Link("com.syu.ms.toolkit", CAN_MODULE, canData, new int[0]);
    }

    void start() { main.bind(); }

    void stop() {
        watch(false);
        main.unbind();
        h.removeCallbacksAndMessages(null);
    }

    boolean connected() { return main.module != null; }

    /** Вольты или 0, если данных нет. add: поправка в десятых, у штатной оболочки она +0,4. */
    float voltage(int add) {
        return volts < 50 || volts > 200 ? 0 : (volts + add) / 10f;
    }

    /** Подписка на все коды сразу, только для экрана данных. */
    void watch(boolean on) {
        if (on) {
            int[] all = new int[201], canAll = new int[257];
            for (int i = 0; i < all.length; i++) all[i] = i;
            for (int i = 0; i < canAll.length - 1; i++) canAll[i] = i;
            canAll[256] = CAN_ID;
            can.codes = canAll;
            can.bind();
            main.subscribe(all);
        } else {
            can.unbind();
        }
    }

    private void got(Link from, int code, int[] ints, float[] floats, String[] strs) {
        StringBuilder s = new StringBuilder();
        if (ints != null) for (int i : ints) s.append(s.length() > 0 ? "," : "").append(i);
        if (floats != null) for (float f : floats) s.append(s.length() > 0 ? "," : "").append(f);
        if (strs != null) for (String x : strs) s.append(s.length() > 0 ? "," : "").append(x);
        from.data.put(code, s.length() > 24 ? s.substring(0, 24) + "…" : s.toString());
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

    /** Одно подключение к службе. Классы com.syu.ipc есть только в прошивке, поэтому обмен идёт напрямую. */
    private final class Link extends Binder implements ServiceConnection {
        final String action;
        final int number;
        final Map<Integer, String> data;
        int[] codes;
        IBinder module;
        private boolean wanted, bound;

        Link(String action, int number, Map<Integer, String> data, int[] codes) {
            this.action = action;
            this.number = number;
            this.data = data;
            this.codes = codes;
        }

        private final Runnable retry = new Runnable() { @Override public void run() { bind(); } };

        void bind() {
            wanted = true;
            h.removeCallbacks(retry);
            if (bound) return;
            try {
                bound = c.bindService(new Intent(action).setPackage(PKG), this, Context.BIND_AUTO_CREATE);
                if (!bound) c.unbindService(this);
            } catch (RuntimeException e) {
                bound = false;
            }
            // При включении магнитолы служба может подняться позже нас.
            if (!bound && installed()) h.postDelayed(retry, RETRY);
        }

        void unbind() {
            wanted = false;
            h.removeCallbacks(retry);
            for (int code : codes) send(4, code);
            module = null;
            if (bound) c.unbindService(this);
            bound = false;
        }

        private boolean installed() {
            try {
                c.getPackageManager().getPackageInfo(PKG, 0);
                return true;
            } catch (android.content.pm.PackageManager.NameNotFoundException e) {
                return false;
            }
        }

        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            module = number < 0 ? b : pick(b);
            subscribe(codes);
        }

        @Override public void onServiceDisconnected(ComponentName n) { module = null; }

        @Override public void onBindingDied(ComponentName n) {
            module = null;
            if (bound) c.unbindService(this);
            bound = false;
            if (wanted) h.postDelayed(retry, RETRY);
        }

        private IBinder pick(IBinder toolkit) {
            Parcel in = Parcel.obtain(), out = Parcel.obtain();
            try {
                in.writeInterfaceToken(TOOLKIT);
                in.writeInt(number);
                toolkit.transact(1, in, out, 0);
                out.readException();
                return out.readStrongBinder();
            } catch (RemoteException | RuntimeException e) {
                Log.w("Vesta", action, e);
                return null;
            } finally {
                in.recycle();
                out.recycle();
            }
        }

        void subscribe(int[] list) {
            for (int code : list) send(3, code);
        }

        /** 3 подписаться на код, 4 отписаться. */
        private void send(int what, int code) {
            if (module == null) return;
            Parcel in = Parcel.obtain(), out = Parcel.obtain();
            try {
                in.writeInterfaceToken(MODULE);
                in.writeStrongBinder(this);
                in.writeInt(code);
                if (what == 3) in.writeInt(1);      // сразу прислать текущее значение
                module.transact(what, in, out, 0);
                out.readException();
            } catch (RemoteException | RuntimeException e) {
                Log.w("Vesta", action + " " + code, e);
            } finally {
                in.recycle();
                out.recycle();
            }
        }

        @Override protected boolean onTransact(int what, Parcel in, Parcel out, int flags) throws RemoteException {
            if (what == INTERFACE_TRANSACTION) {
                if (out != null) out.writeString(CALLBACK);
                return true;
            }
            if (what != 1) return super.onTransact(what, in, out, flags);
            in.enforceInterface(CALLBACK);
            final int code = in.readInt();
            final int[] ints = in.createIntArray();
            final float[] floats = in.createFloatArray();
            final String[] strs = in.createStringArray();
            if (out != null) out.writeNoException();
            final Link me = this;
            h.post(new Runnable() { @Override public void run() { got(me, code, ints, floats, strs); } });
            return true;
        }
    }
}
