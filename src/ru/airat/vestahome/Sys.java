package ru.airat.vestahome;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Process;
import android.os.UserHandle;
import android.util.Log;

import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Скрытые вызовы прошивки FYT/Teyes. Доступны только сборке с системной подписью (uid 1000),
 * в обычной сборке ничего не делают.
 */
class Sys {
    private static final String TAG = "Vesta";
    /** Какой лаунчер прошивка считает своим: ему разрешены фоновые службы, и его открывает кнопка «Домой». */
    static final String LAUNCHER = "persist.lsec.launcher";

    static Sys get = new Sys();     // в тестах подменяется

    boolean system() {
        return Process.myUid() == Process.SYSTEM_UID;
    }

    String prop(String key) {
        try {
            return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, key);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "";
        }
    }

    void prop(String key, String value) {
        try {
            Class.forName("android.os.SystemProperties").getMethod("set", String.class, String.class).invoke(null, key, value);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "setprop " + key, e);
        }
    }

    /** Методы, которые Teyes добавила в ActivityManager для окна навигатора. */
    private static Object am(String name, Class<?>[] types, Object... args) throws ReflectiveOperationException {
        Object service = ActivityManager.class.getMethod("getService").invoke(null);
        return Class.forName("android.app.IActivityManager").getMethod(name, types).invoke(service, args);
    }

    /** Служба, встроенная в саму прошивку, или null. */
    android.os.IBinder service(String name) {
        try {
            return (android.os.IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, name);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    boolean hasPip() {
        if (!system()) return false;
        try {
            Class.forName("android.app.IActivityManager").getMethod("setPinnedStackVisible", boolean.class);
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            return false;
        }
    }

    void pipVisible(boolean on) {
        try {
            am("setPinnedStackVisible", new Class<?>[]{boolean.class}, on);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "setPinnedStackVisible", e);
        }
    }

    boolean pipVisible() {
        try {
            return (Boolean) am("getPinnedStackVisible", new Class<?>[0]);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Меняет место уже открытого окна карты без перезапуска Навигатора. Заодно прошивка снова считает его плавающим
     * и не добавляет отступ под строку состояния: после полного экрана она об этом забывает.
     */
    boolean pipPlace(android.graphics.Rect r) {
        try {
            Object service = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
            Class.forName("android.app.IActivityTaskManager").getMethod("resizePinnedStack", android.graphics.Rect.class, android.graphics.Rect.class)
                    .invoke(service, r, null);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w(TAG, "resizePinnedStack", e);
            return false;
        }
    }

    void forceStop(Context c, String pkg) {
        try {
            ActivityManager.class.getMethod("forceStopPackage", String.class)
                    .invoke(c.getSystemService(Context.ACTIVITY_SERVICE), pkg);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "forceStop " + pkg, e);
        }
    }

    /** Снимок всего экрана вместе с живой картой или null. */
    android.graphics.Bitmap screen(int w, int h, int rotation) {
        try {
            return (android.graphics.Bitmap) Class.forName("android.view.SurfaceControl")
                    .getMethod("screenshot", android.graphics.Rect.class, int.class, int.class, int.class)
                    .invoke(null, new android.graphics.Rect(), w, h, rotation);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w(TAG, "screenshot", e);
            return null;
        }
    }

    /** Какой экран сейчас открыт, null: узнать нельзя. */
    ComponentName top(Context c) {
        try {
            java.util.List<ActivityManager.RunningTaskInfo> l = ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getRunningTasks(1);
            return l == null || l.isEmpty() ? null : l.get(0).topActivity;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Открыт главный экран другой оболочки. */
    boolean otherHome(Context c) {
        ComponentName top = top(c);
        if (top == null || top.getPackageName().equals(c.getPackageName())) return false;
        if (top.getPackageName().startsWith("com.android.launcher")) return true;
        for (ResolveInfo r : c.getPackageManager().queryIntentActivities(home(), PackageManager.MATCH_ALL))
            if (top.equals(new ComponentName(r.activityInfo.packageName, r.activityInfo.name))) return true;
        return false;
    }

    /** Штатная оболочка, к которой можно вернуться. */
    ComponentName stock(Context c) {
        ComponentName found = null;
        String main = prop("ro.fyt.launcher");
        for (ResolveInfo r : c.getPackageManager().queryIntentActivities(home(), PackageManager.MATCH_ALL)) {
            String pkg = r.activityInfo.packageName;
            boolean own = pkg.equals(c.getPackageName());
            if (own || (r.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0) continue;
            ComponentName cn = new ComponentName(pkg, r.activityInfo.name);
            if (pkg.equals(main)) return cn;
            if (pkg.startsWith("com.android.launcher") && found == null) found = cn;
        }
        return found;
    }

    static Intent home() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
    }

    /** Делает оболочку главным экраном и открывает её. */
    void setHome(final Activity a, final ComponentName cn) {
        prop(LAUNCHER, cn.getPackageName());
        final Runnable go = new Runnable() {
            @Override public void run() {
                a.startActivity(home().setPackage(cn.getPackageName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        };
        try {
            Object roles = a.getSystemService("role");
            Class.forName("android.app.role.RoleManager").getMethod("addRoleHolderAsUser", String.class, String.class,
                    int.class, UserHandle.class, Executor.class, Consumer.class)
                    .invoke(roles, "android.app.role.HOME", cn.getPackageName(), 0, Process.myUserHandle(), new Executor() {
                        @Override public void execute(Runnable r) { a.runOnUiThread(r); }
                    }, new Consumer<Boolean>() {
                        @Override public void accept(Boolean ok) {
                            if (!Boolean.TRUE.equals(ok)) setHomeOld(cn);
                            go.run();
                        }
                    });
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "HOME", e);
            setHomeOld(cn);
            go.run();
        }
    }

    private static void setHomeOld(ComponentName cn) {
        try {
            Object pm = Class.forName("android.app.ActivityThread").getMethod("getPackageManager").invoke(null);
            Class.forName("android.content.pm.IPackageManager").getMethod("setHomeActivity", ComponentName.class, int.class)
                    .invoke(pm, cn, Process.myUid() / 100000);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "setHomeActivity", e);
        }
    }
}
