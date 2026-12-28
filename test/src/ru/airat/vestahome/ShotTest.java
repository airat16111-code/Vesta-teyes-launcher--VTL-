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
            {"com.syu.music","Музыка",0xFF9030E0,"M"},{"com.a.files","Файлы",0xFFFFA000,"Ф"},{"com.a.eq","Эквалайзер",0xFF00A0A0,"Э"},{"com.a.radio","Радио",0xFF20B060,"Р"},{"com.a.tele","Telegram",0xFF30A0E0,"T"},{"com.a.video","Видео",0xFF404040,"В"},{"com.a.weather","Погода",0xFF3080D0,"П"},{"com.a.cam","Камера кругового обзора",0xFF303030,"К"}};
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
    static View byText(View v, String s) {
        if (v instanceof TextView && s.contentEquals(((TextView) v).getText())) return v;
        if (s.contentEquals(String.valueOf(v.getContentDescription()))) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View r = byText(((ViewGroup) v).getChildAt(i), s); if (r != null) return r; }
        return null;
    }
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
        tap("Приложения"); shot("2-apps"); q("Радио");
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
        tap("Карточка навигатора"); assertEquals("ru.yandex.yandexnavi", launched());
        tap("Настройки"); shot("4-settings-plain");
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
        final java.util.Map<String, String> props = new java.util.HashMap<>(); final java.util.List<String> log = new java.util.ArrayList<>(); boolean vis, broken; ComponentName home;
        @Override boolean system() { return true; }
        @Override String prop(String k) { return props.getOrDefault(k, ""); }
        @Override void prop(String k, String v) { props.put(k, v); }
        @Override boolean hasPip() { return true; }
        @Override void pipVisible(boolean on) { vis = on && !broken; }
        @Override boolean pipVisible() { return vis; }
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
            in.enforceInterface("com.syu.ipc.IRemoteModule"); if (w == 1) { int c = in.readInt(); in.createIntArray(); in.createFloatArray(); String[] a = in.createStringArray(); cmds.add(c + (a == null ? "" : " " + a[0])); return true; } IBinder b = in.readStrongBinder(); int code = in.readInt();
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

    boolean shown(String s) { return q(s).isShown(); }
    /** Параметры двух известных адаптеров. */
    @Test public void can() throws Exception {
        installAll(); music(); FakeMs m = bus(); can.now.put(1000, 2621491); open();
        assertFalse(shown("Температура двигателя")); assertEquals("слушаем только нужное", 9, can.cb.size());
        can.push(45, 92); can.push(6, 34); can.push(12, 2150); can.push(11, 8420); can.push(7, 1405); can.push(8, 23817); can.push(21, 3); settle();
        assertEquals("92", ((TextView) ((ViewGroup) q("Температура двигателя")).getChildAt(0)).getText().toString()); assertTrue(shown("Топливо")); q("об/мин");
        assertEquals("84", ((TextView) ((ViewGroup) q("Скорость")).getChildAt(0)).getText().toString()); phone(); shot("17-can");
        tap("Напряжение"); assertTrue(can.cb.size() > 200); shot("12-bus"); tap("Закрыть"); assertEquals(9, can.cb.size()); assertTrue(m.cb.containsKey(4));
        can.push(45, 65536 - 12); settle(); assertEquals("-12", ((TextView) ((ViewGroup) q("Температура двигателя")).getChildAt(0)).getText().toString());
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
        bt.push(9, 3); bt.push(8, null, "1", "89170000001"); settle(); q("Мама\nНабор номера"); shot("14-dial");
        assertFalse(q("Ответить").isShown()); bt.push(9, 5); wait(1100); assertTrue(((TextView) act.getWindow().getDecorView().findViewWithTag("phoneNote")).getText().toString().startsWith("Мама\nРазговор 0:0"));
        tap("Завершить"); assertEquals("10", bt.cmds.get(1)); bt.push(9, 2); wait(100); assertEquals("Позвонить: Мама", line(0)); assertEquals(6, l.getAdapter().getCount());
        bt.push(9, 4); bt.push(8, null, "1", "+79170000003"); settle(); q("Шиномонтаж\nВходящий вызов"); assertTrue(q("Ответить").isShown()); shot("15-ring"); tap("Ответить"); assertEquals("9", bt.cmds.get(2));
        bt.push(9, 2); wait(100); assertEquals("Позвонить: Шиномонтаж", line(0));
        // Прошивка без отдельных списков: журнал остаётся прежним, один раз спрашиваем книгу.
        bt.cmds.clear(); wait(5100); wait(12100); wait(12100); wait(12100); wait(20100); assertEquals(java.util.Arrays.asList("35", "36", "37", "26"), bt.cmds); assertEquals(7, l.getAdapter().getCount());
        bt.push(9, 0); settle(); q("Не подключён по Bluetooth"); assertFalse(l.isShown());
        bt.push(7, null, "Другой"); bt.push(9, 2); settle(); assertFalse("чужой журнал не показываем", l.isShown());
        ctl.pause(); ctl.stop(); ctl.destroy(); assertTrue(bt.cb.isEmpty());
        assertEquals("84950000000", Phone.clean("8 (495) 000-00-00")); assertEquals("+4915112345678", Phone.clean("+49 151 12345678")); assertEquals("112", Phone.clean("112"));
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

    /** Карта встаёт ровно на карточку, прячется под списками и чужими приложениями и возвращается. */
    @Test public void pip() throws Exception {
        FakeSys f = new FakeSys(); Sys.get = f; f.props.put("sys.lsec.pip_rect", "822 126 1966 814"); f.props.put("persist.launcher.packagename", "ru.yandex.yandexnavi");
        installAll(); music(); bus().now.put(4, 0); shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        open(); wait(600);
        assertEquals("ru.airat.vestahome", f.props.get("persist.lsec.launcher"));
        Intent i = next(); assertEquals("ru.yandex.yandexnavi", i.getComponent().getPackageName()); assertTrue(i.getBooleanExtra("force_pip", false));
        View card = q("Карточка навигатора"); int[] at = new int[2]; card.getLocationOnScreen(at);
        assertEquals(at[0] + " " + at[1] + " " + (at[0] + card.getWidth()) + " " + (at[1] + card.getHeight()), f.props.get("sys.lsec.pip_rect"));
        assertEquals("старое окно закрыто один раз", java.util.Arrays.asList("stop ru.yandex.yandexnavi"), f.log);
        wait(2000); assertTrue(f.vis); assertNull("не открывать повторно", next());
        phone(); fix(84); shot("0-home");
        tap("Приложения"); assertFalse(f.vis); wait(1500); assertFalse("карта не лезет на список", f.vis); assertNull(next());
        act.onBackPressed(); wait(600); assertTrue(f.vis); assertTrue(next().getBooleanExtra("force_pip", false));
        tap("YouTube"); assertFalse(f.vis); assertEquals("com.google.android.youtube", next().getComponent().getPackageName());
        ctl.pause(); ctl.stop(); ctl.start(); ctl.resume(); wait(600); assertTrue(f.vis); next();
        tap("Навигация"); i = next(); assertFalse("на весь экран", i.hasExtra("force_pip")); ctl.pause(); ctl.resume(); wait(600); next();
        assertEquals("место не менялось", 1, f.log.size());
        tap("Настройки"); shot("4-settings"); tap("Вернуть штатную оболочку"); assertEquals("com.android.launcher8", f.home.getPackageName());
        act.onBackPressed(); tap("Настройки"); tap("Навигатор на главном экране"); assertFalse(f.vis); act.onBackPressed(); wait(2000); assertFalse(f.vis); assertNull(next());
    }

    @Test public void pipFails() throws Exception {
        FakeSys f = new FakeSys(); Sys.get = f; f.broken = true; installAll(); shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION); open(); wait(600); assertNotNull(next()); wait(4000); assertNotNull("одна повторная попытка", next()); assertNull(next());
        q("Карта не открылась. Перезагрузите магнитолу и попробуйте ещё раз"); shot("11-map-failed");
    }

    /** Свет фар переключает вид, напряжение показывается с поправкой, без данных стоят прочерки. */
    @Test public void car() throws Exception {
        SystemClock.setCurrentTimeMillis(java.sql.Timestamp.valueOf("2026-06-13 09:26:00").getTime());
        FakeMs m = bus(); installAll(); music(); shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION); open();
        assertEquals("14,2", ((TextView) ((ViewGroup) q("Напряжение")).getChildAt(0)).getText().toString());
        int day = ((TextView) q("км/ч")).getCurrentTextColor();
        m.push(4, 1); wait(100); int night = ((TextView) q("км/ч")).getCurrentTextColor(); assertNotEquals("первое сообщение о свете действует сразу", day, night);
        m.push(4, 0); wait(300); assertEquals("моргание не дёргает экран", night, ((TextView) q("км/ч")).getCurrentTextColor()); m.push(4, 1); wait(2000); assertEquals(night, ((TextView) q("км/ч")).getCurrentTextColor());
        m.push(4, 0); wait(2000); assertEquals(day, ((TextView) q("км/ч")).getCurrentTextColor());
        app.getSharedPreferences("home", 0).edit().putString("night", "off").commit(); m.push(4, 1); wait(2000); assertEquals("ручной выбор главнее", day, ((TextView) q("км/ч")).getCurrentTextColor());
        for (int k = 0; k < 121; k++) { fix(60); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); }
        assertEquals("2,0", ((TextView) ((ViewGroup) q("Путь за поездку")).getChildAt(0)).getText().toString());
        assertEquals("0:02", ((TextView) ((ViewGroup) q("Время в пути")).getChildAt(0)).getText().toString());
        tap("Напряжение"); q("Данные машины"); shot("12-bus"); assertTrue(m.cb.size() > 100);
        tap("Закрыть"); tap("Путь за поездку"); tap("Начать заново"); assertEquals("0,0", ((TextView) ((ViewGroup) q("Путь за поездку")).getChildAt(0)).getText().toString());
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
        ((ViewGroup) ((ViewGroup) act.findViewById(android.R.id.content)).getChildAt(0)).getChildAt(1).setPadding(0, 64, 0, 0);
        settle(); shot("8-bar");
    }

    @Test public void sun() {
        long noon = 1781341200000L; // 13.06.2026 09:00 UTC
        assertTrue(Sun.altitude(noon, 55.75, 37.62) > 50);
        assertTrue(Sun.isDark(noon + 12 * 3600_000L, 55.75, 37.62, true));
       
    }
}
