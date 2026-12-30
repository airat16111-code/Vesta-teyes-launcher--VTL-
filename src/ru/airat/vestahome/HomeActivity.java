package ru.airat.vestahome;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class HomeActivity extends Activity implements Player.Listener, Gps.Listener, Car.Listener, Phone.Listener {
    private static final int FAV_COUNT = 5;
    static final int STRIP = 74;
    private static final Locale RU = new Locale("ru");

    private final Handler h = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private Apps apps;
    private Player player;
    private Gps gps;
    private Car car;
    private Phone phone;
    private Ui ui;

    private TapLayout root;
    private FrameLayout content, overlay;
    private int builtW, builtH;
    private boolean resumed, narrow, loading, reload, openingFull, mapFailed, mapLoading, mapWarm, lifted, wasCall;
    private int tries, ticks;

    private ImageView art, playBtn, turn;
    private TextView title, artist, clock, phoneHead, phoneNote, navBig, navText, eta, left, time;
    private android.widget.ListView callList;
    private LinearLayout callPane, side, navBody;
    private TextView callWho, callState;
    private Strip strip, sample;
    private Loader playLoader, navLoader;
    private ValueAnimator lift;
    private CallKeys cardKeys, barKeys;
    private View artShade;
    private LinearLayout favRow, navFacts, navButtons;
    private FrameLayout navFrame;
    private NavWindow navWindow;
    private NavMask mask;
    private StockCall stockCall;
    private CallBar callBar;
    private final Curtain curtain = new Curtain();
    private boolean hiddenOpen;     // плеер открыт за снимком главного экрана
    private TextView busText;
    private WheelKeys wheel;
    private Trip ride;
    private Bitmap shownArt;

    private interface Pick { void on(Apps.App a); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("home", MODE_PRIVATE);
        apps = new Apps(this, prefs);
        player = new Player(this, this);
        gps = new Gps(this, prefs, this);
        navWindow = new NavWindow(this, prefs);
        navWindow.cleanup();
        mask = new NavMask(this);
        stockCall = new StockCall(this);
        callBar = new CallBar(this);
        apps.onLaunch = new Runnable() { @Override public void run() { hideMap(); } };
        car = new Car(this, this);
        wheel = new WheelKeys(this, new Runnable() { @Override public void run() { onCar(); } });
        car.wheel = wheel;
        car.start();
        ride = new Trip(prefs, car, gps);
        ride.start();
        phone = new Phone(this, this);
        phone.start();
        player.bind(playerPkg());
        if (Sys.get.system()) Sys.get.prop(Sys.LAUNCHER, getPackageName());

        // Флаг окна нужен вместе с флагами вида: он действует и тогда, когда фокус у карты Навигатора.
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        fullscreen();
        root = new TapLayout(this);
        content = new FrameLayout(this);
        root.addView(content, match());
        setContentView(root);
        // Если прошивка всё же оставит свою строку или кнопки, под них остаётся место.
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                content.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                        in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
                return in;
            }
        });
        content.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int bt, int ol, int ot, int or, int ob) {
                final int w = r - l - v.getPaddingLeft() - v.getPaddingRight();
                final int hh = bt - t - v.getPaddingTop() - v.getPaddingBottom();
                if (w > 0 && hh > 0 && (w != builtW || hh != builtH)) {
                    builtW = w;
                    builtH = hh;
                    h.post(new Runnable() { @Override public void run() { build(); } });
                }
            }
        });

        IntentFilter f = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(packages, f);
        registerReceiver(pipDied, new IntentFilter("com.lsec.pipdie"));

        if (!gps.allowed() && !prefs.getBoolean("askedGps", false)) {
            prefs.edit().putBoolean("askedGps", true).apply();
            askGps();
        }
    }

    /** Весь экран наш. Строка состояния выезжает на время, если провести пальцем от верхнего края. */
    private void fullscreen() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        wheel.screen(e);
        return super.dispatchKeyEvent(e);
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) fullscreen();
    }

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { loadApps(); }
    };

    private final BroadcastReceiver pipDied = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (navWindow.expected()) return;       // закрыли сами, он уже запускается заново
            navWindow.died();
            mask.hide();
            mapLoading = mapWarm = false;
            showRoute();
        }
    };

    @Override protected void onDestroy() {
        unregisterReceiver(packages);
        unregisterReceiver(pipDied);
        wheel.watch(false);
        ride.stop();
        car.stop();
        phone.stop();
        gps.stop();
        player.stop();
        h.removeCallbacksAndMessages(null);
        mask.hide();
        callBar.hide();
        curtain.hide();
        super.onDestroy();
    }

    @Override protected void onStart() {
        super.onStart();
        player.start();
        gps.start();
        MediaAccess.onRoute = new Runnable() { @Override public void run() { showRoute(); } };
        h.post(tick);
    }

    @Override protected void onStop() {
        h.removeCallbacks(tick);
        if (!hiddenOpen) player.stop();     // иначе не дождёмся звука от плеера
        if (!Sys.get.system()) gps.stop();
        MediaAccess.onRoute = null;
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        openingFull = false;
        h.removeCallbacks(leave);
        placeNavigator();
        stockPanel();
        bar.run();
        if (hiddenOpen) h.postDelayed(uncover, 800);      // за это время уйдут строка состояния и кнопки Android
    }

    @Override protected void onPause() {
        resumed = false;
        h.removeCallbacks(navigator);
        h.removeCallbacks(checkMap);
        h.removeCallbacks(revealMap);
        stockPanel();
        if (phone.inCall()) h.postDelayed(bar, 400);
        // Иначе карта останется поверх открытого приложения.
        if (openingFull) mask.hide(); else if (!hiddenOpen) hideMap();
        leave.run();
        super.onPause();
    }

    /** Если вместо нас открыли другую оболочку, даже не сразу, а через приложение, отдаём ей окно Навигатора. */
    private final Runnable leave = new Runnable() {
        @Override public void run() {
            h.removeCallbacks(this);
            if (resumed || !navWindow.ours()) return;
            if (Sys.get.otherHome(HomeActivity.this)) {
                mask.hide();
                navWindow.release();
                mapWarm = false;
            } else h.postDelayed(this, 1000);
        }
    };

    /** Ставит окно Навигатора на карточку, когда экран уже разложен. */
    private void placeNavigator() {
        h.removeCallbacks(navigator);
        tries = settling = 0;
        if (navWindow.active() && !navWindow.visible()) {
            mapLoading = true;
            showRoute();
        }
        h.postDelayed(navigator, 500);
    }

    private final Runnable navigator = new Runnable() {
        @Override public void run() {
            Apps.App a = apps.slot(Apps.NAV);
            if (!resumed || navFrame == null || navFrame.getWidth() == 0 || overlay != null || a == null || !navWindow.active()) return;
            // Пока уходят снимок экрана или строка состояния, место карточки ещё сдвинуто. Поставить по нему окно
            // значит перезапустить Навигатор.
            boolean moving = content.getPaddingTop() > 0 || content.getPaddingBottom() > 0;
            if (hiddenOpen || moving && settling++ < 10) { h.postDelayed(this, 300); return; }
            Rect card = place(navFrame), r = raised(card);
            boolean stays = navWindow.stays(a, r), ready = stays && !mask.covering();
            if (navWindow.visible() && !stays) mapWarm = false;
            if (!ready && !mask.covering()) coveredAt = SystemClock.uptimeMillis();
            mask.show(card, ui, dimMap(), !ready, card.top - r.top);
            mask.cap(new Rect(r.left, r.top, r.right, card.top), top);
            navWindow.show(apps, a, r);
            h.removeCallbacks(revealMap);
            seen = 0;
            if (!ready) h.postDelayed(revealMap, 500);
            h.removeCallbacks(checkMap);
            h.postDelayed(checkMap, 1500);
        }
    };

    /** Окно карты выше карточки: пустое место, которое Навигатор оставляет сверху, уходит под строку показателей. */
    private Rect raised(Rect card) {
        return new Rect(card.left, Math.max(0, card.top - ui.px(mapUp())), card.right, card.bottom);
    }

    private int mapUp() { return prefs.getInt("mapUp", 37); }

    private final NavMask.Top top = new NavMask.Top() {
        @Override public void draw(android.graphics.Canvas g) {
            root.getBackground().draw(g);
            Rect r = place(strip);
            g.translate(r.left, r.top);
            strip.draw(g);
        }
        @Override public void touch(android.view.MotionEvent e) { root.dispatchTouchEvent(e); }
    };

    private static final int UP_STEP = 6;
    private View tuner;

    /** Подгонка высоты прямо при живой карте: кнопки стоят на месте музыки и телефона. */
    private void showTuner() {
        closeOverlay();
        closeTuner();
        LinearLayout l = ui.col();
        l.setClickable(true);
        l.setBackground(ui.panelBg());
        l.setPadding(ui.px(Ui.GAP), ui.px(Ui.PAD), ui.px(Ui.GAP), ui.px(Ui.GAP));
        final TextView now = ui.text("", Ui.L, ui.text, ui.medium());
        now.setGravity(Gravity.CENTER);
        l.addView(now, wide());
        TextView hint = ui.text("Поднимайте, пока плашки Навигатора не встанут у верхнего края карты", Ui.S, ui.dim, ui.regular());
        hint.setSingleLine(false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, ui.px(16), 0, 0);
        l.addView(hint, wide());
        final Runnable text = new Runnable() { @Override public void run() { set(now, "Карта поднята на " + mapUp()); } };
        for (final int step : new int[]{UP_STEP, -UP_STEP, 0}) {
            TextView t = ui.text(step > 0 ? "Выше" : step < 0 ? "Ниже" : "Готово", Ui.L, ui.text, ui.medium());
            t.setGravity(Gravity.CENTER);
            t.setBackground(ui.button(ui.pressed, 0, Ui.R));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (step == 0) { closeTuner(); return; }
                    prefs.edit().putInt("mapUp", Math.max(0, Math.min(STRIP, mapUp() + step))).apply();
                    text.run();
                    moveMap();
                }
            });
            LinearLayout.LayoutParams p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
            p.topMargin = ui.px(Ui.GAP);
            l.addView(t, p);
        }
        text.run();
        Rect r = place(side), in = place(root);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(r.width(), r.height());
        p.leftMargin = r.left - in.left;
        p.topMargin = r.top - in.top;
        root.addView(l, p);
        tuner = l;
    }

    private void closeTuner() {
        if (tuner == null) return;
        root.removeView(tuner);
        tuner = null;
        // Прошивка не сдвинула окно на ходу: новое место начнёт действовать после перезапуска Навигатора.
        placeNavigator();
    }

    private void moveMap() {
        if (navFrame == null || !navWindow.visible()) return;
        Rect card = place(navFrame), r = raised(card);
        if (!navWindow.move(r)) return;
        mask.show(card, ui, dimMap(), mask.covering(), card.top - r.top);
        mask.cap(new Rect(r.left, r.top, r.right, card.top), top);
    }

    /** Первый запуск после включения прошивка иногда пропускает, тогда пробуем ещё раз. */
    private final Runnable checkMap = new Runnable() {
        @Override public void run() {
            if (!resumed || overlay != null || !navWindow.active()) return;
            boolean ok = navWindow.visible();
            if (!ok && tries++ < 1) { navigator.run(); return; }
            mapFailed = !ok;
            mapLoading = false;
            if (!ok) {
                h.removeCallbacks(revealMap);
                mask.hide();
            }
            showRoute();
        }
    };

    private static final long LOOK = 500, BLIND = 9000, BLIND_WARM = 500, TOO_LONG = 20000;
    private long coveredAt;     // когда карту закрыла загрузка
    private int seen, settling;

    /** Загрузка держится, пока под ней заставка Навигатора, и ещё немного, чтобы дорисовались его кнопки. */
    private final Runnable revealMap = new Runnable() {
        @Override public void run() {
            if (!navWindow.visible()) { h.postDelayed(this, LOOK); return; }     // не откроется вовсе: маску уберёт checkMap
            long t = SystemClock.uptimeMillis() - coveredAt;
            int look = mask.look();
            seen = look == 1 ? seen + 1 : 0;
            boolean done = look < 0 ? t >= (mapWarm ? BLIND_WARM : BLIND) : seen >= (mapWarm ? 2 : 4);
            if (!done && t < TOO_LONG) { h.postDelayed(this, LOOK); return; }
            mapWarm = true;
            mask.reveal();
        }
    };

    private void hideMap() {
        h.removeCallbacks(revealMap);
        mask.hide();
        navWindow.hide();
    }

    /** Насколько затемнять карту, от 0 до 255. Ночью чуть сильнее. */
    private int dimMap() {
        int level = prefs.getInt("mapDim", 1);
        return level == 0 ? 0 : (level == 1 ? 64 : 105) + (ui.night ? 26 : 0);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        closeOverlay();
    }

    @Override public void onBackPressed() {
        if (tuner != null) closeTuner(); else closeOverlay();     // с главного экрана уходить некуда
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (ui != null && ui.night != isNight()) build();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        gps.start();
        onGps();
        if (code != 2) return;
        phone.readPeople();
        phone.refresh();
    }

    private void askGps() {
        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            h.postDelayed(this, 1000);
            if (ui == null) return;
            if (ui.night != isNight() && overlay == null) { build(); return; }
            showTime();
            onGps();
            if (phone.inCall()) onPhone();
            if (++ticks % 10 == 0) stockPanel();
        }
    };

    private boolean isNight() {
        String m = prefs.getString("night", "auto");
        return m.equals("auto") ? autoNight() : m.equals("sun") ? isDark() : m.equals("on");
    }

    /** Вместе с ближним светом, как подсветка у штатной оболочки. Пока магнитола молчит о свете, по закату. */
    private boolean autoNight() {
        return car.lights < 0 ? isDark() : car.lights == 1;
    }

    private boolean isDark() {
        return Sun.isDark(System.currentTimeMillis(), gps.lat, gps.lon, gps.known);
    }

    // ---------- главный экран ----------

    private void build() {
        if (builtW == 0) return;
        closeOverlay();
        narrow = builtW < builtH * 1.25f;    // половина экрана в режиме двух приложений
        ui = new Ui(this, Math.min(builtW / (narrow ? 1000f : 2000f), (builtH + content.getPaddingTop()) / 1200f), isNight());
        root.reach = ui.px(60);
        root.wobble = ui.px(30);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ui.bgTop, ui.bgBottom}));
        content.removeAllViews();
        if (tuner != null) { root.removeView(tuner); tuner = null; }
        if (lift != null) lift.cancel();
        lift = null;
        lifted = false;
        phoneHead = null;
        navFrame = null;
        shownArt = null;

        LinearLayout page = ui.row();
        page.setGravity(Gravity.FILL_VERTICAL);
        int railW = ui.px(Ui.GAP + (narrow ? 120 : 150));
        page.addView(rail(), Ui.lp(railW, ViewGroup.LayoutParams.MATCH_PARENT, 0));

        LinearLayout main = ui.col();
        main.setPadding(ui.px(Ui.GAP), 0, ui.px(Ui.GAP), ui.px(Ui.GAP));
        strip = new Strip(ui, readings, false);
        strip.show(Strip.load(prefs));
        main.addView(strip, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(STRIP), 0));

        // Карта занимает всё, что можно: слева узкий столбец с музыкой и телефоном, под картой один ряд приложений.
        side = ui.col();
        LinearLayout wide = ui.col();
        side.addView(musicCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout lower = narrow ? side : wide;
        side.addView(ui.gap(1, 24));
        if (!narrow) {
            side.addView(phoneCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(440), 0));
            wide.addView(navCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            wide.addView(ui.gap(1, 24));
        }
        lower.addView(appsCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(200), 0));
        LinearLayout cards = ui.row();
        cards.addView(side, narrow ? Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1) : Ui.lp(ui.px(500), ViewGroup.LayoutParams.MATCH_PARENT, 0));
        if (!narrow) {
            cards.addView(ui.gap(24, 1));
            cards.addView(wide, Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        main.addView(cards, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        page.addView(main, Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        content.addView(page, match());

        showFavourites();
        showTime();
        onPlayer();
        onGps();
        onCar();
        loadApps();
    }

    /** Левая полоса как у Teyes: часы, телефон, настройки, приложения и навигация внизу. */
    private View rail() {
        int gap = ui.px(Ui.GAP);
        LinearLayout r = ui.col();
        // Карточка отступает от края экрана, а кнопки ловят нажатие до самого края.
        r.setBackground(new InsetDrawable(ui.railBg(), gap, gap, 0, gap));
        r.setPadding(0, gap, 0, 0);
        r.setGravity(Gravity.CENTER_HORIZONTAL);
        clock = ui.text("", Ui.L, ui.text, ui.regular());
        clock.setEllipsize(null);
        clock.setGravity(Gravity.CENTER);
        clock.setPadding(gap, 0, 0, 0);
        r.addView(clock, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(content.getPaddingTop() == 0 ? 140 : 110), 0));
        View tel = railButton(r, R.drawable.ic_bt_phone, "Bluetooth-телефон", 92);
        slotButton(tel, "Bluetooth-телефон", Apps.PHONE);
        tel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openPhone(); }
        });
        railButton(r, R.drawable.ic_settings, "Настройки", 82).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSettings(); }
        });
        railButton(r, R.drawable.ic_apps, "Приложения", 82).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showApps(); }
        });
        FrameLayout nav = new FrameLayout(this);
        nav.setContentDescription("Навигация");
        nav.setBackground(new InsetDrawable(new NavTile(ui), gap, 0, 0, gap));
        nav.setClickable(true);
        nav.setFocusable(true);
        ImageView i = ui.icon(R.drawable.ic_nav, 88, ui.text);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ui.px(88), ui.px(88), Gravity.CENTER);
        p.topMargin = ui.px(26);
        nav.addView(i, p);
        slotButton(nav, "Навигация", Apps.NAV);
        nav.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openNavigator(); }
        });
        r.addView(nav, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(224), 0));
        return r;
    }

    private View railButton(LinearLayout r, int icon, String label, float size) {
        LinearLayout b = ui.col();
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(label);
        int in = ui.px(8);
        b.setBackground(new InsetDrawable(ui.button(0, 0, Ui.R), ui.px(Ui.GAP) + in, in, in, in));
        b.setClickable(true);
        b.setFocusable(true);
        b.addView(ui.icon(icon, size, ui.text));
        r.addView(b, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return b;
    }

    /** Короткое нажатие открывает приложение, долгое меняет его. */
    private void slotButton(View b, final String label, final String key) {
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Apps.App a = apps.slot(key);
                if (a != null) {
                    if (!apps.launch(a)) toast("Не удалось открыть «" + a.label + "»");
                } else {
                    pickSlot(label, key, true);
                }
            }
        });
        b.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { pickSlot(label, key, false); return true; }
        });
    }

    private void pickSlot(String label, final String key, final boolean open) {
        showGrid("Кнопка «" + label + "»: выберите приложение", new Pick() {
            @Override public void on(Apps.App a) {
                apps.assign(key, a);
                closeOverlay();
                player.bind(playerPkg());
                onPlayer();
                showRoute();
                if (open) apps.launch(a);
            }
        });
    }

    private View musicCard() {
        FrameLayout card = new FrameLayout(this);
        card.setBackground(ui.panelBg());
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openPlayer(); }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { pickSlot("Плеер", Apps.MUSIC, false); return true; }
        });

        final android.graphics.Path corners = new android.graphics.Path();
        art = new ImageView(this) {
            @Override protected void onDraw(android.graphics.Canvas g) {
                corners.reset();
                corners.addRoundRect(0, 0, getWidth(), getHeight(), ui.px(Ui.R), ui.px(Ui.R), android.graphics.Path.Direction.CW);
                g.clipPath(corners);
                super.onDraw(g);
            }
        };
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(art, match());
        artShade = new View(this);
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(ui.bgBottom & 0xFFFFFF) | 0xC8000000, (ui.bgBottom & 0xFFFFFF) | 0x50000000, (ui.bgBottom & 0xFFFFFF) | 0xD8000000});
        shade.setCornerRadius(ui.px(Ui.R));
        artShade.setBackground(shade);
        card.addView(artShade, match());

        LinearLayout body = ui.col();
        body.setPadding(ui.px(Ui.PAD), ui.px(32), ui.px(Ui.GAP), 0);
        title = ui.text("", Ui.L, ui.text, ui.medium());
        body.addView(title, wide());
        body.addView(ui.gap(1, 8));
        artist = ui.text("", Ui.M, ui.dim, ui.regular());
        artist.setSingleLine(false);
        artist.setMaxLines(2);
        body.addView(artist, wide());

        body.addView(new View(this), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        card.addView(body, match());

        // Кнопки делят нижнюю часть карточки без зазоров до самых краёв, чтобы попадать не глядя.
        LinearLayout keys = ui.row();
        mediaKey(keys, R.drawable.ic_prev, "Предыдущий трек", 73, new Runnable() { @Override public void run() { player.prev(); } });
        playBtn = mediaKey(keys, R.drawable.ic_play, "Играть или пауза", 90, new Runnable() { @Override public void run() { player.toggle(); } });
        mediaKey(keys, R.drawable.ic_next, "Следующий трек", 73, new Runnable() { @Override public void run() { player.next(); } });
        card.addView(keys, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(270), Gravity.BOTTOM));
        return card;
    }

    /** Нажимается вся треть карточки; круг у средней кнопки только рисунок. */
    private ImageView mediaKey(LinearLayout row, int icon, String label, float size, final Runnable run) {
        FrameLayout zone = new FrameLayout(this);
        zone.setContentDescription(label);
        zone.setBackground(ui.button(0, 0, Ui.R));
        zone.setClickable(true);
        zone.setFocusable(true);
        zone.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) {
                if (playerPkg() == null) pickSlot("Плеер", Apps.MUSIC, false); else run.run();
            }
        });
        ImageView v = ui.icon(icon, size, ui.text);
        boolean main = icon == R.drawable.ic_play;
        int side = ui.px(main ? 162 : size), in = main ? (side - ui.px(size)) / 2 : 0;
        v.setPadding(in, in, in, in);
        if (main) v.setBackground(ui.box(0x26FFFFFF, 0, 81));
        zone.addView(v, new FrameLayout.LayoutParams(side, side, Gravity.CENTER));
        if (main) {
            playLoader = new Loader(ui, null, 0, 6);
            zone.addView(playLoader, new FrameLayout.LayoutParams(side, side, Gravity.CENTER));
        }
        row.addView(zone, Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return v;
    }

    private final Strip.Source readings = new Strip.Source() {
        @Override public void read(String key, int view, Strip.Reading r) { reading(key, view, r); }
        @Override public void tap(String key) {
            if (key.equals("trip") || key.equals("time")) showTrip();
            else if (key.equals("clock") || key.equals("date")) showStrip();
            else showBus();
        }
        @Override public void tune() { showStrip(); }
    };

    /** Значение для верхней строки. Без данных остаётся прочерк, а необязательный показатель прячется. */
    private void reading(String key, int view, Strip.Reading r) {
        switch (key) {
            case "speed":
                r.unit = "км/ч";
                r.scale(car.canSpeed(), 0, 180, false);
                if (car.canSpeed() >= 0) r.of(String.valueOf(car.canSpeed()), "км/ч");
                break;
            case "volts":
                float v = car.voltage(prefs.getInt("voltsAdd", 4));
                r.unit = "В";
                r.scale(v, 10, 16, v < 11.5f || v > 15.2f);
                if (v > 0) r.of(String.format(RU, "%.1f", v), "В");
                break;
            case "trip":
                r.unit = "км";
                if (ride.known()) r.of(String.format(RU, ride.km() < 100 ? "%.1f" : "%.0f", ride.km()), "км");
                break;
            case "time":
                r.unit = "в пути";
                if (ride.known()) r.of(ride.minutes() / 60 + String.format(RU, ":%02d", ride.minutes() % 60), "в пути");
                break;
            // Пределы те же, что на приборке: 50 и 130 градусов, пустой и полный бак.
            case "temp":
                r.unit = "°C";
                r.scale(car.engineTemp(), 50, 130, car.engineTemp() >= 115);
                if (car.engineTemp() != 0) r.of(String.valueOf(car.engineTemp()), "°C");
                break;
            case "fuel":
                r.unit = "л";
                r.scale(car.fuel(), 0, 55, car.fuel() <= 6);
                if (car.fuel() != 0) r.of(String.valueOf(car.fuel()), "л");
                break;
            case "rpm":
                r.unit = "об/мин";
                r.scale(car.rpm(), 0, 7000, car.rpm() >= 6000);
                if (car.rpm() != 0) r.of(String.valueOf(car.rpm()), "об/мин");
                break;
            case "range":
                r.unit = "км запас";
                r.scale(car.range(), 0, 700, car.range() < 50);
                if (car.range() > 0) r.of(String.format(RU, "%.0f", car.range()), "км запас");
                break;
            case "use":
                r.unit = "л/100";
                r.scale(car.consumption(), 0, 20, false);
                if (car.consumption() > 0) r.of(String.format(RU, "%.1f", car.consumption()), "л/100");
                break;
            case "odo":
                r.unit = "км пробег";
                if (car.mileage() > 0) r.of(String.valueOf(car.mileage()), "км пробег");
                break;
            case "clock":
                r.of(new SimpleDateFormat(view == 0 ? "HH:mm" : "EE HH:mm", RU).format(new Date()), "");
                break;
            case "date":
                r.of(new SimpleDateFormat(view == 0 ? "EE, d MMMM" : view == 1 ? "d MMMM" : "dd.MM", RU).format(new Date()), "");
                break;
            default:
        }
    }

    private void updateStrip() {
        if (strip != null) strip.update();
        if (sample != null) sample.update();
        mask.refresh();
    }

    /** Настройка верхней строки: сверху живой образец, под ним каждый показатель со своим видом и местом. */
    private void showStrip() {
        LinearLayout page = openOverlay("Верхняя строка");
        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(ui.panelBg());
        sample = new Strip(ui, readings, true);
        // Ширина та же, что на главном экране, чтобы сразу было видно, всё ли помещается.
        frame.addView(sample, new FrameLayout.LayoutParams(strip.getWidth() > 0 ? strip.getWidth() : ViewGroup.LayoutParams.MATCH_PARENT, ui.px(STRIP), Gravity.CENTER));
        page.addView(frame, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(STRIP + 32), 0));
        final TextView fit = ui.text(FITS, Ui.S, ui.dim, ui.regular());
        fit.setPadding(ui.px(8), ui.px(14), 0, ui.px(14));
        page.addView(fit, wide());
        sample.onFit = new Runnable() {
            @Override public void run() {
                if (sample != null) set(fit, sample.lost.isEmpty() ? FITS : "Не помещается: " + sample.lost + ". Уберите лишнее или выберите вид короче");
            }
        };
        android.widget.ScrollView s = new android.widget.ScrollView(this);
        LinearLayout list = ui.col();
        s.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        page.addView(s, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        stripRows(list);
    }

    private static final String FITS = "Выше в списке значит левее в строке. Часы и дата в конце списка встают справа";

    private void stripRows(final LinearLayout list) {
        final List<Strip.Item> items = Strip.load(prefs);
        sample.show(items);
        strip.show(items);
        list.removeAllViews();
        for (int i = 0; i < items.size(); i++) {
            final Strip.Item x = items.get(i);
            final int at = i;
            LinearLayout r = ui.row();
            LinearLayout name = ui.col();
            name.setGravity(Gravity.CENTER_VERTICAL);
            name.setPadding(ui.px(36), 0, ui.px(20), 0);
            name.addView(ui.text(x.name(), Ui.M, x.on ? ui.text : ui.dim, ui.regular()));
            name.addView(ui.gap(1, 6));
            name.addView(ui.text(!x.on ? "Убрано из строки, нажмите, чтобы вернуть" : sample.waits(x.key) ? "Появится, когда машина пришлёт данные" : "Есть в строке, нажмите, чтобы убрать", Ui.S, ui.dim, ui.regular()));
            stripKey(r, name, (x.on ? "Убрать: " : "Показать: ") + x.name(), true, 0, list, new Runnable() {
                @Override public void run() { x.on = !x.on; Strip.save(prefs, items); }
            });
            TextView view = ui.text(x.viewName(), Ui.M, x.on ? ui.text : ui.dim, ui.regular());
            view.setGravity(Gravity.CENTER);
            stripKey(r, view, "Вид: " + x.name(), true, narrow ? 300 : 460, list, new Runnable() {
                @Override public void run() { x.view = (x.view + 1) % x.views().length; Strip.save(prefs, items); }
            });
            for (final int step : new int[]{-1, 1}) {
                final boolean can = at + step >= 0 && at + step < items.size();
                ImageView arrow = ui.icon(R.drawable.ic_up, 150, can ? ui.text : ui.faint);
                arrow.setPadding(ui.px(40), ui.px(33), ui.px(40), ui.px(33));
                if (step > 0) arrow.setRotation(180);
                stripKey(r, arrow, (step < 0 ? "Левее: " : "Правее: ") + x.name(), can, 150, list, new Runnable() {
                    @Override public void run() { java.util.Collections.swap(items, at, at + step); Strip.save(prefs, items); }
                });
            }
            LinearLayout.LayoutParams p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(136), 0);
            p.bottomMargin = ui.px(12);
            list.addView(r, p);
        }
        rowItem(list, "Вернуть обычный вид строки", null, new Runnable() {
            @Override public void run() { Strip.reset(prefs); stripRows(list); }
        });
    }

    private void stripKey(LinearLayout row, View v, String label, boolean on, int width, final LinearLayout list, final Runnable run) {
        v.setContentDescription(label);
        v.setBackground(ui.button(ui.panel, ui.panelEdge, Ui.R));
        v.setFocusable(on);
        if (on) v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) {
                run.run();
                stripRows(list);
            }
        });
        LinearLayout.LayoutParams p = Ui.lp(ui.px(width), ViewGroup.LayoutParams.MATCH_PARENT, width == 0 ? 1 : 0);
        if (row.getChildCount() > 0) p.leftMargin = ui.px(12);
        row.addView(v, p);
    }

    /** Большая карточка целиком отдана Навигатору: поверх неё прошивка ставит живое окно, без него видны подсказки маршрута. */
    private View navCard() {
        navFrame = new FrameLayout(this);
        navFrame.setContentDescription("Карточка навигатора");
        navFrame.setBackground(ui.panelBg());
        // Карту двигают пальцем, поэтому промах мимо неё ничего не открывает. Навигатор на весь экран открывает
        // кнопка в левой полосе. Касания карточка забирает себе, чтобы они не достались соседним кнопкам.
        navFrame.setClickable(true);
        LinearLayout body = ui.col();
        body.setPadding(ui.px(Ui.PAD), ui.px(Ui.PAD), ui.px(Ui.PAD), ui.px(Ui.PAD));
        LinearLayout now = ui.row();
        turn = ui.icon(R.drawable.ic_nav, 190, ui.text);
        now.addView(turn);
        LinearLayout words = ui.col();
        words.setPadding(ui.px(48), 0, 0, 0);
        navBig = ui.text("", Ui.XL, ui.text, ui.medium());
        navText = ui.text("", Ui.M, ui.dim, ui.regular());
        navText.setSingleLine(false);
        navText.setMaxLines(3);
        words.addView(navBig, wide());
        words.addView(ui.gap(1, 14));
        words.addView(navText, wide());
        now.addView(words, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        body.addView(now, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        navFacts = ui.row();
        eta = fact(navFacts, "Прибытие");
        left = fact(navFacts, "Осталось");
        time = fact(navFacts, "Ещё ехать");
        body.addView(navFacts, wide());

        navButtons = ui.row();
        body.addView(navButtons, wide());
        navBody = body;
        navFrame.addView(body, match());
        navLoader = new Loader(ui, "Загружаю карту", 44, 6);
        navFrame.addView(navLoader, match());
        showRoute();
        return navFrame;
    }

    private TextView fact(LinearLayout row, String name) {
        LinearLayout l = ui.col();
        TextView v = ui.text("", Ui.L, ui.text, ui.medium());
        l.addView(v, wide());
        l.addView(ui.gap(1, 6));
        l.addView(ui.text(name, Ui.S, ui.dim, ui.regular()), wide());
        row.addView(l, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return v;
    }

    private void navButton(String label, final Runnable run) {
        TextView b = ui.text(label, Ui.M, ui.text, ui.regular());
        b.setGravity(Gravity.CENTER);
        b.setBackground(ui.button(ui.pressed, ui.panelEdge, Ui.R));
        b.setFocusable(true);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { run.run(); }
        });
        LinearLayout.LayoutParams p = Ui.lp(0, ui.px(136), 1);
        if (navButtons.getChildCount() > 0) p.leftMargin = ui.px(20);
        navButtons.addView(b, p);
    }

    /** Подсказка маршрута из уведомления Навигатора, а без маршрута состояние и кнопки. */
    private void showRoute() {
        if (navFrame == null) return;
        Route r = MediaAccess.route;
        Apps.App a = apps.slot(Apps.NAV);
        boolean wait = r == null && a != null && mapLoading && navWindow.active();
        navLoader.show(wait);
        navBody.setVisibility(wait ? View.INVISIBLE : View.VISIBLE);
        navFacts.setVisibility(r != null && r.eta.length() > 0 ? View.VISIBLE : View.GONE);
        navButtons.setVisibility(r == null ? View.VISIBLE : View.GONE);
        navBig.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ui.px(r == null ? Ui.L : Ui.XL));
        if (r != null) {
            set(navBig, r.distance);
            set(navText, r.maneuver);
            set(eta, r.eta);
            set(left, r.left);
            set(time, r.time);
            if (r.icon != null) turn.setImageBitmap(r.icon); else turn.setImageResource(R.drawable.ic_nav);
            if (r.icon != null && !r.tint) turn.clearColorFilter(); else turn.setColorFilter(ui.text);
            return;
        }
        turn.setImageResource(R.drawable.ic_nav);
        turn.setColorFilter(ui.dim);
        navButtons.removeAllViews();
        if (a == null) {
            set(navBig, "Навигатор не найден");
            set(navText, "Установите Яндекс Навигатор или выберите другой");
            navButton("Выбрать", new Runnable() { @Override public void run() { pickSlot("Навигация", Apps.NAV, false); } });
            return;
        }
        set(navBig, a.label);
        boolean map = navWindow.active();
        set(navText, map && mapFailed ? "Карта не открылась. Перезагрузите магнитолу и попробуйте ещё раз"
                : map ? "Карта откроется здесь"
                : player.notifications() ? "Включите в нём «Фоновую навигацию», и повороты появятся здесь"
                : "Нужен доступ, чтобы показывать повороты");
        if (map) navButton("Карта на этом месте", new Runnable() { @Override public void run() { placeNavigator(); } });
        else if (!player.notifications())
            navButton("Дать доступ", new Runnable() { @Override public void run() { openMediaAccess(); } });
    }

    private void openNavigator() {
        Apps.App a = apps.slot(Apps.NAV);
        if (a == null) pickSlot("Навигация", Apps.NAV, true);
        else mask.hide();
        if (a != null && !(openingFull = navWindow.full(apps, a))) toast("Не удалось открыть «" + a.label + "»");
    }

    private void note(LinearLayout list, String s) {
        TextView t = ui.text(s, Ui.M, ui.text, ui.regular());
        t.setSingleLine(false);
        t.setLineSpacing(0, 1.25f);
        t.setPadding(ui.px(8), ui.px(10), 0, ui.px(40));
        list.addView(t, wide());
    }

    private void showTrip() {
        LinearLayout l = sheet("Поездка");
        note(l, (car.hasEngine() ? "Время идёт, пока заведён мотор. " : "Обороты мотора неизвестны, поэтому время идёт только в движении. ")
                + (car.mileage() > 0 ? "Путь сверяется с пробегом машины. " : "") + "Новая поездка начинается сама после часа стоянки.");
        rowItem(l, "Начать заново", rideText(), new Runnable() {
            @Override public void run() { ride.reset(); onGps(); showTrip(); }
        });
        rowItem(l, "Спутники (GPS)", !gps.allowed() ? "Нужно разрешение" : gps.hasFix() ? "Работают" : "Нет сигнала", new Runnable() {
            @Override public void run() {
                if (gps.allowed()) apps.launch(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)); else fixGps();
            }
        });
    }

    private String rideText() {
        return !ride.known() ? "Нет данных" : String.format(RU, "%.1f км, %d:%02d", ride.km(), ride.minutes() / 60, ride.minutes() % 60);
    }

    /** Что на самом деле присылает шина этой машины. По снимку экрана можно добавить нужный параметр. */
    private void showBus() {
        LinearLayout l = sheet("Данные машины");
        final int add = prefs.getInt("voltsAdd", 4);
        rowItem(l, "Поправка напряжения", String.format(RU, "+%.1f В", add / 10f), new Runnable() {
            @Override public void run() {
                prefs.edit().putInt("voltsAdd", (add + 1) % 11).apply();
                onCar();
                showBus();
            }
        });
        busText = ui.text("", Ui.S, ui.text, ui.regular());
        busText.setSingleLine(false);
        busText.setLineSpacing(0, 1.3f);
        busText.setPadding(ui.px(8), ui.px(10), 0, ui.px(40));
        l.addView(busText, wide());
        wheel.watch(true);
        car.watch(true);
        onCar();
    }

    /** Высота строки состояния, как её видят приложения. */
    private String barHeight() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return (id == 0 ? "неизвестна" : String.valueOf(getResources().getDimensionPixelSize(id))) + ", плотность " + getResources().getDisplayMetrics().density;
    }

    private static String codes(java.util.Map<Integer, String> m) {
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<Integer, String> e : m.entrySet())
            if (e.getValue().length() > 0) b.append(e.getKey()).append('=').append(e.getValue()).append("   ");
        return b.length() == 0 ? "нет данных" : b.toString();
    }

    @Override public void onCar() {
        if (ui == null) return;
        if (ui.night != isNight() && overlay == null) { build(); return; }
        updateStrip();
        if (busText != null) set(busText, (car.connected() ? "" : "Служба магнитолы не отвечает\n\n")
                + "Кнопки на руле: " + wheel.text() + "\n\nСвет: " + (car.lights < 0 ? "нет данных" : car.lights == 1 ? "включён" : "выключен")
                + "\nЗапуск музыки: " + player.trace
                + "\nОкно карты: " + navWindow.placed + ", строка состояния " + barHeight()
                + "\n" + decoded() + "\n\nМагнитола: " + codes(car.mainData) + "\n\nCAN: " + codes(car.canData));
    }

    /** Всё, что удалось расшифровать, словами. */
    private String decoded() {
        if (car.canId == 0) return "CAN-адаптер: не найден, температура, топливо и обороты недоступны";
        StringBuilder b = new StringBuilder("CAN-адаптер: " + car.canId);
        if (car.engineTemp() != 0) b.append("\nТемпература двигателя: ").append(car.engineTemp()).append(" °C");
        if (car.fuel() > 0) b.append("\nТопливо: ").append(car.fuel()).append(" л");
        if (car.rpm() > 0) b.append("\nОбороты: ").append(car.rpm());
        if (car.canSpeed() >= 0) b.append("\nСкорость: ").append(car.canSpeed()).append(" км/ч")
                .append(gps.hasFix() ? ", по GPS " + Math.round(gps.speed) : "");
        if (car.canVolts() > 0) b.append(String.format(RU, "\nНапряжение по CAN: %.1f В", car.canVolts()));
        if (car.mileage() > 0) b.append("\nПробег: ").append(car.mileage()).append(" км");
        if (car.faults() > 0) b.append("\nОшибок в блоках: ").append(car.faults());
        if (car.consumption() > 0) b.append(String.format(RU, "\nСредний расход: %.1f л/100 км", car.consumption()));
        if (car.averageSpeed() > 0) b.append(String.format(RU, "\nСредняя скорость: %.1f км/ч", car.averageSpeed()));
        if (car.distance() > 0) b.append(String.format(RU, "\nПройдено: %.1f км", car.distance()));
        if (car.range() > 0) b.append(String.format(RU, "\nЗапас хода: %.0f км", car.range()));
        return b.toString();
    }

    private View appsCard() {
        LinearLayout card = ui.col();
        card.setBackground(ui.panelBg());
        card.setPadding(ui.px(12), ui.px(6), ui.px(12), ui.px(6));
        favRow = ui.row();
        card.addView(favRow, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return card;
    }

    /** На месте радио: последние вызовы подключённого телефона, нажатие на строку сразу набирает номер. */
    private View phoneCard() {
        LinearLayout card = ui.col();
        card.setBackground(ui.panelBg());
        card.setPadding(ui.px(14), ui.px(10), ui.px(14), ui.px(10));
        LinearLayout head = ui.row();
        head.setPadding(ui.px(26), 0, ui.px(6), 0);
        head.setBackground(ui.button(0, 0, Ui.R));
        head.setContentDescription("Телефон");
        head.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openPhone(); }
        });
        phoneHead = ui.text("", Ui.S, ui.dim, ui.regular());
        head.addView(phoneHead, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(head, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(50), 0));

        FrameLayout body = new FrameLayout(this);
        callList = new android.widget.ListView(this);
        callList.setDivider(new android.graphics.drawable.ColorDrawable(ui.pressed));
        callList.setDividerHeight(Math.max(1, ui.px(1.5f)));
        callList.setSelector(ui.button(0, 0, Ui.R));
        callList.setOverScrollMode(View.OVER_SCROLL_NEVER);
        callList.setVerticalFadingEdgeEnabled(true);
        callList.setFadingEdgeLength(ui.px(26));
        callList.setAdapter(new CallRows());
        callList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int i, long id) { call(shownCalls.get(i)); }
        });
        body.addView(callList, match());
        phoneNote = ui.text("", Ui.M, ui.text, ui.regular());
        phoneNote.setTag("phoneNote");
        phoneNote.setSingleLine(false);
        phoneNote.setLineSpacing(0, 1.2f);
        phoneNote.setGravity(Gravity.CENTER_VERTICAL);
        phoneNote.setPadding(ui.px(26), 0, ui.px(26), ui.px(20));
        phoneNote.setBackground(ui.button(0, 0, Ui.R));
        phoneNote.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!phone.connected()) openPhone();
                else if (!phone.canReadAndroid()) requestPermissions(new String[]{Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS}, 2);
                else phone.refresh();
            }
        });
        body.addView(phoneNote, match());
        // Во время звонка вместо журнала: кто на линии и две большие кнопки.
        callPane = ui.col();
        callPane.setVisibility(View.GONE);
        callPane.setClickable(true);
        LinearLayout words = ui.col();
        words.setGravity(Gravity.CENTER_VERTICAL);
        words.setPadding(ui.px(26), 0, ui.px(26), 0);
        callWho = ui.text("", Ui.L, ui.text, ui.medium());
        callState = ui.text("", Ui.M, ui.dim, ui.regular());
        callState.setTag("callState");
        words.addView(callWho, wide());
        words.addView(ui.gap(1, 12));
        words.addView(callState, wide());
        callPane.addView(words, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout keys = ui.row();
        cardKeys = new CallKeys(keys);
        callPane.addView(keys, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(200), 0));
        body.addView(callPane, match());
        card.addView(body, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        shownCalls = null;
        onPhone();
        return card;
    }

    /** Кнопки звонка: в карточке «Телефон» и на полосе поверх приложений они одни и те же. */
    private final class CallKeys {
        final View answer, mic, voice;

        CallKeys(LinearLayout row) {
            answer = key(row, R.drawable.ic_phone, "Ответить", ui.night ? 0xFF294234 : 0xFF3B5F4A, new Runnable() {
                @Override public void run() { control(true); }
            });
            mic = key(row, R.drawable.ic_mic, "Выключить микрофон", ui.pressed, new Runnable() {
                @Override public void run() { phone.switchMic(); }
            });
            voice = key(row, R.drawable.ic_to_phone, "Перевести на телефон", ui.pressed, new Runnable() {
                @Override public void run() { phone.switchVoice(); }
            });
            icon(key(row, R.drawable.ic_phone, "Завершить", ui.night ? 0xFF4A2A28 : 0xFF6E3D39, new Runnable() {
                @Override public void run() { control(false); }
            })).setRotation(135);
        }

        private ImageView icon(View key) { return (ImageView) ((ViewGroup) key).getChildAt(0); }

        /** Ответить можно только на входящий, микрофон и перевод нужны только в разговоре. */
        void update() {
            boolean talk = phone.talking();
            answer.setVisibility(phone.ringing() ? View.VISIBLE : View.GONE);
            mic.setVisibility(talk ? View.VISIBLE : View.GONE);
            voice.setVisibility(talk ? View.VISIBLE : View.GONE);
            look(mic, phone.micOff(), R.drawable.ic_mic, R.drawable.ic_mic_off, "Выключить микрофон", "Включить микрофон");
            look(voice, phone.onHandset(), R.drawable.ic_to_phone, R.drawable.ic_to_car, "Перевести на телефон", "Вернуть на магнитолу");
        }

        /** Включённая кнопка светлая: видно сразу, что микрофон молчит или звук ушёл в телефон. */
        private void look(View key, boolean on, int off, int active, String turnOn, String turnOff) {
            String label = on ? turnOff : turnOn;
            if (label.contentEquals(key.getContentDescription())) return;
            key.setContentDescription(label);
            key.setBackground(ui.button(on ? ui.trim : ui.pressed, 0, Ui.R));
            icon(key).setImageResource(on ? active : off);
            icon(key).setColorFilter(on ? ui.panel : ui.text);
        }

        private View key(LinearLayout row, int res, String label, int color, final Runnable run) {
            FrameLayout zone = new FrameLayout(HomeActivity.this);
            zone.setContentDescription(label);
            zone.setBackground(ui.button(color, 0, Ui.R));
            zone.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { run.run(); }
            });
            zone.addView(ui.icon(res, 76, ui.text), new FrameLayout.LayoutParams(ui.px(76), ui.px(76), Gravity.CENTER));
            LinearLayout.LayoutParams p = Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            p.leftMargin = p.rightMargin = ui.px(8);
            row.addView(zone, p);
            return zone;
        }
    }

    private void control(boolean answer) {
        rescueRinging = phone.ringing();
        if (answer) phone.answer(); else phone.hang();
        h.removeCallbacks(rescue);
        h.postDelayed(rescue, 4000);
    }

    /** Модуль не послушался кнопки на карточке: показываем штатную панель, чтобы звонок не остался без управления. */
    private final Runnable rescue = new Runnable() {
        @Override public void run() {
            if (phone.inCall() && phone.ringing() == rescueRinging) {
                rescued = true;
                stockCall.open();
            }
        }
    };
    private boolean rescueRinging, rescued;

    private boolean ownCalls() { return prefs.getBoolean("ownCalls", true); }

    private boolean cardVisible() { return resumed && phoneHead != null && overlay == null; }

    /** Штатная панель не нужна там, где есть свои кнопки: на карточке «Телефон» или на полосе поверх приложений. */
    private void stockPanel() {
        if (ownCalls() && (cardVisible() || callBar.possible()) && phone.connected() && !rescued) stockCall.hide();
        else stockCall.restore();
    }

    private TextView barWho, barState;

    /** Звонок, пока открыто другое приложение: такие же кнопки внизу экрана. На самой звонилке они не нужны. */
    private final Runnable bar = new Runnable() {
        @Override public void run() {
            h.removeCallbacks(this);
            boolean need = ui != null && phone.inCall() && ownCalls() && !cardVisible() && callBar.possible() && !onDialer();
            if (!need) {
                callBar.hide();
                if (ui == null || !phone.inCall() || cardVisible()) return;
            } else {
                if (!callBar.shown()) callBar.show(barView(), ui);
                set(barWho, caller());
                set(barState, callText());
                barKeys.update();
            }
            h.postDelayed(this, 1000);
        }
    };

    private boolean onDialer() {
        android.content.ComponentName top = Sys.get.top(this);
        return top != null && top.getPackageName().equals("com.syu.bt") && !top.getClassName().contains("BtAv");
    }

    private View barView() {
        LinearLayout r = ui.row();
        r.setBackground(ui.panelBg());
        r.setPadding(ui.px(40), ui.px(14), ui.px(8), ui.px(14));
        LinearLayout words = ui.col();
        barWho = ui.text("", Ui.L, ui.text, ui.medium());
        barState = ui.text("", Ui.M, ui.dim, ui.regular());
        words.addView(barWho, wide());
        words.addView(ui.gap(1, 12));
        words.addView(barState, wide());
        r.addView(words, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 3));
        LinearLayout keys = ui.row();
        barKeys = new CallKeys(keys);
        r.addView(keys, Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 4));
        return r;
    }

    private String caller() {
        String who = phone.who();
        return who.length() == 0 ? "Номер скрыт" : who.matches("[+0-9]+") ? pretty(who) : who;
    }

    private String callText() {
        int t = phone.talk();
        return phone.ringing() ? "Входящий вызов" : t < 0 ? "Набор номера"
                : String.format(RU, phone.micOff() ? "Микрофон выкл. %d:%02d" : phone.onHandset() ? "Звук в телефоне, %d:%02d" : "Разговор %d:%02d", t / 60, t % 60);
    }

    private final Runnable stockAgain = new Runnable() { @Override public void run() { stockPanel(); } };

    /** Если выбрана штатная панель, на время звонка левый столбец поднимается над ней. */
    private void liftSide(boolean up) {
        if (lifted == up) return;
        lifted = up;
        if (lift != null) lift.cancel();
        lift = ValueAnimator.ofInt(side.getPaddingBottom(), up ? ui.px(200) : 0).setDuration(300);
        lift.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) { side.setPadding(0, 0, 0, (Integer) a.getAnimatedValue()); }
        });
        lift.start();
    }

    private List<Phone.Call> shownCalls;

    private final class CallRows extends BaseAdapter {
        @Override public int getCount() { return shownCalls == null ? 0 : shownCalls.size(); }
        @Override public Object getItem(int i) { return shownCalls.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View old, ViewGroup parent) {
            Phone.Call x = shownCalls.get(i);
            LinearLayout r = ui.row();
            r.setPadding(ui.px(22), 0, ui.px(26), 0);
            r.setContentDescription("Позвонить: " + x.title());
            ImageView kind = ui.icon(x.type == Phone.OUT ? R.drawable.ic_call_out : x.type == Phone.IN ? R.drawable.ic_call_in
                    : R.drawable.ic_call_missed, 40, x.type == Phone.MISSED ? ui.text : ui.dim);
            r.addView(kind);
            r.addView(ui.gap(22, 1));
            LinearLayout t = ui.col();
            t.addView(ui.text(x.name.length() > 0 ? x.name : pretty(x.number), Ui.M, ui.text, ui.regular()));
            if (x.at > 0) {
                t.addView(ui.gap(1, 4));
                t.addView(ui.text(when(x.at), Ui.S, ui.dim, ui.regular()));
            }
            r.addView(t, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            r.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(119)));
            return r;
        }
    }

    private static String pretty(String number) {
        String s = android.telephony.PhoneNumberUtils.formatNumber(number, "RU");
        return s == null ? number : s;
    }

    /** Сегодня время, раньше дата. */
    private static String when(long at) {
        if (at == 0) return "";
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", RU);
        String d = day.format(new Date(at));
        String time = new SimpleDateFormat("HH:mm", RU).format(new Date(at));
        long now = System.currentTimeMillis();
        if (d.equals(day.format(new Date(now)))) return time;
        if (d.equals(day.format(new Date(now - 86400000L)))) return "вчера, " + time;
        return new SimpleDateFormat("d MMMM", RU).format(new Date(at)) + ", " + time;
    }

    private void call(Phone.Call x) {
        if (phone.dial(x.number)) toast("Набираю: " + x.title());
        else toast("Телефон не готов к звонку, попробуйте ещё раз");
    }

    @Override public void onPhone() {
        bar.run();
        if (ui == null || phoneHead == null) return;
        boolean on = phone.connected(), talk = phone.inCall();
        if (talk != wasCall) {
            wasCall = talk;
            rescued = false;
            h.removeCallbacks(rescue);
            // Список или настройки закрыли бы кнопки звонка, а плеер подождёт.
            if (talk && resumed) { closeOverlay(); closeTuner(); }
            if (talk && hiddenOpen) back.run();
        }
        if (!talk) {
            stockPanel();
            h.removeCallbacks(stockAgain);
            h.postDelayed(stockAgain, 1500);    // служба забывает просьбу чуть позже конца разговора
        }
        liftSide(talk && !ownCalls());
        boolean list = on && !talk && !phone.calls.isEmpty();
        Ui.fade(callPane, talk, 260);
        Ui.fade(callList, list, 260);
        Ui.fade(phoneNote, !talk && !list, 260);
        set(phoneHead, !on || phone.device.length() == 0 ? "Телефон" : "Телефон: " + phone.device);
        if (talk) {
            set(callWho, caller());
            set(callState, callText());
            cardKeys.update();
        } else if (!on) set(phoneNote, "Не подключён по Bluetooth");
        else if (!list) set(phoneNote, phone.loading() ? "Загружаю журнал вызовов" : "Журнал вызовов пуст. Нажмите, чтобы обновить");
        if (list && shownCalls != phone.calls) {
            shownCalls = phone.calls;
            ((BaseAdapter) callList.getAdapter()).notifyDataSetChanged();
        }
    }

    /** Выбранная долгим нажатием звонилка, иначе экран набора штатного Bluetooth. */
    private void openPhone() {
        Apps.App a = apps.slot(Apps.PHONE);
        if (a != null && apps.isAssigned(Apps.PHONE) && apps.launch(a)) return;
        if (apps.launch(new Intent(Intent.ACTION_MAIN).setClassName("com.syu.bt", "com.syu.bt.BtAct"))) return;
        if (apps.launch(new Intent("com.syu.bt").setPackage("com.syu.bt"))) return;
        if (a == null || !apps.launch(a)) pickSlot("Bluetooth-телефон", Apps.PHONE, true);
    }

    private void showFavourites() {
        favRow.removeAllViews();
        int n = narrow ? 4 : FAV_COUNT;
        for (int i = 0; i < n; i++) {
            final String key = Apps.FAV + i;
            final Apps.App a = apps.slot(key);
            View tile = tile(a, 148, false);
            tile.setBackground(ui.button(0, 0, Ui.R));
            tile.setClickable(true);
            tile.setFocusable(true);
            tile.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (a == null) pickFavourite(key);
                    else if (!apps.launch(a)) toast("Не удалось открыть «" + a.label + "»");
                }
            });
            tile.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    if (a == null) pickFavourite(key); else favouriteMenu(key, a);
                    return true;
                }
            });
            LinearLayout.LayoutParams p = Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            favRow.addView(tile, p);
        }
    }

    private void pickFavourite(final String key) {
        showGrid("Что поставить на главный экран", new Pick() {
            @Override public void on(Apps.App a) {
                apps.assign(key, a);
                closeOverlay();
                showFavourites();
            }
        });
    }

    private void favouriteMenu(final String key, Apps.App a) {
        LinearLayout list = sheet(a.label);
        rowItem(list, "Заменить", null, new Runnable() { @Override public void run() { pickFavourite(key); } });
        rowItem(list, "Убрать с главного экрана", null, new Runnable() {
            @Override public void run() {
                apps.assign(key, null);
                closeOverlay();
                showFavourites();
            }
        });
    }

    private LinearLayout tile(Apps.App a, float iconSize, boolean named) {
        LinearLayout t = ui.col();
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.px(4), 0, ui.px(4), 0);
        if (a == null) {
            ImageView plus = ui.icon(R.drawable.ic_plus, iconSize, ui.dim);
            int in = ui.px(iconSize * 0.24f);
            plus.setPadding(in, in, in, in);
            plus.setBackground(ui.box(ui.pressed, 0, iconSize * 0.24f));
            t.addView(plus);
            if (named) t.addView(caption("Добавить", ui.dim), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(CAPTION), 0));
            t.setContentDescription("Добавить приложение");
            return t;
        }
        ImageView v = new ImageView(this);
        v.setImageBitmap(a.icon);
        v.setColorFilter(iconFilter());
        t.addView(v, Ui.lp(ui.px(iconSize), ui.px(iconSize), 0));
        if (named) t.addView(caption(a.label, ui.text), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(CAPTION), 0));
        t.setContentDescription(a.label);
        return t;
    }

    private static final int CAPTION = 50;

    private TextView caption(String s, int color) {
        TextView t = ui.text(s, Ui.S, color, ui.regular());
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(0, ui.px(12), 0, 0);
        return t;
    }

    /** Значки без цвета и чуть темнее, чтобы белые подложки не слепили. */
    private ColorFilter iconFilter() {
        boolean grey = prefs.getBoolean("greyIcons", true);
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(grey ? 0 : 1);
        float s = ui.night ? 0.62f : grey ? 0.84f : 1;
        m.postConcat(new ColorMatrix(new float[]{s, 0, 0, 0, 0, 0, s, 0, 0, 0, 0, 0, s, 0, 0, 0, 0, 0, 1, 0}));
        return new ColorMatrixColorFilter(m);
    }

    private ColorFilter artFilter() {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(prefs.getBoolean("greyIcons", true) ? 0.35f : 1);
        float s = ui.night ? 0.65f : 0.92f;
        m.postConcat(new ColorMatrix(new float[]{s, 0, 0, 0, 0, 0, s, 0, 0, 0, 0, 0, s, 0, 0, 0, 0, 0, 1, 0}));
        return new ColorMatrixColorFilter(m);
    }

    private void loadApps() {
        if (ui == null) return;
        if (loading) { reload = true; return; }
        loading = true;
        final int size = ui.px(140);
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Apps.App> list = apps.load(size);
                h.post(new Runnable() {
                    @Override public void run() {
                        loading = false;
                        apps.all = list;
                        apps.seedFavourites(FAV_COUNT);
                        showFavourites();
                        onPlayer();
                        showRoute();
                        placeNavigator();
                        if (reload) { reload = false; loadApps(); }
                    }
                });
            }
        }).start();
    }

    // ---------- данные на экране ----------

    private void showTime() {
        Date d = new Date();
        set(clock, new SimpleDateFormat("HH:mm", RU).format(d));
        updateStrip();
    }

    @Override public void onPlayer() {
        if (ui == null) return;
        String t = player.title();
        if (playerPkg() == null) {
            set(title, "Плеер не выбран");
            set(artist, "Нажмите, чтобы выбрать");
        } else if (t == null || !player.allowed()) {
            Apps.App a = apps.slot(Apps.MUSIC);
            set(title, a == null ? "Музыка" : a.label);
            set(artist, player.allowed() ? "" : "Нажмите, чтобы показать трек");
        } else {
            set(title, t);
            set(artist, player.artist() == null ? "" : player.artist());
        }
        playLoader.show(player.raising());
        if (hiddenOpen && !resumed && player.playing()) h.postDelayed(back, 300);
        playBtn.setImageResource(player.playing() ? R.drawable.ic_pause : R.drawable.ic_play);
        Bitmap b = player.art();
        int has = b == null ? View.GONE : View.VISIBLE;
        art.setVisibility(has);
        artShade.setVisibility(has);
        if (b != null && b != shownArt) {
            art.setImageBitmap(b);
            art.setColorFilter(artFilter());
        }
        shownArt = b;
    }

    // ---------- плеер, который не заиграл из фона ----------

    /** Открывает плеер за снимком главного экрана и возвращается, как только у него появится сеанс. */
    @Override public boolean openHidden() {
        Apps.App a = apps.slot(Apps.MUSIC);
        if (!Sys.get.system() || !resumed || overlay != null || a == null || phone.inCall()) return false;
        Rect map = null, spin = place(playLoader);
        if (navFrame != null && navWindow.visible()) map = place(navFrame);
        if (!curtain.show(this, ui, map, spin)) return false;
        hiddenOpen = true;
        h.removeCallbacks(back);
        h.postDelayed(back, 6000);
        h.postDelayed(uncover, 9000);       // что бы ни случилось, снимок не остаётся на экране
        try {
            // Запуск от имени приложения, а не экрана: иначе прошивка прячет живую карту.
            getApplicationContext().startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(a.cn).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            return true;
        } catch (RuntimeException e) {
            android.util.Log.w("Vesta", "hidden open", e);
        }
        uncover.run();
        return false;
    }

    private static Rect place(View v) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
    }

    private final Runnable back = new Runnable() {
        @Override public void run() {
            h.removeCallbacks(this);
            // Тоже от имени приложения: запуск от имени главного экрана прячет карту, и она загружалась бы заново.
            if (hiddenOpen && !resumed) getApplicationContext().startActivity(new Intent(HomeActivity.this, HomeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        }
    };

    private final Runnable uncover = new Runnable() {
        @Override public void run() {
            h.removeCallbacks(this);
            h.removeCallbacks(back);
            hiddenOpen = false;
            curtain.hide();
            if (!resumed) hideMap();
        }
    };

    @Override public void onSilent() {
        Apps.App a = apps.slot(Apps.MUSIC);
        toast("«" + (a == null ? "Плеер" : a.label) + "» не начинает играть. Нажмите на карточку, чтобы открыть приложение");
    }

    @Override public void onGps() {
        updateStrip();
    }

    private static void set(TextView v, String s) {
        if (!s.contentEquals(v.getText())) v.setText(s);
    }

    /** Пакет плеера, к которому привязана карточка. */
    private String playerPkg() {
        android.content.ComponentName cn = android.content.ComponentName.unflattenFromString(prefs.getString(Apps.MUSIC, ""));
        return cn == null ? null : cn.getPackageName();
    }

    private void openPlayer() {
        Apps.App a = apps.slot(Apps.MUSIC);
        if (a == null) pickSlot("Плеер", Apps.MUSIC, false);
        else if (!player.allowed()) openMediaAccess();
        else if (!apps.launch(a)) toast("Не удалось открыть «" + a.label + "»");
    }

    private void openMediaAccess() {
        toast("Включите «Веста» в этом списке и вернитесь назад");
        if (!apps.launch(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")))
            toast("На этой прошивке нет экрана доступа к уведомлениям");
    }

    private void fixGps() {
        if (prefs.getBoolean("askedGps", false) && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION))
            apps.launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        else askGps();
    }

    // ---------- окна поверх главного экрана ----------

    private void closeOverlay() {
        if (overlay == null) return;
        root.removeView(overlay);
        overlay = null;
        sample = null;
        if (phone.inCall()) h.post(bar);
        if (busText != null) { busText = null; wheel.watch(false); car.watch(false); }
        placeNavigator();
    }

    /** Полноэкранная подложка с заголовком и крестиком; возвращает место под содержимое. */
    private LinearLayout openOverlay(String heading) {
        closeOverlay();
        if (tuner != null) { root.removeView(tuner); tuner = null; }
        hideMap();       // окно карты лежит поверх нашего экрана
        overlay = new FrameLayout(this);
        overlay.setClickable(true);
        overlay.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ui.bgTop, ui.bgBottom}));
        overlay.setPadding(content.getPaddingLeft(), content.getPaddingTop(), content.getPaddingRight(), content.getPaddingBottom());
        LinearLayout page = ui.col();
        page.setPadding(ui.px(48), ui.px(24), ui.px(48), 0);
        LinearLayout head = ui.row();
        head.addView(ui.text(heading, Ui.L, ui.text, ui.medium()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView x = ui.icon(R.drawable.ic_close, 150, ui.text);
        x.setPadding(ui.px(43), ui.px(43), ui.px(43), ui.px(43));
        x.setContentDescription("Закрыть");
        x.setBackground(ui.button(0, 0, Ui.R));
        x.setFocusable(true);
        x.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeOverlay(); }
        });
        head.addView(x);
        page.addView(head, wide());
        page.addView(ui.gap(1, 16));
        overlay.addView(page, match());
        root.addView(overlay, match());
        if (phone.inCall()) h.post(bar);
        return page;
    }

    private void showApps() {
        showGrid("Приложения", null);
    }

    private void showGrid(String heading, final Pick pick) {
        LinearLayout page = openOverlay(heading);
        final List<Apps.App> list = apps.all;
        GridView g = new GridView(this);
        g.setNumColumns(narrow ? 3 : 6);      // чтобы название помещалось в одну строку
        g.setSelector(ui.button(0, 0, Ui.R));
        g.setClipToPadding(false);
        g.setPadding(0, 0, 0, ui.px(40));
        g.setOverScrollMode(View.OVER_SCROLL_NEVER);
        g.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return list.size(); }
            @Override public Object getItem(int i) { return list.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                View t = tile(list.get(i), 124, true);
                t.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(232)));
                return t;
            }
        });
        g.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int i, long id) {
                Apps.App a = list.get(i);
                if (pick != null) pick.on(a);
                else if (!apps.launch(a)) toast("Не удалось открыть «" + a.label + "»");
            }
        });
        if (pick == null) g.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> p, View v, int i, long id) {
                appMenu(list.get(i));
                return true;
            }
        });
        page.addView(g, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    }

    private void appMenu(final Apps.App a) {
        final Uri pkg = Uri.parse("package:" + a.cn.getPackageName());
        LinearLayout list = sheet(a.label);
        rowItem(list, "Открыть", null, new Runnable() { @Override public void run() { apps.launch(a); } });
        rowItem(list, "О приложении", null, new Runnable() {
            @Override public void run() { apps.launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)); }
        });
        rowItem(list, "Удалить с магнитолы", null, new Runnable() {
            @Override public void run() { closeOverlay(); apps.launch(new Intent(Intent.ACTION_DELETE, pkg)); }
        });
    }

    private LinearLayout sheet(String heading) {
        LinearLayout page = openOverlay(heading);
        android.widget.ScrollView s = new android.widget.ScrollView(this);
        LinearLayout list = ui.col();
        s.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        page.addView(s, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return list;
    }

    private void rowItem(LinearLayout list, String name, String value, final Runnable run) {
        LinearLayout r = ui.row();
        r.setPadding(ui.px(36), 0, ui.px(36), 0);
        r.setBackground(ui.button(ui.panel, ui.panelEdge, Ui.R));
        r.setFocusable(true);
        r.addView(ui.text(name, Ui.M, ui.text, ui.regular()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (value != null) r.addView(ui.text(value, Ui.M, ui.dim, ui.regular()));
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { run.run(); }
        });
        LinearLayout.LayoutParams p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(136), 0);
        p.bottomMargin = ui.px(12);
        list.addView(r, p);
    }

    private void showSettings() {
        LinearLayout l = sheet("Настройки");
        Apps.App music = apps.slot(Apps.MUSIC);
        rowItem(l, "Плеер на главном экране", music == null ? "Не выбран" : music.label, new Runnable() {
            @Override public void run() { pickSlot("Плеер", Apps.MUSIC, false); }
        });
        final boolean grey = prefs.getBoolean("greyIcons", true);
        rowItem(l, "Значки и обложки", grey ? "Без ярких цветов" : "Цветные", new Runnable() {
            @Override public void run() {
                prefs.edit().putBoolean("greyIcons", !grey).apply();
                build();
                showSettings();
            }
        });
        final String m = prefs.getString("night", "auto");
        rowItem(l, "Ночной вид", m.equals("auto") ? "С ближним светом" : m.equals("sun") ? "По закату" : m.equals("on") ? "Всегда" : "Никогда", new Runnable() {
            @Override public void run() {
                prefs.edit().putString("night", m.equals("auto") ? "sun" : m.equals("sun") ? "on" : m.equals("on") ? "off" : "auto").apply();
                build();
                showSettings();
            }
        });
        if (navWindow.supported()) rowItem(l, "Навигатор на главном экране", navWindow.active() ? "Живая карта" : "Подсказки поворотов", new Runnable() {
            @Override public void run() {
                hideMap();
                navWindow.want(!navWindow.active());
                showRoute();
                showSettings();
            }
        });
        if (navWindow.active()) {
            final int dim = prefs.getInt("mapDim", 1);
            rowItem(l, "Затемнение карты", dim == 0 ? "Нет" : dim == 1 ? "Лёгкое" : "Сильнее", new Runnable() {
                @Override public void run() {
                    prefs.edit().putInt("mapDim", (dim + 1) % 3).apply();
                    showSettings();
                }
            });
            rowItem(l, "Высота карты", "Поднята на " + mapUp(), new Runnable() { @Override public void run() { showTuner(); } });
        }
        rowItem(l, "Управление звонком", ownCalls() ? "В лаунчере" : "Штатная панель внизу", new Runnable() {
            @Override public void run() {
                prefs.edit().putBoolean("ownCalls", !ownCalls()).apply();
                stockPanel();
                showSettings();
            }
        });
        if (!navWindow.active() || !player.allowed())
            rowItem(l, "Трек и повороты на главном экране", player.notifications() ? "Включены" : "Нужно разрешение", new Runnable() {
                @Override public void run() { openMediaAccess(); }
            });
        rowItem(l, "Путь и время поездки", rideText(), new Runnable() {
            @Override public void run() { showTrip(); }
        });
        int on = 0;
        for (Strip.Item x : Strip.load(prefs)) if (x.on) on++;
        rowItem(l, "Верхняя строка", "Показателей: " + on, new Runnable() { @Override public void run() { showStrip(); } });
        rowItem(l, "Данные машины", null, new Runnable() { @Override public void run() { showBus(); } });
        final android.content.ComponentName stock = Sys.get.system() ? Sys.get.stock(this) : null;
        if (stock != null) rowItem(l, "Вернуть штатную оболочку", null, new Runnable() {
            @Override public void run() {
                hideMap();
                navWindow.release();
                stockCall.restore();
                Sys.get.setHome(HomeActivity.this, stock);
            }
        });
        else rowItem(l, "Главный экран по умолчанию", "Веста или штатный", new Runnable() {
            @Override public void run() {
                if (!apps.launch(new Intent(Settings.ACTION_HOME_SETTINGS))) toast("На этой прошивке нет такого экрана");
            }
        });
        rowItem(l, "Настройки Teyes", null, new Runnable() { @Override public void run() { openTeyes(); } });
        rowItem(l, "Настройки Android", null, new Runnable() {
            @Override public void run() { apps.launch(new Intent(Settings.ACTION_SETTINGS)); }
        });
    }

    /** Собственные настройки магнитолы: звук, руль, подсветка, заводское меню. Если пакет другой, спросим один раз. */
    private void openTeyes() {
        Apps.App a = apps.slot(Apps.TEYES);
        if (a != null && apps.launch(a)) return;
        String pkg = "com.syu.settings";
        if (apps.launch(new Intent(Intent.ACTION_MAIN).setClassName(pkg, pkg + ".MainActivity"))) return;
        if (!apps.launch(new Intent(pkg))) pickSlot("Настройки Teyes", Apps.TEYES, true);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
