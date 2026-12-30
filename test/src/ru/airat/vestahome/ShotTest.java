package ru.airat.vestahome;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.location.*;
import android.media.*;
import android.media.session.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "ru-w2000dp-h1200dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class ShotTest {
    static final String OUT = System.getProperty("out");
    Application app;
    ActivityController<HomeActivity> ctl;
    HomeActivity act;

    @Before public void before() {
        MediaAccess.route = null;
        app = RuntimeEnvironment.getApplication();
        SystemClock.setCurrentTimeMillis(java.sql.Timestamp.valueOf("2026-06-13 14:26:00").getTime());
    }

    void install(String pkg, String label, int bg, String glyph) {
        ShadowPackageManager pm = shadowOf(app.getPackageManager());
        ActivityInfo ai = new ActivityInfo();
        ai.packageName = pkg; ai.name = pkg + ".Main"; ai.nonLocalizedLabel = label;
        ai.applicationInfo = new ApplicationInfo(); ai.applicationInfo.packageName = pkg; ai.applicationInfo.flags = ApplicationInfo.FLAG_INSTALLED;
        PackageInfo pi = new PackageInfo(); pi.packageName = pkg; pi.applicationInfo = ai.applicationInfo; pi.activities = new ActivityInfo[]{ai};

        ComponentName cn = new ComponentName(pkg, ai.name);
        pm.addActivityIfNotPresent(cn); pm.addOrUpdateActivity(ai);
        IntentFilter f = new IntentFilter(Intent.ACTION_MAIN); f.addCategory(Intent.CATEGORY_LAUNCHER);
        try { pm.addIntentFilterForActivity(cn, f); } catch (Exception e) { throw new RuntimeException(e); }
        Bitmap b = Bitmap.createBitmap(216, 216, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(b); Paint p = new Paint(1);
        p.setColor(bg == 0xFFFFFFFF ? 0xFFE03020 : 0xFFFFFFFF); p.setTextSize(80); p.setTextAlign(Paint.Align.CENTER); p.setFakeBoldText(true);
        g.drawText(glyph, 108, 136, p);
        ai.icon = ai.applicationInfo.icon = 0x7f990001;
        pm.addDrawableResolution(pkg, ai.icon, new AdaptiveIconDrawable(new ColorDrawable(bg), new BitmapDrawable(app.getResources(), b)));
    }

    void installAll() {
        Object[][] a = {{"ru.yandex.yandexnavi","Навигатор",0xFFFFCC00,"Н"},{"ru.yandex.music","Яндекс Музыка",0xFFFFFFFF,"М"},{"com.google.android.youtube","YouTube",0xFFFF0000,"Y"},
            {"com.syu.carlink","CarLink",0xFF1070FF,"C"},{"com.android.chrome","Chrome",0xFFFFFFFF,"G"},{"com.android.settings","Настройки",0xFF607080,"S"},{"com.syu.bt","Bluetooth",0xFF2060F0,"B"},
            {"com.syu.settings","Настройки магнитолы",0xFF405060,"T"},{"com.syu.music","Музыка",0xFF9030E0,"M"},{"com.a.files","Файлы",0xFFFFA000,"Ф"},{"com.a.eq","Эквалайзер",0xFF00A0A0,"Э"},{"com.a.radio","Радио",0xFF20B060,"Р"},{"com.a.tele","Telegram",0xFF30A0E0,"T"},{"com.a.video","Видео",0xFF404040,"В"},{"com.a.weather","Погода",0xFF3080D0,"П"},{"com.a.cam","Камера кругового обзора",0xFF303030,"К"},{"com.a.lazy","LazyMedia Deluxe",0xFF20A040,"L"}};
        for (Object[] x : a) install((String) x[0], (String) x[1], (Integer) x[2], (String) x[3]);
    }

    void music() {
        app.getSharedPreferences("home", 0).edit().putString("slot_music", "ru.yandex.music/ru.yandex.music.Main").commit();
        Settings.Secure.putString(app.getContentResolver(), "enabled_notification_listeners", new ComponentName(app, MediaAccess.class).flattenToString());
        MediaSession s = new MediaSession(app, "x");
        android.media.session.MediaController m = s.getController();
        shadowOf(m).setPackageName("ru.yandex.music");
        Bitmap art = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(art); Paint p = new Paint(1);
        p.setShader(new LinearGradient(0, 0, 600, 600, 0xFFE0502A, 0xFF1A2A66, Shader.TileMode.CLAMP)); g.drawPaint(p); p.setShader(null);
        p.setColor(0xFFF0C060); g.drawCircle(380, 230, 110, p); p.setColor(0xFF10183A); g.drawRect(0, 430, 600, 600, p);
        shadowOf(m).setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Дальняя дорога").putString(MediaMetadata.METADATA_KEY_ARTIST, "Название исполнителя")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 234000).putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art).build());
        shadowOf(m).setPlaybackState(new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 97000, 1, SystemClock.elapsedRealtime()).build());
        shadowOf((MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE)).addController(m);
    }

    void open() {
        ctl = Robolectric.buildActivity(HomeActivity.class).setup();
        act = ctl.get();
        settle();
    }

    void settle() {
        for (int i = 0; i < 4; i++) {
            try { Thread.sleep(150); } catch (InterruptedException e) { }
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20));
        }
    }

    void fix(float kmh) {
        LocationManager lm = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
        Location l = new Location("gps"); l.setLatitude(55.75); l.setLongitude(37.62); l.setSpeed(kmh / 3.6f); l.setBearing(48); l.setAltitude(124); l.setAccuracy(5);
        l.setTime(System.currentTimeMillis()); l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        shadowOf(lm).simulateLocation(l);
        shadowOf(Looper.getMainLooper()).idle();
    }

    void shot(String n) throws Exception {
        View v = act.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(OUT + "/" + n + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    static View find(View v, Class<?> c) {
        if (c.isInstance(v)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View r = find(((ViewGroup) v).getChildAt(i), c); if (r != null) return r; }
        return null;
    }
    static TextView label(View v, String s) {
        if (v instanceof TextView && s.contentEquals(((TextView) v).getText())) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView r = label(((ViewGroup) v).getChildAt(i), s); if (r != null) return r; }
        return null;
    }
    static View byText(View v, String s) {
        if (v instanceof TextView && s.contentEquals(((TextView) v).getText())) return v;
        if (s.contentEquals(String.valueOf(v.getContentDescription()))) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View r = byText(((ViewGroup) v).getChildAt(i), s); if (r != null) return r; }
        return null;
    }
    String val(String s) { return ((TextView) find(q(s), TextView.class)).getText().toString(); }
    View q(String s) { View v = byText(act.getWindow().getDecorView(), s); assertNotNull("нет на экране: " + s, v); return v; }
    void tap(String s) { View v = q(s); while (!v.isClickable()) v = (View) v.getParent(); v.performClick(); settle(); }
    void hold(String s) { View v = q(s); while (!v.isLongClickable()) v = (View) v.getParent(); v.performLongClick(); settle(); }
    String launched() { Intent i = shadowOf(act).getNextStartedActivity(); if (i == null) i = shadowOf(app).getNextStartedActivity(); return i == null ? null : i.getComponent() == null ? i.getAction() : i.getComponent().getPackageName(); }

    @Test public void full() throws Exception {
        installAll(); music(); bus().now.put(4, 0);
        app.getSharedPreferences("home", 0).edit().putFloat("lat", 55.75f).putFloat("lon", 37.62f).putFloat("tripMeters", 12400).putLong("tripMoving", 36 * 60000L).putLong("tripAt", System.currentTimeMillis()).commit();
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        open(); fix(84);
        phone(); fix(84); shot("1-home-day"); bt.cmds.clear();
        assertTrue((act.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_FULLSCREEN) != 0);
        assertTrue((act.getWindow().getDecorView().getSystemUiVisibility() & View.SYSTEM_UI_FLAG_FULLSCREEN) != 0);
        assertNull(byText(act.getWindow().getDecorView(), "Радио"));
        tap("Навигация"); assertEquals("ru.yandex.yandexnavi", launched());
        tap("Bluetooth-телефон"); assertEquals("com.syu.bt", launched()); tap("Телефон"); assertEquals("com.syu.bt", launched());
        assertNull(byText(act.getWindow().getDecorView(), "Голосовой помощник"));
        tap("YouTube"); assertEquals("com.google.android.youtube", launched());
        tap("Приложения"); shot("2-apps"); q("Радио"); { TextView n = label(act.getWindow().getDecorView(), "Android Auto/Car Play"); assertEquals("название целиком", 0, n.getLayout().getEllipsisCount(0)); assertEquals(1, n.getLineCount()); }
        tap("Закрыть"); assertNull(byText(act.getWindow().getDecorView(), "Радио"));
        tap("Приложения"); act.onBackPressed(); assertNull(byText(act.getWindow().getDecorView(), "Радио"));
        hold("YouTube"); tap("Убрать с главного экрана"); assertNull(byText(act.getWindow().getDecorView(), "YouTube"));
        View plus = q("Добавить приложение"); assertNotNull(plus); tap("Добавить приложение");
        GridView g = (GridView) find(act.getWindow().getDecorView(), GridView.class);
        g.performItemClick(g.getChildAt(0), 0, 0); settle();
        assertNull(byText(act.getWindow().getDecorView(), "Добавить приложение"));
        act.findViewById(android.R.id.content); app.getSharedPreferences("home", 0).edit().putString("night", "on").commit();
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2)); settle(); fix(84);
        shot("3-home-night");
        app.getSharedPreferences("home", 0).edit().putString("night", "off").commit();
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2)); settle();
        { View card = q("Карточка навигатора"); int[] c = new int[2]; card.getLocationOnScreen(c); int w = card.getWidth(), hh = card.getHeight(); assertNull(byText(card, "Открыть"));
            for (int[] at : new int[][]{{w / 2, hh / 3}, {20, hh / 2}, {w - 10, 10}, {w / 2, hh - 5}, {w / 2, hh + 8}, {w / 2, -8}, {w + 8, hh / 2}, {-8, 300}}) { poke(c[0] + at[0], c[1] + at[1], 0); assertNull("область карты ничего не открывает", launched()); }
            assertFalse(card.isLongClickable()); }
        tap("Навигация"); assertEquals("ru.yandex.yandexnavi", launched());
        assertNull(byText(act.getWindow().getDecorView(), "CarLink")); tap("Android Auto/Car Play"); assertEquals("com.syu.carlink", launched());
        tap("Настройки"); shot("4-settings-plain"); tap("Настройки Teyes"); assertEquals("com.syu.settings", launched());
        tap("Главный экран по умолчанию"); assertEquals(Settings.ACTION_HOME_SETTINGS, launched());
    }

    @Test public void firstRun() throws Exception {
        open(); shot("5-first-run");
        q("Плеер не выбран");
        tap("Навигация"); q("Кнопка «Навигация»: выберите приложение");
    }

    @Test @Config(qualifiers = "ru-w1000dp-h1200dp-port-mdpi") public void half() throws Exception { installAll(); music(); open(); shot("6-half"); }
    @Test @Config(qualifiers = "ru-w853dp-h480dp-land-hdpi") public void hd() throws Exception { installAll(); music(); open(); shot("7-1280x720"); }

    static android.app.Notification routeNote(Context c, String dist, String text) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.test_route);
        v.setTextViewText(R.id.titleView, dist); v.setTextViewText(R.id.descriptionView, text);
        v.setTextViewText(R.id.remainingDistanceView, "12,4 км"); v.setTextViewText(R.id.timeOfArrivalView, "15:02"); v.setTextViewText(R.id.remainingTimeView, "36 мин");
        v.setImageViewResource(R.id.primaryIconTinted, R.drawable.test_turn);
        return new android.app.Notification.Builder(c, "nav").setSmallIcon(R.drawable.ic_nav).setCategory("navigation").setContentTitle("заголовок").setContentText("текст").setCustomBigContentView(v).build();
    }
    void post(android.app.Notification n) {
        Robolectric.setupService(MediaAccess.class).onNotificationPosted(new android.service.notification.StatusBarNotification("ru.yandex.yandexnavi", "ru.yandex.yandexnavi", 2, null, 1, 1, 0, n, android.os.Process.myUserHandle(), 0));
        settle();
    }

    @Test public void route() throws Exception {
        installAll(); music(); shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION); open(); fix(54);
        q("Включите в нём «Фоновую навигацию», и повороты появятся здесь"); shot("9-nav-idle");
        post(routeNote(app, "350 м", "Поверните направо")); fix(54);
        assertEquals("350 м", MediaAccess.route.distance); assertEquals("15:02", MediaAccess.route.eta); assertTrue(MediaAccess.route.tint);
        q("Поверните направо"); shot("10-nav-route");
        // Маршрут закончился: уведомление без разметки.
        post(new android.app.Notification.Builder(app, "nav").setCategory("navigation").setContentTitle("Навигатор запущен").build());
        assertNull(MediaAccess.route); q("Включите в нём «Фоновую навигацию», и повороты появятся здесь");
    }

    /** Прошивка Teyes: свойства, окно навигатора и смена главного экрана. */
    static class FakeSys extends Sys {
        final java.util.Map<String, String> props = new java.util.HashMap<>(); final java.util.List<String> log = new java.util.ArrayList<>(); boolean vis, broken; ComponentName home, top; @Override ComponentName top(Context c) { return top; } Bitmap screen; @Override Bitmap screen(int w, int h, int r) { return screen; }
        @Override boolean system() { return true; }
        @Override String prop(String k) { return props.getOrDefault(k, ""); }
        @Override void prop(String k, String v) { props.put(k, v); }
        IBinder syu; @Override IBinder service(String n) { return n.equals("syu") ? syu : null; }
        @Override boolean hasPip() { return true; }
        @Override void pipVisible(boolean on) { vis = on && !broken; }
        @Override boolean pipVisible() { return vis; }
        final java.util.List<String> moved = new java.util.ArrayList<>(); boolean stiff; @Override boolean pipPlace(android.graphics.Rect r) { moved.add(r.flattenToString()); return !stiff; }
        @Override void forceStop(Context c, String p) { log.add("stop " + p); }
        @Override ComponentName stock(Context c) { return new ComponentName("com.android.launcher8", "x"); }
        @Override void setHome(android.app.Activity a, ComponentName cn) { home = cn; }
    }
    @After public void after() { Sys.get = new Sys(); }

    /** Служба com.syu.ms: отвечает так же, как заглушки из framework.jar прошивки. */
    static class FakeMs extends Binder {
        final java.util.Map<Integer, IBinder> cb = new java.util.TreeMap<>(); final java.util.Map<Integer, Integer> now = new java.util.HashMap<>(); java.util.Map<Integer, IBinder> modules; final java.util.List<String> cmds = new java.util.ArrayList<>();
        @Override protected boolean onTransact(int w, Parcel in, Parcel out, int fl) throws RemoteException {
            if (modules != null) { in.enforceInterface("com.syu.ipc.IRemoteToolkit"); int n = in.readInt(); if (w != 1 || !modules.containsKey(n)) throw new RemoteException(); out.writeNoException(); out.writeStrongBinder(modules.get(n)); return true; }
            in.enforceInterface("com.syu.ipc.IRemoteModule"); if (w == 1) { int c = in.readInt(); int[] n = in.createIntArray(); in.createFloatArray(); String[] a = in.createStringArray(); cmds.add(c + (n == null ? "" : " [" + n[0] + "]") + (a == null ? "" : " " + a[0])); return true; } IBinder b = in.readStrongBinder(); int code = in.readInt();
            if (w == 3) { assertEquals(1, in.readInt()); cb.put(code, b); if (now.containsKey(code)) push(code, now.get(code)); } else if (w == 4) cb.remove(code); else throw new RemoteException();
            out.writeNoException(); return true;
        }
        void push(int code, int v) { now.put(code, v); push(code, new int[]{v}); }
        void push(int code, int[] v, String... strs) { IBinder b = cb.get(code); if (b == null) return; Parcel in = Parcel.obtain(), out = Parcel.obtain();
            in.writeInterfaceToken("com.syu.ipc.IModuleCallback"); in.writeInt(code); in.writeIntArray(v); in.writeFloatArray(null); in.writeStringArray(strs.length == 0 ? null : strs);
            try { b.transact(1, in, out, 0); out.readException(); } catch (RemoteException e) { throw new RuntimeException(e); } }
    }
    void touch(int a, float x, float y) { MotionEvent e = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), a, x, y, 0); act.getWindow().getDecorView().dispatchTouchEvent(e); e.recycle(); }
    void poke(float x, float y, float slip) { touch(MotionEvent.ACTION_DOWN, x, y); touch(MotionEvent.ACTION_MOVE, x, y - slip); touch(MotionEvent.ACTION_UP, x, y - slip); wait(300); }

    /** Нажатия мимо и с дрожанием пальца всё равно срабатывают. */
    @Test public void taps() throws Exception {
        installAll(); music(); bus(); open(); phone(); launched();
        int[] at = new int[2]; View v = q("YouTube"); while (!v.isClickable()) v = (View) v.getParent(); v.getLocationOnScreen(at);
        poke(at[0] + v.getWidth() / 2f, at[1] + v.getHeight() + 25, 0); assertEquals("чуть ниже кнопки", "com.google.android.youtube", launched());
        ListView l = (ListView) find(act.getWindow().getDecorView(), ListView.class); l.getLocationOnScreen(at); bt.cmds.clear();
        poke(at[0] + 200, at[1] + 180, 25); assertEquals("палец съехал", java.util.Arrays.asList("7 89170000002"), bt.cmds);
        touch(MotionEvent.ACTION_DOWN, at[0] + 200, at[1] + 300); for (int i = 1; i < 9; i++) touch(MotionEvent.ACTION_MOVE, at[0] + 200, at[1] + 300 - i * 25); touch(MotionEvent.ACTION_UP, at[0] + 200, at[1] + 100); settle();
        assertEquals("прокрутка не набирает", 1, bt.cmds.size()); assertTrue(l.getFirstVisiblePosition() > 0 || l.getChildAt(0).getTop() < 0);
        tap("Приложения"); poke(1000, 60, 0); q("Закрыть"); GridView g = (GridView) find(act.getWindow().getDecorView(), GridView.class); assertNotNull(g);
    }

    boolean shown(String s) { q(s); return seen(act.getWindow().getDecorView(), s); }
    static boolean seen(View v, String s) { if (v.isShown() && (v instanceof TextView && s.contentEquals(((TextView) v).getText()) || s.contentEquals(String.valueOf(v.getContentDescription())))) return true; if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (seen(((ViewGroup) v).getChildAt(i), s)) return true; return false; }
    /** Параметры двух известных адаптеров. */
    @Test public void can() throws Exception {
        installAll(); music(); app.getSharedPreferences("home", 0).edit().putFloat("tripMeters", 112400).putLong("tripMoving", 96 * 60000L).putLong("tripAt", System.currentTimeMillis()).commit(); FakeMs m = bus(); can.now.put(1000, 2621491); open();
        assertFalse(shown("Температура двигателя")); String sp = "–"; assertEquals(sp, val("Скорость")); fix(50); can.push(11, 0); settle(); assertEquals("на стоянке ноль, спутники не важны", "0", val("Скорость")); assertEquals("слушаем только нужное", 8, can.cb.size());
        can.push(45, 92); can.push(6, 34); can.push(12, 2150); can.push(11, 8420); can.push(7, 1405); can.push(8, 23817); settle();
        assertEquals("92", val("Температура двигателя")); assertTrue(shown("Топливо")); q("об/мин");
        assertEquals("84", val("Скорость")); phone(); shot("17-can");
        tap("Напряжение"); assertTrue(can.cb.size() > 200); shot("12-bus"); tap("Закрыть"); assertEquals(8, can.cb.size()); assertTrue(m.cb.containsKey(4));
        can.push(45, 65536 - 12); settle(); assertEquals("-12", val("Температура двигателя"));
        can.push(6, 200); settle(); assertFalse("такого бака нет", shown("Топливо"));
        can.push(1000, 2818400); can.push(101, 78); can.push(107, 4120); can.push(103, 0xFFFFFF); settle(); assertFalse(shown("Температура двигателя")); q("7,8"); q("л/100"); q("412"); q("км запас");
    }

    FakeMs can, bt;
    static String ago(long min) { return new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss").format(new java.util.Date(System.currentTimeMillis() - min * 60000)); }
    void entry(int type, String... s) { bt.push(29, 4); bt.push(35, new int[]{type}, s); settle(); }
    /** Телефон подключился и отдал три списка, как это делает com.syu.ms. */
    void phone() {
        bt.push(7, null, "1", "Galaxy S23"); bt.push(9, 2); wait(3100); assertEquals(java.util.Arrays.asList("35"), bt.cmds);
        entry(1, "1", "Мама", "+79170000001", ago(64)); entry(1, "1", "", "84950000000", ago(3000)); bt.push(29, 3); wait(600); assertEquals("36", bt.cmds.get(1));
        entry(2, "Александр Константинопольский", "89170000002", ago(20)); entry(2, "Шиномонтаж", "89170000003", ago(1500)); bt.push(29, 3); wait(600);
        entry(3, "", "+79170000004", ago(5)); wait(6100);
    }
    String line(int i) { ListView l = (ListView) find(act.getWindow().getDecorView(), ListView.class); return String.valueOf(l.getAdapter().getView(i, null, l).getContentDescription()); }

    /** Журнал подключённого телефона, набор одним нажатием, звонок на карточке и смена телефона. */
    @Test public void phoneCard() throws Exception {
        installAll(); bus(); open(); q("Не подключён по Bluetooth");
        phone(); shot("13-calls");
        ListView l = (ListView) find(act.getWindow().getDecorView(), ListView.class);
        assertEquals(5, l.getAdapter().getCount()); assertEquals("Позвонить: +79170000004", line(0)); assertEquals("Позвонить: Александр Константинопольский", line(1)); assertEquals("Позвонить: Мама", line(2));
        bt.cmds.clear(); l.performItemClick(l.getChildAt(2), 2, 2); settle(); assertEquals(java.util.Arrays.asList("7 89170000001"), bt.cmds);
        bt.push(9, 3); bt.push(8, null, "1", "89170000001"); settle(); wait(400); assertTrue(shown("Мама")); assertTrue(shown("Набор номера")); assertFalse("журнал убран", l.isShown()); shot("14-dial");
        assertFalse(q("Ответить").isShown()); bt.push(9, 5); wait(1100); assertTrue(((TextView) act.getWindow().getDecorView().findViewWithTag("callState")).getText().toString().startsWith("Разговор 0:0"));
        tap("Завершить"); assertEquals("10", bt.cmds.get(1)); bt.push(9, 2); wait(100); assertEquals("Позвонить: Мама", line(0)); assertEquals(6, l.getAdapter().getCount());
        bt.push(9, 4); bt.push(8, null, "1", "+79170000003"); settle(); wait(400); assertTrue(shown("Шиномонтаж")); assertTrue(shown("Входящий вызов")); assertTrue(q("Ответить").isShown()); shot("15-ring"); tap("Ответить"); assertEquals("9", bt.cmds.get(2));
        bt.push(9, 2); wait(100); assertEquals("Позвонить: Шиномонтаж", line(0));
        // Прошивка без отдельных списков: журнал остаётся прежним, один раз спрашиваем книгу.
        bt.cmds.clear(); wait(5100); wait(12100); wait(12100); wait(12100); wait(20100); assertEquals(java.util.Arrays.asList("35", "36", "37", "26"), bt.cmds); assertEquals(7, l.getAdapter().getCount());
        bt.push(9, 0); settle(); wait(400); q("Не подключён по Bluetooth"); assertFalse(l.isShown());
        bt.push(7, null, "Другой"); bt.push(9, 2); settle(); assertFalse("чужой журнал не показываем", l.isShown());
        ctl.pause(); ctl.stop(); ctl.destroy(); assertTrue(bt.cb.isEmpty());
        assertEquals("84950000000", Phone.clean("8 (495) 000-00-00")); assertEquals("+4915112345678", Phone.clean("+49 151 12345678")); assertEquals("112", Phone.clean("112"));
    }

    /** Имя из книги телефона одно и то же в звонке и в журнале; микрофон и перевод звонка показывают то, что ответил модуль. */
    @Test public void callNames() throws Exception {
        FakeSys f = new FakeSys(); Sys.get = f; ShadowSettings.setCanDrawOverlays(true); installAll(); bus(); open(); phone(); assertTrue("книга нужна для имён", bt.cmds.contains("26"));
        assertEquals("Позвонить: +79170000004", line(0));
        bt.push(9, 4); bt.push(8, null, "+79170000004"); wait(400); assertTrue(q("Завершить").isShown()); assertFalse("до разговора не нужны", q("Выключить микрофон").isShown());
        bt.push(22, null, "Сергей Гараж/M", "8 917 000-00-04"); wait(2100); assertTrue("имя пришло во время звонка", shown("Сергей Гараж"));
        bt.push(18, 1); bt.push(9, 5); wait(1100); assertFalse(q("Ответить").isShown()); bt.cmds.clear(); shot("27-talk");
        tap("Выключить микрофон"); assertEquals("42", bt.cmds.get(0)); q("Выключить микрофон"); bt.push(42, 1); settle(); q("Включить микрофон"); assertTrue(((TextView) act.getWindow().getDecorView().findViewWithTag("callState")).getText().toString().startsWith("Микрофон выкл.")); shot("28-mic"); tap("Включить микрофон"); bt.push(42, 0);
        tap("Перевести на телефон"); assertEquals("14 [2]", bt.cmds.get(2)); bt.push(18, 0); settle(); q("Вернуть на магнитолу"); tap("Вернуть на магнитолу"); bt.push(18, 1); settle(); q("Перевести на телефон");
        ctl.pause(); ctl.stop(); wait(500); View b = mask("VestaCall"); assertNotNull(byText(b, "Сергей Гараж")); byText(b, "Выключить микрофон").performClick(); assertEquals("42", bt.cmds.get(4)); bt.push(42, 1); settle(); assertNotNull(byText(b, "Включить микрофон"));
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) b.getLayoutParams(); b.measure(View.MeasureSpec.makeMeasureSpec(p.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(p.height, View.MeasureSpec.EXACTLY)); b.layout(0, 0, p.width, p.height); Bitmap m = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888); b.draw(new Canvas(m)); try (FileOutputStream o = new FileOutputStream(OUT + "/29-bar-talk.png")) { m.compress(Bitmap.CompressFormat.PNG, 100, o); }
        ctl.start(); ctl.resume(); bt.push(42, 0); bt.push(9, 2); wait(400); assertEquals("Позвонить: Сергей Гараж", line(0)); assertEquals("и прежние записи", "Позвонить: Сергей Гараж", line(1));
        bt.push(9, 4); bt.push(8, null, "+79170000001", "+79170000004"); wait(400); assertTrue("на второй линии", shown("Сергей Гараж")); bt.push(9, 2); wait(300);
        ctl.pause(); ctl.stop(); ctl.destroy(); bus(); open(); bt.push(7, null, "1", "Galaxy S23"); bt.push(9, 2); bt.push(9, 4); bt.push(8, null, "89170000004"); wait(400); assertTrue("книга помнится", shown("Сергей Гараж"));
    }

    java.util.List<String> order() { java.util.List<String> o = new java.util.ArrayList<>(); Strip s = org.robolectric.util.ReflectionHelpers.getField(act, "strip"); java.util.List<View> v = new java.util.ArrayList<>(); for (int i = 0; i < s.getChildCount(); i++) if (s.getChildAt(i).isShown() && s.getChildAt(i).getWidth() > 0) v.add(s.getChildAt(i)); v.sort((a, b) -> a.getLeft() - b.getLeft()); for (View x : v) o.add(x.getContentDescription().toString()); return o; }

    /** Состав, порядок и вид верхней строки выбираются в настройках и переживают перезапуск. */
    @Test public void strip() throws Exception {
        installAll(); music(); bus(); can.now.put(1000, 2621491); open(); can.push(45, 92); can.push(6, 38); can.push(12, 2100); can.push(11, 5400); can.push(8, 12345); phone();
        assertEquals("[Скорость, Напряжение, Путь за поездку, Время в пути, Температура двигателя, Топливо, Обороты, Дата]", order().toString());
        tap("Настройки"); tap("Верхняя строка"); shot("30-strip"); assertEquals("ничего не потеряно", "", ((Strip) org.robolectric.util.ReflectionHelpers.getField(act, "sample")).lost);
        tap("Убрать: Напряжение"); q("Показать: Напряжение"); tap("Показать: Часы"); tap("Показать: Пробег"); tap("Вид: Топливо"); tap("Вид: Скорость"); for (int i = 0; i < 4; i++) tap("Левее: Топливо"); tap("Вид: Дата"); shot("31-strip-set");
        act.onBackPressed(); settle(); shot("32-strip-home"); assertEquals("[Скорость, Топливо, Путь за поездку, Время в пути, Температура двигателя, Обороты, Пробег, Часы, Дата]", order().toString());
        assertEquals("только шкала", "", val("Топливо")); assertTrue(val("Часы").matches("\\d\\d:\\d\\d")); assertFalse(val("Дата"), val("Дата").contains(","));
        ctl.pause(); ctl.stop(); ctl.destroy(); bus(); can.now.put(1000, 2621491); open(); assertEquals("Топливо", Strip.load(app.getSharedPreferences("home", 0)).get(1).name());
        hold("Скорость"); q("Верхняя строка"); can.push(45, 92); can.push(6, 38); can.push(12, 2100); can.push(11, 5400); can.push(8, 12345); for (String n : new String[]{"Напряжение"}) { if (byText(act.getWindow().getDecorView(), "Показать: " + n) != null) tap("Показать: " + n); }
        for (String n : new String[]{"Напряжение", "Обороты"}) tap("Вид: " + n); settle(); shot("33-strip-full"); Strip s = org.robolectric.util.ReflectionHelpers.getField(act, "sample"); assertFalse("честно пишем, что не влезло", s.lost.isEmpty()); assertNotNull(find(act.getWindow().getDecorView(), Strip.class));
        tap("Вернуть обычный вид строки"); act.onBackPressed(); settle(); q("Напряжение"); assertNull(byText(act.getWindow().getDecorView(), "Часы"));
    }

    /** Карточка показывает только выбранный плеер, кнопки занимают её низ целиком. */
    @Test public void playerCard() throws Exception {
        installAll(); music(); app.getSharedPreferences("home", 0).edit().remove("slot_music").commit(); open();
        q("Плеер не выбран"); shot("16-no-player"); tap("Играть или пауза"); q("Кнопка «Плеер»: выберите приложение");
        GridView g = (GridView) find(act.getWindow().getDecorView(), GridView.class); int at = -1;
        for (int i = 0; i < g.getAdapter().getCount(); i++) if (((Apps.App) g.getAdapter().getItem(i)).label.equals("Яндекс Музыка")) at = i;
        g.performItemClick(null, at, at); settle(); q("Дальняя дорога");
        View prev = q("Предыдущий трек"), play = q("Играть или пауза"), next = q("Следующий трек"), card = (View) prev.getParent().getParent();
        assertEquals("без зазоров", card.getWidth(), prev.getWidth() + play.getWidth() + next.getWidth()); assertTrue(prev.getHeight() >= 260); assertEquals(card.getHeight(), ((View) prev.getParent()).getBottom());
        card.performLongClick(); settle(); g = (GridView) find(act.getWindow().getDecorView(), GridView.class); g.performItemClick(null, 0, 0); settle();
        assertNull("чужой трек не показываем", byText(act.getWindow().getDecorView(), "Дальняя дорога"));
        tap("Настройки"); tap("Плеер на главном экране"); q("Кнопка «Плеер»: выберите приложение");
    }

    FakeMs bus() {
        FakeMs m = new FakeMs(), t = new FakeMs(); can = new FakeMs(); can.now.put(1000, 2818400); bt = new FakeMs(); t.modules = new java.util.HashMap<>(); t.modules.put(7, can); t.modules.put(2, bt); m.now.put(114, 138);
        shadowOf(app).setComponentNameAndServiceForBindServiceForIntent(new Intent("com.syu.ms.main").setPackage("com.syu.ms"), new ComponentName("com.syu.ms", "app.ModuleService"), m);
        shadowOf(app).setComponentNameAndServiceForBindServiceForIntent(new Intent("com.syu.ms.toolkit").setPackage("com.syu.ms"), new ComponentName("com.syu.ms", "app.ToolkitService"), t);
        return m;
    }
    void wait(int ms) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms)); settle(); }
    Intent next() { Intent i = shadowOf(act).getNextStartedActivity(); return i != null ? i : shadowOf(app).getNextStartedActivity(); }

    /** Верх поднятой карты закрыт той же строкой, она нажимается; высота подгоняется на ходу без перезапуска Навигатора. */
    @Test public void raised() throws Exception {
        FakeSys f = new FakeSys(); Sys.get = f; f.props.put("sys.lsec.pip_rect", "822 126 1966 814"); f.props.put("persist.launcher.packagename", "ru.yandex.yandexnavi");
        android.provider.Settings.Global.putString(app.getContentResolver(), "policy_control", "immersive.status=ru.yandex.yandexnavi"); app.getSharedPreferences("home", 0).edit().putString("ownPolicy", "immersive.status=ru.yandex.yandexnavi").putString("stockPolicy", "").commit();
        installAll(); music(); bus(); can.now.put(1000, 2621491); open(); assertNull("настройку 2.6 вернули", policy()); can.push(45, 92); can.push(6, 38); can.push(12, 2100); can.push(11, 5400); phone(); wait(600); f.log.clear();
        View cap = mask("VestaTop"); assertNotNull(cap); WindowManager.LayoutParams p = (WindowManager.LayoutParams) cap.getLayoutParams(); assertEquals(37, p.y); assertEquals(37, p.height); assertEquals(0, p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        shot("34-raised"); Bitmap home = android.graphics.BitmapFactory.decodeFile(OUT + "/34-raised.png"); cap.measure(View.MeasureSpec.makeMeasureSpec(p.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(p.height, View.MeasureSpec.EXACTLY)); cap.layout(0, 0, p.width, p.height); Bitmap b = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888); cap.draw(new Canvas(b));
        int off = 0; for (int x = 0; x < p.width; x += 3) for (int y = 0; y < p.height; y += 2) if (Math.abs(Color.red(b.getPixel(x, y)) - Color.red(home.getPixel(p.x + x, p.y + y))) > 40) off++; assertTrue("та же картинка, что под ней: " + off, off < 60);
        View m = mask("VestaMask"); assertEquals(74, ((WindowManager.LayoutParams) m.getLayoutParams()).y);
        View temp = q("Температура двигателя"); int[] at = new int[2]; temp.getLocationOnScreen(at); long t = SystemClock.uptimeMillis(); MotionEvent e = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, at[0] + 40 - p.x, 10, 0); cap.dispatchTouchEvent(e); e = MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_UP, at[0] + 40 - p.x, 10, 0); cap.dispatchTouchEvent(e); wait(300); q("Данные машины"); assertNull(mask("VestaTop")); act.onBackPressed(); wait(600);
        tap("Настройки"); tap("Высота карты"); wait(600); assertTrue(f.vis); tap("Выше"); assertEquals("31", f.props.get("sys.lsec.pip_rect").split(" ")[1]); assertEquals(31, ((WindowManager.LayoutParams) mask("VestaTop").getLayoutParams()).y); shot("35-tuner"); for (int i = 0; i < 20; i++) tap("Ниже"); assertNull("не поднята", mask("VestaTop")); assertEquals("74", f.props.get("sys.lsec.pip_rect").split(" ")[1]);
        for (int i = 0; i < 20; i++) tap("Выше"); assertEquals("0", f.props.get("sys.lsec.pip_rect").split(" ")[1]); tap("Готово"); wait(2000); assertEquals("Навигатор не перезапускался", 0, f.log.size());
        f.stiff = true; tap("Настройки"); tap("Высота карты"); wait(600); tap("Ниже"); act.onBackPressed(); wait(600); assertEquals("иначе перезапуск", 1, f.log.size()); assertEquals("6", f.props.get("sys.lsec.pip_rect").split(" ")[1]);
    }

    String policy() { return android.provider.Settings.Global.getString(app.getContentResolver(), "policy_control"); }

    /** Карта встаёт ровно на карточку, прячется под списками и чужими приложениями и возвращается. */
    @Test public void pip() throws Exception {
        FakeSys f = new FakeSys(); Sys.get = f; f.props.put("sys.lsec.pip_rect", "822 126 1966 814"); f.props.put("persist.launcher.packagename", "ru.yandex.yandexnavi");
        installAll(); music(); bus().now.put(4, 0); shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        open(); wait(600);
        assertEquals("ru.airat.vestahome", f.props.get("persist.lsec.launcher"));
        Intent i = next(); assertEquals("ru.yandex.yandexnavi", i.getComponent().getPackageName()); assertTrue(i.getBooleanExtra("force_pip", false));
        View card = q("Карточка навигатора"); int[] at = new int[2]; card.getLocationOnScreen(at);
        assertEquals("поднято под строку", at[0] + " " + (at[1] - 37) + " " + (at[0] + card.getWidth()) + " " + (at[1] + card.getHeight()), f.props.get("sys.lsec.pip_rect"));
        assertEquals("старое окно закрыто один раз", java.util.Arrays.asList("stop ru.yandex.yandexnavi"), f.log);
        wait(2000); assertTrue(f.vis); assertNull("не открывать повторно", next());
        phone(); fix(84); shot("0-home");
        tap("Приложения"); assertFalse(f.vis); wait(1500); assertFalse("карта не лезет на список", f.vis); assertNull(next());
        act.onBackPressed(); wait(600); assertTrue(f.vis); assertTrue(next().getBooleanExtra("force_pip", false));
        assertEquals("прошивке напомнили место", f.props.get("sys.lsec.pip_rect"), f.moved.get(f.moved.size() - 1));
        tap("YouTube"); assertFalse(f.vis); assertEquals("com.google.android.youtube", next().getComponent().getPackageName());
        ctl.pause(); ctl.stop(); ctl.start(); ctl.resume(); wait(600); assertTrue(f.vis); next();
        int was = f.moved.size(); tap("Навигация"); assertNull("строка не остаётся поверх", mask("VestaTop")); assertEquals(was, f.moved.size()); i = next(); assertFalse("на весь экран", i.hasExtra("force_pip")); ctl.pause(); ctl.resume(); wait(600); next();
        assertEquals("место не менялось", 1, f.log.size());
        tap("Настройки"); shot("4-settings"); tap("Вернуть штатную оболочку"); assertEquals("com.android.launcher8", f.home.getPackageName());
        act.onBackPressed(); tap("Настройки"); tap("Навигатор на главном экране"); assertFalse(f.vis); act.onBackPressed(); wait(2000); assertFalse(f.vis); assertNull(next());
    }

    /** Другая оболочка получает окно Навигатора со своим местом, обычные приложения его не трогают. */
    @Test public void otherHome() throws Exception {
        FakeSys f = new FakeSys(); Sys.get = f; String was = "822 126 1966 814"; f.props.put("sys.lsec.pip_rect", was); f.props.put("persist.launcher.packagename", "ru.yandex.yandexnavi");
        installAll(); music(); bus(); open(); wait(600); String own = f.props.get("sys.lsec.pip_rect"); assertNotEquals(was, own); f.log.clear();
        f.top = new ComponentName("com.google.android.youtube", "x"); ctl.pause(); ctl.stop(); wait(3000); assertEquals("приложение окно не закрывает", 0, f.log.size());
        f.top = new ComponentName("com.android.launcher8", "x"); wait(1100); assertEquals(java.util.Arrays.asList("stop ru.yandex.yandexnavi"), f.log); assertEquals(was, f.props.get("sys.lsec.pip_rect")); assertFalse(f.vis);
        wait(3000); assertEquals("закрыто один раз", 1, f.log.size());
        ctl.start(); ctl.resume(); wait(600); assertTrue("карта вернулась", f.vis); assertEquals(own, f.props.get("sys.lsec.pip_rect")); f.log.clear();
        ctl.pause(); assertEquals("сразу при уходе", 1, f.log.size()); assertEquals(was, f.props.get("sys.lsec.pip_rect")); assertNull(org.robolectric.util.ReflectionHelpers.getField(org.robolectric.util.ReflectionHelpers.getField(act, "mask"), "view"));
        f.props.put("sys.lsec.pip_rect", "1 2 3 4"); ctl.resume(); wait(600); ctl.pause(); assertEquals("последнее место штатной", "1 2 3 4", f.props.get("sys.lsec.pip_rect"));
    }

    @Test public void pipFails() throws Exception {
        FakeSys f = new FakeSys(); Sys.get = f; f.broken = true; installAll(); shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION); open(); wait(600); assertNotNull(next()); wait(4000); assertNotNull("одна повторная попытка", next()); assertNull(next());
        q("Карта не открылась. Перезагрузите магнитолу и попробуйте ещё раз"); shot("11-map-failed");
    }

    /** Свет фар переключает вид, напряжение показывается с поправкой, без данных стоят прочерки. */
    @Test public void car() throws Exception {
        SystemClock.setCurrentTimeMillis(java.sql.Timestamp.valueOf("2026-06-13 09:26:00").getTime());
        FakeMs m = bus(); installAll(); music(); shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION); open();
        assertEquals("14,2", val("Напряжение"));
        int day = new Ui(act, 1, false).dim;      // сам экран до первого сообщения о свете зависит от времени суток
        m.push(4, 1); wait(100); int night = ((TextView) q("км/ч")).getCurrentTextColor(); assertNotEquals("первое сообщение о свете действует сразу", day, night);
        m.push(4, 0); wait(300); assertEquals("моргание не дёргает экран", night, ((TextView) q("км/ч")).getCurrentTextColor()); m.push(4, 1); wait(2000); assertEquals(night, ((TextView) q("км/ч")).getCurrentTextColor());
        m.push(4, 0); wait(2000); assertEquals(day, ((TextView) q("км/ч")).getCurrentTextColor());
        app.getSharedPreferences("home", 0).edit().putString("night", "off").commit(); m.push(4, 1); wait(2000); assertEquals("ручной выбор главнее", day, ((TextView) q("км/ч")).getCurrentTextColor());
        for (int k = 0; k < 121; k++) { fix(60); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); }
        assertEquals("2,0", val("Путь за поездку"));
        assertEquals("0:02", val("Время в пути"));
        tap("Напряжение"); q("Данные машины"); shot("12-bus"); assertTrue(m.cb.size() > 100);
        tap("Закрыть"); tap("Путь за поездку"); tap("Начать заново"); tap("Закрыть"); assertEquals("0,0", val("Путь за поездку"));
        ctl.pause(); ctl.stop(); ctl.destroy(); assertFalse(m.cb.containsKey(4));
    }

    @Test public void start() {
        FakeSys f = new FakeSys(); Sys.get = f; android.app.Activity a = Robolectric.buildActivity(StartActivity.class).create().get();
        assertEquals("ru.airat.vestahome.HomeActivity", f.home.getClassName()); assertTrue(a.isFinishing());
        Sys.get = new Sys(); a = Robolectric.buildActivity(StartActivity.class).create().get();
        assertEquals("ru.airat.vestahome.HomeActivity", shadowOf(a).getNextStartedActivity().getComponent().getClassName());
    }

    /** Прошивка показывает свою строку состояния высотой 64. */
    @Test public void bar() throws Exception {
        installAll(); open();
        ((ViewGroup) ((ViewGroup) act.findViewById(android.R.id.content)).getChildAt(0)).getChildAt(0).setPadding(0, 64, 0, 0);
        settle(); shot("8-bar");
    }

    String stock() { java.util.List<Intent> b = shadowOf(app).getBroadcastIntents(); String r = null; for (Intent i : b) if ("com.android.ecar.send".equals(i.getAction())) { assertEquals("com.syu.ms", i.getPackage()); r = i.getStringExtra("ecarSendKey"); } return r; }
    int stockCount() { int n = 0; for (Intent i : shadowOf(app).getBroadcastIntents()) if ("com.android.ecar.send".equals(i.getAction())) n++; return n; }

    /** Штатная панель звонка убрана только на главном экране, возвращается при уходе с него и если кнопка не сработала. */
    @Test public void stockCall() throws Exception {
        installAll(); bus(); open(); assertNull("без телефона ничего не просим", stock()); phone(); assertEquals("BluetoothMakeCall", stock());
        ctl.pause(); assertEquals("HideCallUI", stock()); ctl.resume(); assertEquals("BluetoothMakeCall", stock());
        tap("Приложения"); bt.push(9, 4); bt.push(8, null, "1", "+79170000003"); wait(400); assertTrue("звонок закрывает список", shown("Ответить")); assertNull(byText(act.getWindow().getDecorView(), "Закрыть"));
        tap("Ответить"); bt.push(9, 5); wait(4500); assertEquals("BluetoothMakeCall", stock()); for (Intent s; (s = shadowOf(app).getNextStartedService()) != null; ) assertNotEquals("com.syu.bt.pip", s.getAction());
        int n = stockCount(); bt.push(9, 2); wait(1600); assertTrue("просьба повторена после разговора", stockCount() >= n + 2);
        bt.push(9, 4); bt.push(8, null, "1", "+79170000003"); wait(400); tap("Завершить"); wait(4500); assertEquals("HideCallUI", stock());
        Intent i = null, x; while ((x = shadowOf(app).getNextStartedService()) != null) if ("com.syu.bt.pip".equals(x.getAction())) i = x; assertNotNull("открыта штатная панель", i); assertEquals("com.syu.bt", i.getPackage());
        bt.push(9, 2); wait(500); assertEquals("BluetoothMakeCall", stock());
        tap("Настройки"); tap("Управление звонком"); assertEquals("HideCallUI", stock()); act.onBackPressed();
        int h = q("Предыдущий трек").getBottom(); int[] a = new int[2], b = new int[2]; q("Телефон").getLocationOnScreen(a); bt.push(9, 4); wait(500); q("Телефон").getLocationOnScreen(b); assertEquals("столбец поднялся", a[1] - 200, b[1]); shot("18-lift");
        bt.push(9, 2); wait(500); q("Телефон").getLocationOnScreen(b); assertEquals(a[1], b[1]);
    }

    java.util.List<View> windows() { return ((ShadowWindowManagerImpl) Shadow.extract(app.getSystemService(Context.WINDOW_SERVICE))).getViews(); }
    /** Все наши окна поверх карты, как их видно на магнитоле; карта нарисована условно. */
    void shotAll(String n, View card) throws Exception {
        View v = act.getWindow().getDecorView(); Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888); Canvas g = new Canvas(b); v.draw(g);
        int[] at = new int[2]; card.getLocationOnScreen(at); g.save(); g.translate(at[0], at[1]); g.clipRect(0, 0, card.getWidth(), card.getHeight()); Paint p = new Paint(1);
        g.drawColor(0xFFF2EFE9); p.setColor(0xFFCFE6C2); g.drawRect(900, 60, 1300, 420, p); p.setColor(0xFFB5D6EE); g.drawRect(0, 560, 420, 800, p); p.setStyle(Paint.Style.STROKE); p.setColor(0xFFFFFFFF); p.setStrokeWidth(34);
        for (int i = 0; i < 5; i++) { g.drawLine(-50, 130 + i * 170, 1400, 60 + i * 190, p); g.drawLine(160 + i * 260, -20, 100 + i * 280, 900, p); } p.setColor(0xFF2FA84F); p.setStrokeWidth(22); g.drawLine(700, 900, 660, 440, p); g.drawLine(660, 440, 1400, 440, p); g.restore();
        for (View w : windows()) if (w != v) { WindowManager.LayoutParams q = (WindowManager.LayoutParams) w.getLayoutParams(); w.measure(View.MeasureSpec.makeMeasureSpec(q.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(q.height, View.MeasureSpec.EXACTLY)); w.layout(0, 0, q.width, q.height); g.save(); g.translate(q.x, q.y); w.draw(g); g.restore(); }
        try (FileOutputStream o = new FileOutputStream(OUT + "/" + n + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }
    View mask(String title) { for (View w : windows()) if (w.getLayoutParams() instanceof WindowManager.LayoutParams && title.contentEquals(((WindowManager.LayoutParams) w.getLayoutParams()).getTitle())) return w; return null; }

    /** Загрузка карты, затем лёгкое затемнение, которое пропускает нажатия и исчезает вместе с картой. */
    @Test public void dim() throws Exception {
        FakeSys f = new FakeSys(); Sys.get = f; installAll(); music(); bus().now.put(4, 0); shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION); open(); wait(600); phone(); 
        View card = q("Карточка навигатора"); wait(100);
        View m = mask("VestaMask"); assertNotNull(m); wait(9500); assertEquals(0x40000000, ((ColorDrawable) m.getBackground()).getColor());
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) m.getLayoutParams(); int[] at = new int[2]; card.getLocationOnScreen(at);
        assertTrue((p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0 && (p.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0);
        assertEquals(at[0], p.x); assertEquals(at[1], p.y); assertEquals(card.getWidth(), p.width); assertEquals(card.getHeight(), p.height); shotAll("19-dim", card);
        tap("Приложения"); assertNull(mask("VestaMask")); act.onBackPressed(); wait(600); assertNotNull(mask("VestaMask")); shotAll("20-loading", card); assertEquals(0xFF18191B, ((ColorDrawable) mask("VestaMask").getBackground()).getColor());
        wait(1300); assertEquals(0x40000000, ((ColorDrawable) mask("VestaMask").getBackground()).getColor());
        tap("Навигация"); assertNull(mask("VestaMask")); ctl.pause(); ctl.resume(); wait(600); wait(1200); assertNotNull(mask("VestaMask")); ctl.pause(); assertNull(mask("VestaMask")); ctl.resume(); wait(600);
        wait(4000); app.sendBroadcast(new Intent("com.lsec.pipdie")); settle(); assertNull(mask("VestaMask"));
        tap("Настройки"); tap("Затемнение карты"); q("Сильнее"); tap("Затемнение карты"); act.onBackPressed(); wait(600); wait(10500); assertEquals(0, ((ColorDrawable) mask("VestaMask").getBackground()).getColor());
    }

    android.media.session.MediaController session;
    void appear(int state) { MediaSession s = new MediaSession(app, "y"); session = s.getController(); shadowOf(session).setPackageName("ru.yandex.music"); state(state);
        shadowOf((MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE)).addController(session); settle(); }
    void state(int st) { shadowOf(session).setPlaybackState(new PlaybackState.Builder().setState(st, 0, 1).build()); }
    boolean spins() { return ((Loader) find(act.getWindow().getDecorView(), Loader.class)).on(); }

    /** «Играть» поднимает плеер из фона, а если он молчит, открывает его за снимком экрана и возвращается. */
    @Test public void raise() throws Exception {
        FakeSys f = new FakeSys(); Sys.get = f; installAll(); bus(); app.getSharedPreferences("home", 0).edit().putString("slot_music", "ru.yandex.music/ru.yandex.music.Main").putBoolean("navWindow", false).commit();
        Settings.Secure.putString(app.getContentResolver(), "enabled_notification_listeners", new ComponentName(app, MediaAccess.class).flattenToString());
        ComponentName rc = new ComponentName("ru.yandex.music", "ru.yandex.music.Buttons"); shadowOf(app.getPackageManager()).addReceiverIfNotPresent(rc); try { shadowOf(app.getPackageManager()).addIntentFilterForReceiver(rc, new IntentFilter(Intent.ACTION_MEDIA_BUTTON)); } catch (Exception e) { throw new RuntimeException(e); }
        open(); phone(); launched(); assertFalse(spins()); tap("Играть или пауза"); assertTrue(spins()); wait(400); shot("21-raising"); assertNull("окно не показано", next());
        int keys = 0; for (Intent b : shadowOf(app).getBroadcastIntents()) if (Intent.ACTION_MEDIA_BUTTON.equals(b.getAction())) { assertEquals(rc, b.getComponent()); keys++; } assertEquals(2, keys);
        appear(PlaybackState.STATE_PLAYING); wait(300); assertFalse(spins()); wait(12000); assertNull(next());
        ((ShadowMediaSessionManager) shadowOf((MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE))).clearControllers(); ctl.pause(); ctl.stop(); ctl.start(); ctl.resume(); settle();
        tap("Играть или пауза"); assertTrue(spins()); wait(7600); Intent i = next(); assertEquals("ru.yandex.music", i.getComponent().getPackageName()); assertTrue((i.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION) != 0); { View cu = mask("VestaCurtain"); assertNotNull(cu); assertEquals("выше строки состояния", WindowManager.LayoutParams.TYPE_SYSTEM_ERROR, ((WindowManager.LayoutParams) cu.getLayoutParams()).type); }
        ctl.pause(); ctl.stop(); assertNotNull("снимок держится", mask("VestaCurtain")); appear(PlaybackState.STATE_PLAYING); wait(500); i = next(); assertNotNull("возврат домой", i); assertEquals("ru.airat.vestahome.HomeActivity", i.getComponent().getClassName());
        ctl.start(); ctl.resume(); wait(900); assertNull(mask("VestaCurtain")); assertFalse(spins());
        ((ShadowMediaSessionManager) shadowOf((MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE))).clearControllers(); ctl.pause(); ctl.stop(); ctl.start(); ctl.resume(); settle(); while (next() != null) { }
        tap("Играть или пауза"); wait(7600); assertNotNull(next()); ctl.pause(); ctl.stop(); wait(6100); assertNotNull("вернулись и без ответа", next()); wait(3100); assertNull(mask("VestaCurtain")); ctl.start(); ctl.resume(); settle();
        wait(6500); assertFalse("загрузка не вечная", spins());
        Player pl = org.robolectric.util.ReflectionHelpers.getField(act, "player"); assertTrue(pl.trace, pl.trace.contains("звука нет")); appear(PlaybackState.STATE_PLAYING); wait(300); assertTrue(pl.trace, pl.trace.contains("всё же играет"));
        ((ShadowMediaSessionManager) shadowOf((MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE))).clearControllers(); ctl.pause(); ctl.stop(); ctl.start(); ctl.resume(); settle(); while (next() != null) { }
        org.robolectric.util.ReflectionHelpers.setField(pl, "refused", true); tap("Играть или пауза"); wait(1500); assertNull(next()); wait(700); assertNotNull("служба не пускает: открываем сразу", next());
    }

    /** Из двух экранов штатного Bluetooth нужна звонилка, даже если проигрыватель стоит первым или был выбран раньше. */
    @Test public void dialer() throws Exception {
        installAll(); app.getSharedPreferences("home", 0).edit().putString("slot_bt", "com.syu.bt/com.syu.bt.act.ActBtAvStart").commit(); bus(); open();
        for (String s : new String[]{"Bluetooth-телефон", "Телефон"}) { tap(s); assertEquals("com.syu.bt.BtAct", next().getComponent().getClassName()); }
        Apps a = new Apps(app, app.getSharedPreferences("home", 0)); Apps.App av = new Apps.App(), dial = new Apps.App(); av.cn = new ComponentName("com.syu.bt", "com.syu.bt.act.ActBtAvStart"); dial.cn = new ComponentName("com.syu.bt", "com.syu.bt.BtAct");
        a.all = java.util.Arrays.asList(av, dial); assertSame(dial, a.slot(Apps.PHONE));
        hold("Bluetooth-телефон"); q("Кнопка «Bluetooth-телефон»: выберите приложение"); GridView g = (GridView) find(act.getWindow().getDecorView(), GridView.class);
        int at = -1; for (int i = 0; i < g.getAdapter().getCount(); i++) if (((Apps.App) g.getAdapter().getItem(i)).label.equals("Telegram")) at = i; g.performItemClick(null, at, at); settle(); tap("Bluetooth-телефон"); assertEquals("com.a.tele", launched());
    }

    /** Звонок поверх чужого приложения: свои кнопки внизу, на звонилке и дома их нет. */
    @Test public void callBar() throws Exception {
        FakeSys f = new FakeSys(); Sys.get = f; ShadowSettings.setCanDrawOverlays(true); installAll(); bus(); open(); phone(); View card = q("Карточка навигатора");
        ctl.pause(); ctl.stop(); assertEquals("штатная панель не возвращается", "BluetoothMakeCall", stock()); assertNull(mask("VestaCall")); bt.cmds.clear();
        bt.push(9, 4); bt.push(8, null, "1", "+79170000003"); wait(400); View b = mask("VestaCall"); assertNotNull(b); assertNotNull(byText(b, "Шиномонтаж")); assertNotNull(byText(b, "Входящий вызов"));
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) b.getLayoutParams(); assertEquals("нажатия мимо уходят приложению", 0, p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE); assertTrue((p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL) != 0);
        b.measure(View.MeasureSpec.makeMeasureSpec(p.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(p.height, View.MeasureSpec.EXACTLY)); b.layout(0, 0, p.width, p.height); Bitmap m = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888); b.draw(new Canvas(m)); try (FileOutputStream o = new FileOutputStream(OUT + "/22-bar.png")) { m.compress(Bitmap.CompressFormat.PNG, 100, o); }
        byText(b, "Ответить").performClick(); assertEquals("9", bt.cmds.get(0)); bt.push(9, 5); wait(1100); assertEquals(View.GONE, byText(b, "Ответить").getVisibility());
        f.top = new ComponentName("com.syu.bt", "com.syu.bt.BtAct"); wait(1100); assertNull("на звонилке свои кнопки", mask("VestaCall")); f.top = new ComponentName("ru.yandex.yandexnavi", "x"); wait(1100); b = mask("VestaCall"); assertNotNull(b);
        ctl.start(); ctl.resume(); settle(); assertNull(mask("VestaCall")); assertTrue(shown("Завершить")); tap("Приложения"); assertNotNull("список закрыл карточку", mask("VestaCall")); act.onBackPressed(); settle(); assertNull(mask("VestaCall")); ctl.pause(); wait(500); b = mask("VestaCall"); assertNotNull(b);
        byText(b, "Завершить").performClick(); assertEquals("10", bt.cmds.get(1)); bt.push(9, 2); wait(300); assertNull(mask("VestaCall"));
    }

    /** Старый значок с полями, круглый и отдельный рисунок занимают одинаковый квадрат. */
    @Test public void icons() throws Exception {
        Bitmap sheet = Bitmap.createBitmap(660, 160, Bitmap.Config.ARGB_8888); Canvas o = new Canvas(sheet); o.drawColor(0xFF18191B); int at = 10;
        for (int kind = 0; kind < 4; kind++) { Bitmap b = Bitmap.createBitmap(140, 140, Bitmap.Config.ARGB_8888); Canvas g = new Canvas(b); Paint p = new Paint(1); p.setColor(0xFF2050E0);
            if (kind == 0) g.drawRoundRect(20, 20, 120, 120, 12, 12, p); else if (kind == 1) g.drawCircle(70, 70, 60, p); else if (kind == 2) { p.setStrokeWidth(12); g.drawLine(30, 110, 110, 30, p); g.drawLine(30, 30, 110, 110, p); } else g.drawColor(0xFF2050E0);
            p.setColor(0xFFFFFFFF); if (kind != 2) g.drawRect(55, 45, 85, 95, p);
            Bitmap r = Apps.render(new BitmapDrawable(app.getResources(), b), 140); for (int[] q : new int[][]{{2, 70}, {137, 70}, {70, 2}, {70, 137}, {14, 14}}) { assertEquals("края заполнены", 255, r.getPixel(q[0], q[1]) >>> 24); if (kind != 2) assertEquals("поле не видно", 0xFF2050E0, r.getPixel(q[0], q[1])); }
            o.drawBitmap(r, at, 10, null); at += 160; }
        try (FileOutputStream f = new FileOutputStream(OUT + "/23-icons.png")) { sheet.compress(Bitmap.CompressFormat.PNG, 100, f); }
    }

    /** На экране «Данные машины» видно, что пришло с руля; плееру при этом лаунчер ничего не шлёт. */
    @Test public void wheel() throws Exception {
        FakeSys f = new FakeSys(); Sys.get = f; FakeMs panel = new FakeMs(), kit = new FakeMs(); kit.modules = new java.util.HashMap<>(); kit.modules.put(0, panel); f.syu = kit;
        installAll(); music(); FakeMs m = bus(); open(); wait(600);
        WheelKeys w = org.robolectric.util.ReflectionHelpers.getField(act, "wheel"); w.media(new KeyEvent(KeyEvent.ACTION_DOWN, 87)); assertTrue("вне экрана молчит", w.text().startsWith("нажмите"));
        tap("Напряжение"); q("Данные машины"); assertTrue(w.text(), w.text().startsWith("нажмите"));
        w.media(new KeyEvent(KeyEvent.ACTION_DOWN, 87)); w.media(new KeyEvent(KeyEvent.ACTION_UP, 87)); w.media(new KeyEvent(KeyEvent.ACTION_DOWN, 88));
        panel.push(2, new int[]{224, 0}); panel.push(2, new int[]{224, 1}); can.push(90, 0); can.push(90, 5); for (int i = 0; i < 40; i++) can.push(12, 800 + i); can.push(91, 1); can.push(91, 2); settle();
        String s = w.text(); assertTrue(s, s.startsWith("CAN 91=2")); act.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, 131)); settle(); assertTrue(w.text(), w.text().startsWith("экрану код 131")); shot("24-wheel");
        act.onBackPressed(); settle(); assertTrue(panel.cb.isEmpty()); tap("Напряжение"); w.media(new KeyEvent(KeyEvent.ACTION_DOWN, 88)); w.media(new KeyEvent(KeyEvent.ACTION_DOWN, 87)); assertEquals("плееру «вперёд»,   плееру «назад»", w.text());
    }

    Bitmap under(int kind) { Bitmap b = Bitmap.createBitmap(2000, 1200, Bitmap.Config.ARGB_8888); Canvas g = new Canvas(b); /* так цвета видны сквозь точки маски: в 24/255 яркости */ g.drawColor(kind == 0 ? 0xFF181818 : 0xFF171716); Paint p = new Paint(); p.setColor(kind == 0 ? 0xFF181300 : 0xFF131511);
        if (kind == 0) g.drawRect(1200, 400, 1500, 700, p); else for (int x = 0; x < 2000; x += 300) g.drawRect(x, 0, x + 140, 1200, p); return b; }

    /** Загрузка держится, пока под ней белая заставка, и не пропадает от того, что лаунчер сам перезапустил Навигатор. */
    @Test public void splash() throws Exception {
        FakeSys f = new FakeSys(); Sys.get = f; f.props.put("sys.lsec.pip_rect", "822 126 1966 814"); f.props.put("persist.launcher.packagename", "ru.yandex.yandexnavi"); f.screen = under(0);
        installAll(); music(); app.getSharedPreferences("home", 0).edit().putString("night", "off").commit(); bus(); open(); wait(600); assertEquals(1, f.log.size()); app.sendBroadcast(new Intent("com.lsec.pipdie")); settle(); assertNotNull("свой перезапуск", mask("VestaMask"));
        wait(12000); assertEquals("белая заставка закрыта", 0xFF18191B, ((ColorDrawable) mask("VestaMask").getBackground()).getColor());
        f.screen = under(1); wait(1000); assertEquals(0xFF18191B, ((ColorDrawable) mask("VestaMask").getBackground()).getColor()); wait(2500); assertEquals("карта открыта", 0x40000000, ((ColorDrawable) mask("VestaMask").getBackground()).getColor());
        tap("Приложения"); act.onBackPressed(); f.screen = under(0); wait(600); { NavMask nm = org.robolectric.util.ReflectionHelpers.getField(act, "mask"); assertTrue(nm.covering()); View v = mask("VestaMask"); v.measure(View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(840, View.MeasureSpec.EXACTLY)); v.layout(0, 0, 1200, 840);
            Bitmap b = Bitmap.createBitmap(1200, 840, Bitmap.Config.ARGB_8888); b.eraseColor(0); v.draw(new Canvas(b)); int see = 0; for (int x = 0; x < 1200; x++) for (int y = 0; y < 840; y++) if (b.getPixel(x, y) >>> 24 < 255) see++; assertEquals("точки для проверки", 240, see);
            Bitmap w = Bitmap.createBitmap(1200, 840, Bitmap.Config.ARGB_8888); w.eraseColor(0xFFFFFFFF); new Canvas(w).drawBitmap(b, 0, 0, null); int d = 0; for (int x = 0; x < 1200; x++) for (int i = 0; i < 12; i++) { int c = w.getPixel(x, 840 * (2 * i + 1) / 24); if (x < 380) d = Math.max(d, Math.abs(Color.red(c) - 0x18) + Math.abs(Color.green(c) - 0x19) + Math.abs(Color.blue(c) - 0x1B)); } assertTrue("на белом точек не видно: " + d, d <= 5); }
        f.screen = under(1); wait(3000);
        String own = f.props.get("sys.lsec.pip_rect"); while (next() != null) { }
        // Возврат на главный экран, пока строка состояния ещё на месте.
        ViewGroup content = (ViewGroup) ((ViewGroup) ((ViewGroup) act.findViewById(android.R.id.content)).getChildAt(0)).getChildAt(0);
        ctl.pause(); content.setPadding(0, 64, 0, 0); settle(); ctl.resume(); wait(1200); assertEquals("место не сдвинулось", own, f.props.get("sys.lsec.pip_rect")); content.setPadding(0, 0, 0, 0); settle(); wait(1000);
        assertEquals(own, f.props.get("sys.lsec.pip_rect")); assertEquals("Навигатор не перезапущен", 1, f.log.size()); assertTrue(f.vis);
        f.screen = under(0); ctl.pause(); ctl.resume(); wait(22500); assertEquals("не вечно", 0x40000000, ((ColorDrawable) mask("VestaMask").getBackground()).getColor());
        // Музыка: карта остаётся на месте.
        int stops = f.log.size(); org.robolectric.util.ReflectionHelpers.callInstanceMethod(act, "openHidden"); assertNotNull(mask("VestaCurtain")); ctl.pause(); ctl.stop(); wait(2000); assertTrue("карта не спрятана", f.vis); while (next() != null) { }
        ctl.start(); ctl.resume(); wait(700); assertNull("пока снимок на экране, окно не трогаем", next()); wait(2000); assertNull(mask("VestaCurtain")); assertNull("Навигатор не запускали", next()); assertTrue(f.vis); assertEquals(stops, f.log.size());
    }

    /** Время идёт на заведённой машине, путь сверяется с пробегом, в настройках строка открывает поездку. */
    @Test public void ride() throws Exception {
        SystemClock.setCurrentTimeMillis(java.sql.Timestamp.valueOf("2026-06-13 09:26:00").getTime());
        installAll(); bus(); can.now.put(1000, 2621491); open(); assertEquals("–", val("Время в пути"));
        can.push(8, 20000); can.push(11, 0); for (int i = 0; i < 125; i++) { can.push(12, 830 + i % 3); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); }
        settle(); assertEquals("стоим на заведённой", "0:02", val("Время в пути")); assertEquals("0,0", val("Путь за поездку"));
        can.push(11, 6000); for (int i = 0; i < 180; i++) { can.push(12, 2000 + i % 3); if (i == 60) can.push(8, 20001); if (i == 120) can.push(8, 20002); if (i == 179) can.push(8, 20003); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); }
        settle(); assertEquals("0:05", val("Время в пути")); assertEquals("3,0", val("Путь за поездку"));
        can.push(8, 20008); can.push(12, 2001); wait(1100); assertEquals("пробег вернее", "7,0", val("Путь за поездку"));
        can.push(11, 0); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(75000)); settle(); String t = val("Время в пути"); assertEquals("адаптер молчит, мотор заглушён", "0:06", t); can.push(12, 0); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(62000)); settle(); assertEquals(t, val("Время в пути"));
        tap("Настройки"); tap("Путь и время поездки"); q("Поездка"); q("7,0 км, 0:06"); q("Нужно разрешение"); shot("25-ride"); tap("Начать заново"); q("0,0 км, 0:00"); tap("Закрыть"); assertEquals("0:00", val("Время в пути"));
        can.push(11, 6000); can.push(12, 850); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(55000)); settle(); assertNotEquals("0,0", val("Путь за поездку")); app.getSharedPreferences("home", 0).edit().putLong("tripAt", System.currentTimeMillis() - 3700000).commit(); can.push(11, 0); wait(1100); assertEquals("новая поездка после часа", "0,0", val("Путь за поездку"));
    }

    /** Телефон на каждый из трёх запросов отдаёт весь журнал: звонок остаётся один, повторные звонки не пропадают. */
    @Test public void repeats() throws Exception {
        String a = ago(10), b = ago(12), c = ago(90);
        app.getSharedPreferences("calls", 0).edit().putString("owner", "Galaxy S23").putString("list", "1\t1000\t+79170000001\tМама\n1\t1000\t89170000001\tМама\n").commit();
        installAll(); bus(); open(); bt.push(7, null, "1", "Galaxy S23"); bt.push(9, 2); settle(); Phone ph = org.robolectric.util.ReflectionHelpers.getField(act, "phone"); assertEquals("повторы из прежней версии", 1, ph.calls.size()); wait(3100);
        for (int i = 0; i < 3; i++) { assertEquals(i + 1, bt.cmds.size()); entry(2, "Мама", i == 1 ? "89170000001" : "+79170000001", a); entry(2, "Мама", "+79170000001", b); entry(3, "Шиномонтаж", "89170000003", a); entry(1, "Мама", "+79170000001", c); entry(1, "", "84950000000", ""); bt.push(29, 3); wait(600); }
        wait(6100); assertEquals(5, ph.calls.size()); assertTrue(line(0), !line(0).equals(line(1)) && !line(1).equals(line(2))); shot("26-repeats");
        assertEquals("после перезапуска", 5, app.getSharedPreferences("calls", 0).getString("list", "").split("\n").length);
    }

    @Test public void sun() {
        long noon = 1781341200000L; // 13.06.2026 09:00 UTC
        assertTrue(Sun.altitude(noon, 55.75, 37.62) > 50);
        assertTrue(Sun.isDark(noon + 12 * 3600_000L, 55.75, 37.62, true));
       
    }
}
