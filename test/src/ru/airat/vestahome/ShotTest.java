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
        installAll(); music();
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        open(); fix(84);
        shot("1-home-day");
        assertNull(byText(act.getWindow().getDecorView(), "Радио"));
        tap("Навигация"); assertEquals("ru.yandex.yandexnavi", launched());
        tap("Телефон"); assertEquals("com.syu.bt", launched());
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
        tap("Ночной вид"); assertTrue(app.getSharedPreferences("home", 0).getString("night", "").matches("on|auto"));
        tap("Ночной вид");
        tap("Навигатор на весь экран"); assertEquals("ru.yandex.yandexnavi", launched());
        tap("Сменить плеер"); q("Кнопка «Плеер»: выберите приложение"); tap("Закрыть");
        tap("Настройки"); shot("4-settings");
        tap("Главный экран по умолчанию"); assertEquals(Settings.ACTION_HOME_SETTINGS, launched());
    }

    @Test public void firstRun() throws Exception {
        open(); shot("5-first-run");
        q("Нажмите, чтобы показать трек"); 
        tap("Музыка"); assertEquals("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", launched());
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
        tap("Карта на этом месте"); q("Карта на главном экране"); shot("11-window-help");
        q("Включить карту"); tap("Для разработчиков"); assertEquals(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, launched());
    }

    /** Свободные окна разрешены: Навигатор ставится ровно на карточку, а при неудаче больше не открывается сам. */
    @Test public void window() throws Exception {
        installAll(); Settings.Global.putInt(app.getContentResolver(), "enable_freeform_support", 1);
        open(); while (launched() != null);
        ctl.pause(); ctl.resume(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        org.robolectric.shadows.ShadowActivity.IntentForResult f = shadowOf(act).getNextStartedActivityForResult();
        assertEquals("ru.yandex.yandexnavi", f.intent.getComponent().getPackageName());
        assertEquals(5, f.options.getInt("android.activity.windowingMode"));
        View card = q("Карточка навигатора"); int[] at = new int[2]; card.getLocationOnScreen(at);
        assertEquals(new Rect(at[0], at[1], at[0] + card.getWidth(), at[1] + card.getHeight()), f.options.getParcelable("android:activity.launchBounds"));
        while (launched() != null);
        tap("Приложения"); ctl.pause(); ctl.resume(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        assertNull("окно не должно закрывать список", launched());
        act.onBackPressed(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); assertEquals("ru.yandex.yandexnavi", launched());
        while (launched() != null);
        ctl.pause(); ctl.stop(); ctl.start(); ctl.resume(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        assertNull("после неудачи окно не открываем", launched());
    }

    /** Поддельный adbd: проверяет подпись присланным ключом, спрашивает разрешение и хранит параметры. */
    static class FakeAdbd extends Thread {
        final java.net.ServerSocket ss; final java.util.Map<String, String> set = new java.util.HashMap<>(); java.security.PublicKey known; int prompts; boolean deny; volatile Throwable err;
        FakeAdbd() throws IOException { ss = new java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1")); setDaemon(true); start(); }
        java.nio.ByteBuffer rd(DataInputStream i, int[] h) throws IOException { byte[] b = new byte[24]; i.readFully(b); java.nio.ByteBuffer x = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN); for (int k = 0; k < 6; k++) h[k] = x.getInt(); byte[] d = new byte[h[3]]; i.readFully(d); int s = 0; for (byte q : d) s += q & 255; if (s != h[4] || h[5] != ~h[0]) throw new IOException("bad packet"); return java.nio.ByteBuffer.wrap(d).order(java.nio.ByteOrder.LITTLE_ENDIAN); }
        void wr(OutputStream o, String c, int a, int b, byte[] d) throws IOException { java.nio.ByteBuffer x = java.nio.ByteBuffer.allocate(24 + d.length).order(java.nio.ByteOrder.LITTLE_ENDIAN); int cc = java.nio.ByteBuffer.wrap(c.getBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(); x.putInt(cc).putInt(a).putInt(b).putInt(d.length).putInt(0).putInt(~cc).put(d); o.write(x.array()); }
        static java.math.BigInteger le(java.nio.ByteBuffer b) { byte[] x = new byte[257]; for (int i = 256; i > 0; i--) x[i] = b.get(); return new java.math.BigInteger(x); }
        @Override public void run() { while (true) try (java.net.Socket s = ss.accept()) { serve(s); } catch (EOFException e) { } catch (Throwable e) { err = e; } }
        void serve(java.net.Socket s) throws Exception {
            DataInputStream i = new DataInputStream(s.getInputStream()); OutputStream o = s.getOutputStream(); int[] h = new int[6]; byte[] tok = new byte[20]; new java.util.Random(7).nextBytes(tok);
            rd(i, h); wr(o, "AUTH", 1, 0, tok);
            byte[] sig = rd(i, h).array(); boolean ok = false;
            if (known != null) { java.security.Signature v = java.security.Signature.getInstance("NONEwithRSA"); v.initVerify(known); byte[] di = new byte[35]; System.arraycopy(new byte[]{0x30,0x21,0x30,9,6,5,0x2b,0x0e,3,2,0x1a,5,0,4,0x14}, 0, di, 0, 15); System.arraycopy(tok, 0, di, 15, 20); v.update(di); ok = v.verify(sig); if (!ok) throw new Exception("bad signature"); }
            if (!ok) { wr(o, "AUTH", 1, 0, tok); String pk = new String(rd(i, h).array()); if (h[1] != 3) throw new Exception("no key"); prompts++; if (deny) return;
                java.nio.ByteBuffer k = java.nio.ByteBuffer.wrap(java.util.Base64.getDecoder().decode(pk.split(" ")[0])).order(java.nio.ByteOrder.LITTLE_ENDIAN); k.getInt(); k.getInt(); java.math.BigInteger n = le(k); le(k);
                known = java.security.KeyFactory.getInstance("RSA").generatePublic(new java.security.spec.RSAPublicKeySpec(n, java.math.BigInteger.valueOf(k.getInt()))); }
            wr(o, "CNXN", 0x01000000, 4096, "device::\0".getBytes());
            while (true) { String c = new String(rd(i, h).array()).trim(); if (h[0] != 0x4e45504f) continue; int id = h[1]; wr(o, "OKAY", 9, id, new byte[0]); String[] w = c.split(" "); String r = "";
                if (w[1].equals("put")) set.put(w[3], w[4]); else r = set.get(w[3]) + "\n";
                if (!r.isEmpty()) { wr(o, "WRTE", 9, id, r.getBytes()); rd(i, h); } wr(o, "CLSE", 9, id, new byte[0]); }
        }
    }

    @Test public void adb() throws Exception {
        android.content.SharedPreferences p = app.getSharedPreferences("home", 0); NavWindow w = new NavWindow(app, p); FakeAdbd d = new FakeAdbd();
        d.deny = true; try { w.enable(d.ss.getLocalPort()); fail(); } catch (Adb.Denied e) { }
        d.deny = false; w.enable(d.ss.getLocalPort()); w.enable(d.ss.getLocalPort());
        assertNull(d.err); assertEquals("ключ должен запомниться", 2, d.prompts);
        assertEquals("1", d.set.get("enable_freeform_support")); assertEquals("1", d.set.get("force_resizable_activities"));
        Settings.Global.putInt(app.getContentResolver(), "enable_freeform_support", 1);
        assertTrue(w.needsReboot()); assertFalse(w.active());
        Settings.Global.putInt(app.getContentResolver(), Settings.Global.BOOT_COUNT, 5); assertTrue(w.active());
        int free; try (java.net.ServerSocket x = new java.net.ServerSocket(0)) { free = x.getLocalPort(); }
        try { w.enable(free); fail(); } catch (Adb.Closed e) { }
        // Формат ключа сверяем с настоящим adb.
        String pem = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/tmp/dl/k"))).replaceAll("-----[^-]+-----|\\s", "");
        java.security.interfaces.RSAPrivateKey k = (java.security.interfaces.RSAPrivateKey) java.security.KeyFactory.getInstance("RSA").generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(java.util.Base64.getDecoder().decode(pem)));
        assertEquals(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/tmp/dl/k.pub"))).split(" ")[0].trim(), Adb.publicKey(k));
    }

    /** Кнопка в приложении: порт отладки закрыт, показываем понятную причину. */
    @Test public void enableRefused() throws Exception {
        installAll(); music(); open(); tap("Карта на этом месте"); tap("Включить карту");
        for (int i = 0; i < 20 && byText(act.getWindow().getDecorView(), "Карта не включилась") == null; i++) settle();
        q("Карта не включилась"); shot("12-enable-failed"); q("Попробовать ещё раз");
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
