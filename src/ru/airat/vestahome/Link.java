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

/** Одно подключение к службе. Классы com.syu.ipc есть только в прошивке, поэтому обмен идёт напрямую. */
final class Link extends Binder implements ServiceConnection {
    interface Sink { void got(Link from, int code, int[] ints, float[] floats, String[] strs); }

    private static final String PKG = "com.syu.ms", MODULE = "com.syu.ipc.IRemoteModule",
            TOOLKIT = "com.syu.ipc.IRemoteToolkit", CALLBACK = "com.syu.ipc.IModuleCallback";
    private static final long RETRY = 5000;

    private final Context c;
    private final Sink sink;
    private final Handler h = new Handler(Looper.getMainLooper());
    final String action;
    final int number;
    int[] codes;
    IBinder module;
    private boolean wanted, bound;

    /** number: номер модуля у com.syu.ms.toolkit, -1 если служба сама и есть модуль. */
    Link(Context c, String action, int number, Sink sink, int[] codes) {
        this.c = c;
        this.sink = sink;
        this.action = action;
        this.number = number;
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

    /** Временно слушать ещё один код. Постоянные коды из codes не отключаются. */
    void watch(int code, boolean on) {
        if (!on) for (int keep : codes) if (keep == code) return;
        send(on ? 3 : 4, code);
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

    /** Команда модулю. false, если служба не подключена. */
    boolean cmd(int code, String... strs) { return cmd(code, null, strs); }

    boolean cmd(int code, int[] ints, String... strs) {
        if (module == null) return false;
        Parcel in = Parcel.obtain();
        try {
            in.writeInterfaceToken(MODULE);
            in.writeInt(code);
            in.writeIntArray(ints);
            in.writeFloatArray(null);
            in.writeStringArray(strs.length == 0 ? null : strs);
            return module.transact(1, in, null, FLAG_ONEWAY);
        } catch (RemoteException | RuntimeException e) {
            Log.w("Vesta", action + " cmd " + code, e);
            return false;
        } finally {
            in.recycle();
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
        h.post(new Runnable() { @Override public void run() { sink.got(me, code, ints, floats, strs); } });
        return true;
    }
}
