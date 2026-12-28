package ru.airat.vestahome;

import android.Manifest;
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
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
    private boolean resumed, narrow, loading, reload, openingFull, mapFailed;
    private int tries;

    private ImageView art, playBtn, turn;
    private TextView title, artist, clock, date, speed, volts, trip, tripTime, engine, fuel, extra, phoneHead, phoneNote, navBig, navText, eta, left, time;
    private android.widget.ListView callList;
    private LinearLayout callKeys;
    private ImageView answerBtn;
    private View artShade, railBg;
    private LinearLayout favRow, navFacts, navButtons;
    private FrameLayout navFrame;
    private NavWindow navWindow;
    private TextView busText;
    private Bitmap shownArt;

    private interface Pick { void on(Apps.App a); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("home", MODE_PRIVATE);
        apps = new Apps(this, prefs);
        player = new Player(this, this);
        gps = new Gps(this, prefs, this);
        navWindow = new NavWindow(this, prefs);
        apps.onLaunch = new Runnable() { @Override public void run() { navWindow.hide(); } };
        car = new Car(this, this);
        car.start();
        phone = new Phone(this, this);
        phone.start();
        player.bind(playerPkg());
        if (Sys.get.system()) Sys.get.prop(Sys.LAUNCHER, getPackageName());

        // Флаг окна нужен вместе с флагами вида: он действует и тогда, когда фокус у карты Навигатора.
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        fullscreen();
        root = new TapLayout(this);
        content = new FrameLayout(this);
        railBg = new View(this);
        root.addView(railBg, new FrameLayout.LayoutParams(0, 0));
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

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) fullscreen();
    }

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { loadApps(); }
    };

    private final BroadcastReceiver pipDied = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            navWindow.died();
            showRoute();
        }
    };

    @Override protected void onDestroy() {
        unregisterReceiver(packages);
        unregisterReceiver(pipDied);
        car.stop();
        phone.stop();
        gps.stop();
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
        player.stop();
        if (!Sys.get.system()) gps.stop();
        MediaAccess.onRoute = null;
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        openingFull = false;
        placeNavigator();
    }

    @Override protected void onPause() {
        resumed = false;
        h.removeCallbacks(navigator);
        h.removeCallbacks(checkMap);
        // Иначе карта останется поверх открытого приложения.
        if (!openingFull) navWindow.hide();
        super.onPause();
    }

    /** Ставит окно Навигатора на карточку, когда экран уже разложен. */
    private void placeNavigator() {
        h.removeCallbacks(navigator);
        tries = 0;
        h.postDelayed(navigator, 500);
    }

    private final Runnable navigator = new Runnable() {
        @Override public void run() {
            Apps.App a = apps.slot(Apps.NAV);
            if (!resumed || navFrame == null || navFrame.getWidth() == 0 || overlay != null || a == null || !navWindow.active()) return;
            int[] at = new int[2];
            navFrame.getLocationOnScreen(at);
            navWindow.show(apps, a, new android.graphics.Rect(at[0], at[1], at[0] + navFrame.getWidth(), at[1] + navFrame.getHeight()));
            h.removeCallbacks(checkMap);
            h.postDelayed(checkMap, 1500);
        }
    };

    /** Первый запуск после включения прошивка иногда пропускает, тогда пробуем ещё раз. */
    private final Runnable checkMap = new Runnable() {
        @Override public void run() {
            if (!resumed || overlay != null || !navWindow.active()) return;
            boolean ok = navWindow.visible();
            if (!ok && tries++ < 1) { navigator.run(); return; }
            mapFailed = !ok;
            showRoute();
        }
    };

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        closeOverlay();
    }

    @Override public void onBackPressed() {
        closeOverlay();     // с главного экрана уходить некуда
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (ui != null && ui.night != isNight()) build();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        gps.start();
        onGps();
        if (code == 2) phone.refresh();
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
        date = speed = volts = trip = tripTime = engine = fuel = extra = phoneHead = null;
        navFrame = null;
        shownArt = null;

        LinearLayout page = ui.row();
        page.setGravity(Gravity.FILL_VERTICAL);
        int railW = ui.px(narrow ? 130 : 158);
        page.addView(rail(), Ui.lp(railW, ViewGroup.LayoutParams.MATCH_PARENT, 0));
        // Фон полосы идёт на всю высоту, чтобы не обрываться под строкой состояния.
        railBg.setBackgroundColor(ui.rail);
        railBg.setLayoutParams(new FrameLayout.LayoutParams(content.getPaddingLeft() + railW, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout main = ui.col();
        main.setPadding(ui.px(24), 0, ui.px(24), ui.px(28));
        main.addView(carStrip(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(88), 0));

        // Карта занимает всё, что можно: слева узкий столбец с музыкой и телефоном, под картой один ряд приложений.
        LinearLayout side = ui.col();
        LinearLayout wide = ui.col();
        side.addView(musicCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout lower = narrow ? side : wide;
        side.addView(ui.gap(1, 24));
        if (!narrow) {
            side.addView(phoneCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(440), 0));
            wide.addView(navCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            wide.addView(ui.gap(1, 24));
        }
        lower.addView(appsCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(236), 0));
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
        LinearLayout r = ui.col();
        r.setGravity(Gravity.CENTER_HORIZONTAL);
        clock = ui.text("", narrow ? 40 : 47, ui.text, ui.regular());
        clock.setEllipsize(null);
        clock.setGravity(Gravity.CENTER);
        r.addView(clock, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(content.getPaddingTop() == 0 ? 170 : 120), 0));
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
        nav.setBackground(new NavTile(ui));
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
        r.addView(nav, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(200), 0));
        return r;
    }

    private View railButton(LinearLayout r, int icon, String label, float size) {
        LinearLayout b = ui.col();
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(label);
        b.setBackground(ui.button(0, 0, 22));
        b.setClickable(true);
        b.setFocusable(true);
        b.addView(ui.icon(icon, size, ui.text));
        r.addView(b, Ui.lp(ui.px(narrow ? 110 : 130), 0, 1));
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
                corners.addRoundRect(0, 0, getWidth(), getHeight(), ui.px(22), ui.px(22), android.graphics.Path.Direction.CW);
                g.clipPath(corners);
                super.onDraw(g);
            }
        };
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(art, match());
        artShade = new View(this);
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(ui.bgBottom & 0xFFFFFF) | 0xC8000000, (ui.bgBottom & 0xFFFFFF) | 0x50000000, (ui.bgBottom & 0xFFFFFF) | 0xD8000000});
        shade.setCornerRadius(ui.px(22));
        artShade.setBackground(shade);
        card.addView(artShade, match());

        LinearLayout body = ui.col();
        body.setPadding(ui.px(44), ui.px(30), ui.px(28), ui.px(38));
        title = ui.text("", 42, ui.text, ui.medium());
        body.addView(title, wide());
        body.addView(ui.gap(1, 8));
        artist = ui.text("", 30, ui.dim, ui.regular());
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
        zone.setBackground(ui.button(0, 0, 22));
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
        row.addView(zone, Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return v;
    }

    /** Строка над карточками: параметры машины слева, дата справа. Нет данных, стоит прочерк. */
    private View carStrip() {
        LinearLayout strip = ui.row();
        if (!narrow) {
            speed = param(strip, "км/ч", 60, "Скорость", new Runnable() {
                @Override public void run() { if (!gps.allowed()) fixGps(); }
            });
            volts = param(strip, "В", 44, "Напряжение", new Runnable() { @Override public void run() { showBus(); } });
            Runnable reset = new Runnable() { @Override public void run() { showTrip(); } };
            trip = param(strip, "км", 44, "Путь за поездку", reset);
            tripTime = param(strip, "в пути", 44, "Время в пути", reset);
            // Эти появляются, только когда их прислал CAN-адаптер.
            Runnable bus = new Runnable() { @Override public void run() { showBus(); } };
            engine = param(strip, "°C", 44, "Температура двигателя", bus);
            fuel = param(strip, "л", 44, "Топливо", bus);
            extra = param(strip, "", 44, "Обороты или расход", bus);
        }
        date = ui.text("", 34, ui.dim, ui.regular());
        date.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        date.setPadding(0, 0, ui.px(12), 0);
        strip.addView(date, Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return strip;
    }

    private TextView param(LinearLayout strip, String unit, float size, String label, final Runnable run) {
        LinearLayout l = ui.row();
        l.setPadding(ui.px(22), 0, ui.px(26), 0);
        l.setContentDescription(label);
        l.setBackground(ui.button(0, 0, 22));
        l.setFocusable(true);
        l.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { run.run(); }
        });
        TextView v = ui.text("–", size, ui.text, ui.medium());
        l.addView(v);
        l.addView(ui.gap(10, 1));
        l.addView(ui.text(unit, 28, ui.dim, ui.regular()));
        strip.addView(l, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, 0));
        return v;
    }

    /** Большая карточка целиком отдана Навигатору: поверх неё прошивка ставит живое окно, без него видны подсказки маршрута. */
    private View navCard() {
        navFrame = new FrameLayout(this);
        navFrame.setContentDescription("Карточка навигатора");
        navFrame.setBackground(ui.button(ui.panel, ui.panelEdge, 22));
        navFrame.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { openNavigator(); }
        });
        navFrame.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View x) { pickSlot("Навигация", Apps.NAV, false); return true; }
        });
        LinearLayout body = ui.col();
        body.setPadding(ui.px(52), ui.px(40), ui.px(52), ui.px(40));
        LinearLayout now = ui.row();
        turn = ui.icon(R.drawable.ic_nav, 190, ui.text);
        now.addView(turn);
        LinearLayout words = ui.col();
        words.setPadding(ui.px(48), 0, 0, 0);
        navBig = ui.text("", 104, ui.text, ui.medium());
        navText = ui.text("", 42, ui.dim, ui.regular());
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
        navFrame.addView(body, match());
        showRoute();
        return navFrame;
    }

    private TextView fact(LinearLayout row, String name) {
        LinearLayout l = ui.col();
        TextView v = ui.text("", 52, ui.text, ui.regular());
        l.addView(v, wide());
        l.addView(ui.gap(1, 6));
        l.addView(ui.text(name, 28, ui.dim, ui.regular()), wide());
        row.addView(l, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return v;
    }

    private void navButton(String label, final Runnable run) {
        TextView b = ui.text(label, 32, ui.text, ui.regular());
        b.setGravity(Gravity.CENTER);
        b.setBackground(ui.button(ui.panelEdge, 0, 18));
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
        navFacts.setVisibility(r != null && r.eta.length() > 0 ? View.VISIBLE : View.GONE);
        navButtons.setVisibility(r == null ? View.VISIBLE : View.GONE);
        navBig.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ui.px(r == null ? 54 : 104));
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
        navButton("Открыть", new Runnable() { @Override public void run() { openNavigator(); } });
        if (map) navButton("Карта на этом месте", new Runnable() { @Override public void run() { placeNavigator(); } });
        else if (!player.notifications())
            navButton("Дать доступ", new Runnable() { @Override public void run() { openMediaAccess(); } });
    }

    private void openNavigator() {
        Apps.App a = apps.slot(Apps.NAV);
        if (a == null) pickSlot("Навигация", Apps.NAV, true);
        else if (!(openingFull = navWindow.full(apps, a))) toast("Не удалось открыть «" + a.label + "»");
    }

    private void note(LinearLayout list, String s) {
        TextView t = ui.text(s, 34, ui.text, ui.regular());
        t.setSingleLine(false);
        t.setLineSpacing(0, 1.25f);
        t.setPadding(ui.px(8), ui.px(10), 0, ui.px(40));
        list.addView(t, wide());
    }

    private void showTrip() {
        LinearLayout l = sheet("Поездка");
        note(l, "Путь и время в движении считаются по GPS. Новая поездка начинается сама после часа стоянки.");
        rowItem(l, "Начать заново", null, new Runnable() {
            @Override public void run() { gps.resetTrip(); closeOverlay(); onGps(); }
        });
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
        busText = ui.text("", 30, ui.text, ui.regular());
        busText.setSingleLine(false);
        busText.setLineSpacing(0, 1.3f);
        busText.setPadding(ui.px(8), ui.px(10), 0, ui.px(40));
        l.addView(busText, wide());
        car.watch(true);
        onCar();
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
        if (volts != null) {
            float v = car.voltage(prefs.getInt("voltsAdd", 4));
            set(volts, v == 0 ? "–" : String.format(RU, "%.1f", v));
        }
        if (engine != null) {
            boolean wc2 = car.consumption() > 0;
            optional(engine, car.engineTemp() == 0 ? "" : String.valueOf(car.engineTemp()), "°C");
            optional(fuel, wc2 ? String.format(RU, "%.1f", car.consumption()) : car.fuel() == 0 ? "" : String.valueOf(car.fuel()), wc2 ? "л/100" : "л");
            optional(extra, car.range() > 0 ? String.format(RU, "%.0f", car.range()) : car.rpm() == 0 ? "" : String.valueOf(car.rpm()),
                    car.range() > 0 ? "км запас" : "об/мин");
            onGps();
        }
        if (busText != null) set(busText, (car.connected() ? "" : "Служба магнитолы не отвечает\n\n")
                + "Свет: " + (car.lights < 0 ? "нет данных" : car.lights == 1 ? "включён" : "выключен")
                + "\n" + decoded() + "\n\nМагнитола: " + codes(car.mainData) + "\n\nCAN: " + codes(car.canData));
    }

    private void optional(TextView v, String value, String unit) {
        ViewGroup box = (ViewGroup) v.getParent();
        box.setVisibility(value.length() == 0 ? View.GONE : View.VISIBLE);
        set(v, value);
        set((TextView) box.getChildAt(2), unit);
    }

    /** Всё, что удалось расшифровать, словами. */
    private String decoded() {
        if (car.canId == 0) return "CAN-адаптер: не найден, температура, топливо и обороты недоступны";
        StringBuilder b = new StringBuilder("CAN-адаптер: " + car.canId);
        if (car.engineTemp() != 0) b.append("\nТемпература двигателя: ").append(car.engineTemp()).append(" °C");
        if (car.fuel() > 0) b.append("\nТопливо: ").append(car.fuel()).append(" л");
        if (car.rpm() > 0) b.append("\nОбороты: ").append(car.rpm());
        if (car.canSpeed() > 0) b.append("\nСкорость: ").append(car.canSpeed()).append(" км/ч");
        if (car.gear().length() > 0) b.append("\nПередача: ").append(car.gear());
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
        head.setBackground(ui.button(0, 0, 18));
        head.setContentDescription("Телефон");
        head.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openPhone(); }
        });
        phoneHead = ui.text("", 27, ui.dim, ui.regular());
        head.addView(phoneHead, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(head, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(50), 0));

        FrameLayout body = new FrameLayout(this);
        callList = new android.widget.ListView(this);
        callList.setDivider(null);
        callList.setSelector(ui.button(0, 0, 18));
        callList.setOverScrollMode(View.OVER_SCROLL_NEVER);
        callList.setVerticalFadingEdgeEnabled(true);
        callList.setFadingEdgeLength(ui.px(26));
        callList.setAdapter(new CallRows());
        callList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int i, long id) { call(shownCalls.get(i)); }
        });
        body.addView(callList, match());
        phoneNote = ui.text("", 34, ui.text, ui.regular());
        phoneNote.setTag("phoneNote");
        phoneNote.setSingleLine(false);
        phoneNote.setLineSpacing(0, 1.2f);
        phoneNote.setGravity(Gravity.CENTER_VERTICAL);
        phoneNote.setPadding(ui.px(26), 0, ui.px(26), ui.px(20));
        phoneNote.setBackground(ui.button(0, 0, 18));
        phoneNote.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!phone.connected()) openPhone();
                else if (!phone.canReadAndroid()) requestPermissions(new String[]{Manifest.permission.READ_CALL_LOG}, 2);
                else phone.refresh();
            }
        });
        body.addView(phoneNote, match());
        callKeys = ui.row();
        answerBtn = callKey("Ответить", new Runnable() { @Override public void run() { phone.answer(); } });
        callKey("Завершить", new Runnable() { @Override public void run() { phone.hang(); } }).setRotation(135);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(170), Gravity.BOTTOM);
        body.addView(callKeys, p);
        card.addView(body, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        shownCalls = null;
        onPhone();
        return card;
    }

    private ImageView callKey(String label, final Runnable run) {
        FrameLayout zone = new FrameLayout(this);
        zone.setContentDescription(label);
        zone.setBackground(ui.button(ui.pressed, 0, 18));
        zone.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { run.run(); }
        });
        ImageView i = ui.icon(R.drawable.ic_phone, 64, ui.text);
        zone.addView(i, new FrameLayout.LayoutParams(ui.px(64), ui.px(64), Gravity.CENTER));
        LinearLayout.LayoutParams p = Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        p.leftMargin = p.rightMargin = ui.px(8);
        callKeys.addView(zone, p);
        return i;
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
            t.addView(ui.text(x.name.length() > 0 ? x.name : pretty(x.number), 37, ui.text, x.type == Phone.MISSED ? ui.medium() : ui.regular()));
            if (x.at > 0) {
                t.addView(ui.gap(1, 4));
                t.addView(ui.text(when(x.at), 27, ui.dim, ui.regular()));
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
        if (ui == null || phoneHead == null) return;
        boolean on = phone.connected(), talk = phone.inCall();
        boolean list = on && !talk && !phone.calls.isEmpty();
        callList.setVisibility(list ? View.VISIBLE : View.GONE);
        callKeys.setVisibility(on && talk ? View.VISIBLE : View.GONE);
        phoneNote.setVisibility(list ? View.GONE : View.VISIBLE);
        phoneNote.setClickable(!talk);
        phoneNote.setGravity(talk ? Gravity.TOP : Gravity.CENTER_VERTICAL);
        ((View) answerBtn.getParent()).setVisibility(phone.ringing() ? View.VISIBLE : View.GONE);
        set(phoneHead, !on || phone.device.length() == 0 ? "Телефон" : "Телефон: " + phone.device);
        if (!on) set(phoneNote, "Не подключён по Bluetooth");
        else if (talk) {
            int t = phone.talk();
            set(phoneNote, phone.who() + "\n" + (phone.ringing() ? "Входящий вызов" : t < 0 ? "Набор номера"
                    : String.format(RU, "Разговор %d:%02d", t / 60, t % 60)));
        } else if (!list) set(phoneNote, phone.loading() ? "Загружаю журнал вызовов" : "Журнал вызовов пуст. Нажмите, чтобы обновить");
        if (list && shownCalls != phone.calls) {
            shownCalls = phone.calls;
            ((BaseAdapter) callList.getAdapter()).notifyDataSetChanged();
        }
    }

    private void openPhone() {
        Apps.App a = apps.slot(Apps.PHONE);
        if (a != null && apps.launch(a)) return;
        Intent stock = new Intent(Intent.ACTION_MAIN).setComponent(new android.content.ComponentName("com.syu.bt", "com.syu.bt.BtAct"));
        if (!apps.launch(stock)) pickSlot("Bluetooth-телефон", Apps.PHONE, true);
    }

    private void showFavourites() {
        favRow.removeAllViews();
        int n = narrow ? 4 : FAV_COUNT;
        for (int i = 0; i < n; i++) {
            final String key = Apps.FAV + i;
            final Apps.App a = apps.slot(key);
            View tile = tile(a, 132, 28);
            tile.setBackground(ui.button(0, 0, 22));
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

    private LinearLayout tile(Apps.App a, float iconSize, float textSize) {
        LinearLayout t = ui.col();
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.px(4), ui.px(10), ui.px(4), ui.px(10));
        if (a == null) {
            ImageView plus = ui.icon(R.drawable.ic_plus, iconSize, ui.dim);
            int in = ui.px(iconSize * 0.24f);
            plus.setPadding(in, in, in, in);
            plus.setBackground(ui.box(ui.pressed, 0, iconSize * 0.24f));
            t.addView(plus);
            t.addView(ui.gap(1, 18));
            TextView add = ui.text("Добавить", textSize, ui.dim, ui.regular());
            add.setGravity(Gravity.CENTER);
            t.addView(add, wide());
            t.setContentDescription("Добавить приложение");
            return t;
        }
        ImageView v = new ImageView(this);
        v.setImageBitmap(a.icon);
        v.setColorFilter(iconFilter());
        t.addView(v, Ui.lp(ui.px(iconSize), ui.px(iconSize), 0));
        t.addView(ui.gap(1, 18));
        TextView s = ui.text(a.label, textSize, ui.text, ui.regular());
        s.setGravity(Gravity.CENTER);
        t.addView(s, wide());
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
        if (date != null) set(date, new SimpleDateFormat("EEEE, d MMMM", RU).format(d));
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

    @Override public void onGps() {
        if (speed == null) return;
        set(speed, gps.hasFix() ? String.valueOf(Math.round(gps.speed)) : car.canSpeed() > 0 ? String.valueOf(car.canSpeed()) : "–");
        boolean any = gps.hasFix() || gps.km() > 0;
        set(trip, any ? String.format(RU, gps.km() < 100 ? "%.1f" : "%.0f", gps.km()) : "–");
        set(tripTime, any ? gps.minutes() / 60 + String.format(RU, ":%02d", gps.minutes() % 60) : "–");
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
        if (busText != null) { busText = null; car.watch(false); }
        placeNavigator();
    }

    /** Полноэкранная подложка с заголовком и крестиком; возвращает место под содержимое. */
    private LinearLayout openOverlay(String heading) {
        closeOverlay();
        navWindow.hide();       // окно карты лежит поверх нашего экрана
        overlay = new FrameLayout(this);
        overlay.setClickable(true);
        overlay.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ui.bgTop, ui.bgBottom}));
        overlay.setPadding(content.getPaddingLeft(), content.getPaddingTop(), content.getPaddingRight(), content.getPaddingBottom());
        LinearLayout page = ui.col();
        page.setPadding(ui.px(56), ui.px(24), ui.px(56), 0);
        LinearLayout head = ui.row();
        head.addView(ui.text(heading, 46, ui.text, ui.medium()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView x = ui.icon(R.drawable.ic_close, 150, ui.text);
        x.setPadding(ui.px(43), ui.px(43), ui.px(43), ui.px(43));
        x.setContentDescription("Закрыть");
        x.setBackground(ui.button(0, 0, 22));
        x.setFocusable(true);
        x.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeOverlay(); }
        });
        head.addView(x);
        page.addView(head, wide());
        page.addView(ui.gap(1, 16));
        overlay.addView(page, match());
        root.addView(overlay, match());
        return page;
    }

    private void showApps() {
        showGrid("Приложения", null);
    }

    private void showGrid(String heading, final Pick pick) {
        LinearLayout page = openOverlay(heading);
        final List<Apps.App> list = apps.all;
        GridView g = new GridView(this);
        g.setNumColumns(narrow ? 4 : 7);
                g.setSelector(ui.button(0, 0, 22));
        g.setClipToPadding(false);
        g.setPadding(0, 0, 0, ui.px(40));
        g.setOverScrollMode(View.OVER_SCROLL_NEVER);
        g.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return list.size(); }
            @Override public Object getItem(int i) { return list.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                View t = tile(list.get(i), 124, 28);
                t.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(250)));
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
        r.setBackground(ui.button(ui.panel, ui.panelEdge, 22));
        r.setFocusable(true);
        r.addView(ui.text(name, 34, ui.text, ui.regular()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (value != null) r.addView(ui.text(value, 32, ui.dim, ui.regular()));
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
                navWindow.want(!navWindow.active());
                showRoute();
                showSettings();
            }
        });
        if (!navWindow.active() || !player.allowed())
            rowItem(l, "Трек и повороты на главном экране", player.notifications() ? "Включены" : "Нужно разрешение", new Runnable() {
                @Override public void run() { openMediaAccess(); }
            });
        rowItem(l, "Скорость по GPS", gps.allowed() ? "Включена" : "Нужно разрешение", new Runnable() {
            @Override public void run() { fixGps(); }
        });
        rowItem(l, "Данные машины", null, new Runnable() { @Override public void run() { showBus(); } });
        final android.content.ComponentName stock = Sys.get.system() ? Sys.get.stock(this) : null;
        if (stock != null) rowItem(l, "Вернуть штатную оболочку", null, new Runnable() {
            @Override public void run() {
                navWindow.hide();
                Sys.get.setHome(HomeActivity.this, stock);
            }
        });
        else rowItem(l, "Главный экран по умолчанию", "Веста или штатный", new Runnable() {
            @Override public void run() {
                if (!apps.launch(new Intent(Settings.ACTION_HOME_SETTINGS))) toast("На этой прошивке нет такого экрана");
            }
        });
        rowItem(l, "Настройки Android", null, new Runnable() {
            @Override public void run() { apps.launch(new Intent(Settings.ACTION_SETTINGS)); }
        });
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
