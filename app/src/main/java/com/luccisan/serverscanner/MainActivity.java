package com.luccisan.serverscanner;

import android.app.Activity;
import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.LinearGradient;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.ProgressBar;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;

public class MainActivity extends Activity {
    private static final int BG = 0xFF040A1C;
    private static final int PANEL = 0xC4091636;
    private static final int BLUE = 0xFF6CAFFF;
    private static final int CYAN = 0xFF9ED7EE;
    private static final int GOLD = 0xFFC5D0E0;
    private static final int WHITE = 0xFFEAF2FF;
    private static final int MUTED = 0xFF91A4BF;
    private static final int VPN_REQUEST_CODE = 8041;
    private static final String PREFS = "lucci_ui";
    private static final String KEY_REGION = "selected_region";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String selectedTab = "HOME";
    private String selectedRegion = "frankfurt";
    private boolean soundsEnabled = true;
    private long connectedSince = 0L;
    private LinearLayout content;
    private LinearLayout nav;
    private TextView statusValue;
    private TextView engineBadge;
    private TextView blockHint;
    private boolean measuring;
    private String autoSummary = "";
    private TextView regionValue;
    private TextView serverCountValue;
    private TextView connectionTimeValue;
    private TextView downloadSpeedInfoValue;
    private TextView uploadSpeedInfoValue;
    private TextView activationLabel;
    private EnergyButton activationButton;
    private ToneGenerator tones;
    private LucciBackdrop backdrop;
    private TextView lucciFormLabel;
    private final Runnable refreshTask = new Runnable() {
        @Override public void run() {
            refreshLiveValues();
            handler.postDelayed(this, 1000L);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        selectedRegion = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(KEY_REGION, "frankfurt");
        soundsEnabled = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean("sounds_enabled", true);
        autoSummary = getSharedPreferences(PREFS, MODE_PRIVATE).getString("auto_summary", "");
        showSplash();
    }

    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(refreshTask);
        handler.post(refreshTask);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(refreshTask);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (tones != null) { tones.release(); tones = null; }
        super.onDestroy();
    }

    private void showSplash() {
        FrameLayout splash = new FrameLayout(this);
        splash.setBackgroundColor(BG);

        // The splash uses the same full-resolution human artwork as the standby state.
        LucciBackdrop atmosphere = new LucciBackdrop(this);
        splash.addView(atmosphere, new FrameLayout.LayoutParams(-1, -1));

        TextView cp0 = label("CP0  /  SPECIAL OPERATIONS", 9, GOLD, true);
        cp0.setLetterSpacing(.22f);
        cp0.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams cp0Params =
                new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        cp0Params.topMargin = dp(30);
        splash.addView(cp0, cp0Params);

        LinearLayout brandStack = new LinearLayout(this);
        brandStack.setOrientation(LinearLayout.VERTICAL);
        brandStack.setGravity(Gravity.CENTER);
        TextView brand = label("LUCCI", 38, WHITE, true);
        brand.setLetterSpacing(.24f);
        brand.setShadowLayer(dp(12), 0f, 0f, 0xAA071A33);
        brandStack.addView(brand);
        TextView sub = label("SERVER SCANNER", 13, GOLD, true);
        sub.setLetterSpacing(.28f);
        sub.setGravity(Gravity.CENTER);
        brandStack.addView(sub);
        FrameLayout.LayoutParams brandParams =
                new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        brandParams.bottomMargin = dp(104);
        splash.addView(brandStack, brandParams);

        TextView loadingLabel = label("INITIALIZING", 9, 0xFFD7E5F3, true);
        loadingLabel.setLetterSpacing(.22f);
        loadingLabel.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams loadingLabelParams =
                new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        loadingLabelParams.bottomMargin = dp(64);
        splash.addView(loadingLabel, loadingLabelParams);

        ProgressBar progress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgress(0);
        progress.setIndeterminate(false);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(GOLD));
        progress.setProgressBackgroundTintList(
                android.content.res.ColorStateList.valueOf(0x665D6D82));
        FrameLayout.LayoutParams progressParams =
                new FrameLayout.LayoutParams(dp(212), dp(3),
                        Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        progressParams.bottomMargin = dp(43);
        splash.addView(progress, progressParams);

        brandStack.setAlpha(0f);
        brandStack.setTranslationY(dp(12));
        brandStack.animate().alpha(1f).translationY(0f).setStartDelay(180L)
                .setDuration(760L).setInterpolator(new DecelerateInterpolator()).start();
        cp0.setAlpha(0f);
        cp0.animate().alpha(1f).setDuration(600L).start();

        ValueAnimator loading = ValueAnimator.ofInt(0, 100);
        loading.setDuration(3000L);
        loading.addUpdateListener(a -> progress.setProgress((Integer) a.getAnimatedValue()));
        loading.start();

        setContentView(splash);
        handler.postDelayed(this::buildMainScreen, 3000L);
    }

        private void buildMainScreen() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        // Animated character layer behind the whole interface.
        backdrop = new LucciBackdrop(this);
        backdrop.setActive(ObservedEndpointStore.isRunning(this));
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        root.addView(shell, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(19), dp(8), dp(19), dp(7));
        TextView brand = label("LUCCI", 23, WHITE, true);
        brand.setLetterSpacing(.18f);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView subtitle = label("CP0  /  SERVER SCANNER", 9, GOLD, true);
        subtitle.setLetterSpacing(.10f);
        header.addView(subtitle);
        shell.addView(header, new LinearLayout.LayoutParams(-1, dp(52)));

        View headerRule = new View(this);
        headerRule.setBackgroundColor(0x332F4A64);
        shell.addView(headerRule, new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(13), dp(16), dp(20));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(dp(7), dp(6), dp(7), dp(6));
        nav.setBackground(rounded(0xF20A111D, 0xFF263A51, 19));
        LinearLayout.LayoutParams navParams =
                new LinearLayout.LayoutParams(-1, dp(68));
        navParams.setMargins(dp(13), dp(4), dp(13), dp(9));
        shell.addView(nav, navParams);

        renderPage();
        setContentView(root);
        refreshLiveValues();
    }

        private void renderPage() {
        if (content == null) return;
        content.removeAllViews();
        // Full artwork on the home page; dimmed on text-heavy pages.
        content.setBackgroundColor("HOME".equals(selectedTab) ? 0x00000000 : 0xCC040A1C);
        lucciFormLabel = null;
        activationButton = null;
        statusValue = null;
        if ("HOME".equals(selectedTab)) renderHome();
        else if ("REGIONS".equals(selectedTab)) renderRegions();
        else renderInfo();
        renderNavigation();
    }

    private void renderHome() {
        boolean running = ObservedEndpointStore.isRunning(this);

        // Clear window at the top so the character's face stays visible.
        FrameLayout hero = new FrameLayout(this);
        content.addView(hero, new LinearLayout.LayoutParams(-1, dp(250)));

        TextView formBadge = label(running ? "LEOPARD FORM  /  ONLINE" : "HUMAN FORM  /  STANDBY",
                9, running ? 0xFF8CE8C2 : GOLD, true);
        formBadge.setGravity(Gravity.CENTER);
        formBadge.setPadding(dp(11), dp(6), dp(11), dp(6));
        formBadge.setBackground(rounded(0xD90A111D, 0x664D6279, 20));
        hero.addView(formBadge, new FrameLayout.LayoutParams(-2, -2,
                Gravity.BOTTOM | Gravity.START));
        lucciFormLabel = formBadge;
        if (backdrop != null) backdrop.setActive(running);

        TextView heading = label("CONTROL CENTER", 20, WHITE, true);
        heading.setLetterSpacing(.035f);
        content.addView(heading);
        TextView caption = label("LIVE DISCOVERY  •  REGION BLOCKING", 9, GOLD, true);
        caption.setLetterSpacing(.08f);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(-1, -2);
        captionParams.topMargin = dp(3);
        content.addView(caption, captionParams);

        LinearLayout status = panel();
        status.setPadding(dp(14), dp(11), dp(14), dp(11));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = dp(13);
        content.addView(status, statusParams);
        rowTitle(status, "ENGINE STATUS", running ? "ACTIVE" : "STANDBY");
        engineBadge = (TextView) ((LinearLayout) status.getChildAt(0)).getChildAt(1);
        statusValue = label(running ? "●  DISCOVERY RUNNING" : "○  READY TO ACTIVATE",
                12, running ? 0xFF83E0B0 : 0xFFD1D9E4, true);
        LinearLayout.LayoutParams statusValueParams = new LinearLayout.LayoutParams(-1, -2);
        statusValueParams.topMargin = dp(6);
        status.addView(statusValue, statusValueParams);

        addBlockingControls();

        activationButton = new EnergyButton(this);
        activationButton.setActive(running);
        activationButton.setOnClickListener(v -> {
            playTone();
            toggleEngine();
        });
        LinearLayout.LayoutParams activationParams =
                new LinearLayout.LayoutParams(dp(132), dp(132));
        activationParams.gravity = Gravity.CENTER_HORIZONTAL;
        activationParams.topMargin = dp(9);
        content.addView(activationButton, activationParams);

        activationLabel = label(running ? "TAP TO DEACTIVATE" : measuring ? "MEASURING SERVERS…" : "TAP TO ACTIVATE",
                9, MUTED, true);
        activationLabel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams activationLabelParams =
                new LinearLayout.LayoutParams(-1, -2);
        activationLabelParams.topMargin = dp(2);
        content.addView(activationLabel, activationLabelParams);

        LinearLayout metrics = new LinearLayout(this);
        metrics.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams metricsParams =
                new LinearLayout.LayoutParams(-1, -2);
        metricsParams.topMargin = dp(14);
        content.addView(metrics, metricsParams);
        metrics.addView(metric("SELECTED REGION", activeRegionLabel(), 0),
                new LinearLayout.LayoutParams(0, dp(96), 1f));
        metrics.addView(metric("SERVERS FOUND", discoveredCount(), 0),
                new LinearLayout.LayoutParams(0, dp(96), 1f));

        LinearLayout metrics2 = new LinearLayout(this);
        metrics2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams metrics2Params =
                new LinearLayout.LayoutParams(-1, -2);
        metrics2Params.topMargin = dp(8);
        content.addView(metrics2, metrics2Params);
        metrics2.addView(metric("CONNECTION TIME", connectionDuration(), 1),
                new LinearLayout.LayoutParams(0, dp(96), 1f));
        metrics2.addView(metric("NETWORK SPEED", NetworkSpeedMonitor.getDisplayValue(), 2),
                new LinearLayout.LayoutParams(0, dp(96), 1f));
    }

    private void renderRegions() {
        content.addView(label("GLOBAL REGION SELECTOR", 19, WHITE, true));
        addGap(content, 4);
        content.addView(label("ROTATING EARTH  /  DRAG TO ROTATE  •  PINCH TO ZOOM", 9, MUTED, true));
        GlobeView globe = new GlobeView(this);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, dp(340));
        gp.topMargin = dp(10);
        content.addView(globe, gp);

        LinearLayout selectedCard = panel();
        selectedCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams scp = new LinearLayout.LayoutParams(-1, -2);
        scp.topMargin = dp(8);
        content.addView(selectedCard, scp);
        rowTitle(selectedCard, "CURRENT REGION", autoMode() ? "AUTO" : "MANUAL");
        selectedCard.addView(label(activeRegionLabel().toUpperCase(), 17, CYAN, true));

        Button regionMenu = actionButton("SELECT REGION  •  " + regionName().toUpperCase() + "  ▾");
        LinearLayout.LayoutParams menuParams = new LinearLayout.LayoutParams(-1, dp(48));
        menuParams.topMargin = dp(12);
        content.addView(regionMenu, menuParams);
        regionMenu.setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(this, regionMenu);
            menu.getMenu().add("Middle East & North Africa — Frankfurt").setOnMenuItemClickListener(item -> { chooseRegion("frankfurt"); return true; });
            menu.getMenu().add("Europe — Frankfurt").setOnMenuItemClickListener(item -> { chooseRegion("frankfurt"); return true; });
            menu.getMenu().add("East Asia — Tokyo").setOnMenuItemClickListener(item -> { chooseRegion("tokyo"); return true; });
            menu.getMenu().add("North America — Oregon").setOnMenuItemClickListener(item -> { chooseRegion("oregon"); return true; });
            menu.show();
        });
        TextView note = label("Choosing a region here switches to manual mode: while running, only that region is kept.", 10, MUTED, false);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2);
        np.topMargin = dp(10);
        content.addView(note, np);
    }

    private View regionChoice(String area, String serverRegion, String id) {
        boolean selected = selectedRegion.equals(id);
        LinearLayout item = panel();
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(14), dp(10), dp(14), dp(10));
        item.setBackground(rounded(selected ? 0xDD102E52 : 0xCC101B2D,
                selected ? CYAN : 0x664C7199, 15));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(66));
        p.topMargin = dp(8);
        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        textColumn.setGravity(Gravity.CENTER_VERTICAL);
        item.addView(textColumn, new LinearLayout.LayoutParams(0, -1, 1f));
        textColumn.addView(label(area, 11, WHITE, true));
        TextView sub = label("Preferred match region", 9, MUTED, false);
        LinearLayout.LayoutParams subp = new LinearLayout.LayoutParams(-1, -2);
        subp.topMargin = dp(3);
        textColumn.addView(sub, subp);
        TextView badge = label((selected ? "SELECTED  " : "") + serverRegion + (selected ? "  ✓" : ""), 10,
                selected ? CYAN : MUTED, true);
        item.addView(badge);
        item.setOnClickListener(v -> {
            item.animate().scaleX(.985f).scaleY(.985f).setDuration(80).withEndAction(() ->
                    item.animate().scaleX(1f).scaleY(1f).setDuration(120).start()).start();
            chooseRegion(id);
        });
        content.addView(item, p);
        return item;
    }

    private boolean autoMode() {
        return getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(RegionBlocker.KEY_AUTO, true);
    }

    private void applyBlocking() {
        RegionBlocker.configureFrom(getSharedPreferences(PREFS, MODE_PRIVATE));
    }

    private String activeRegionLabel() {
        if (!autoMode()) return regionName();
        java.util.Set<String> allowed = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getStringSet(RegionBlocker.KEY_AUTO_ALLOWED, null);
        if (allowed == null) return "Auto";
        StringBuilder out = new StringBuilder();
        for (String region : AutoRegionSelector.REGIONS) {
            if (!allowed.contains(region)) continue;
            if (out.length() > 0) out.append(" + ");
            out.append(displayName(region));
        }
        return out.toString();
    }

    private static String displayName(String region) {
        if ("tokyo".equals(region)) return "Tokyo";
        if ("oregon".equals(region)) return "Oregon";
        return "Frankfurt";
    }

    private String blockingHint() {
        String state = ObservedEndpointStore.isRunning(this)
                ? "المسموح: " + activeRegionLabel() + " • المحجوب: " + RegionBlocker.droppedCount()
                : autoMode() ? "تلقائي: يقيس السيرفرات عند التشغيل ويحجب الضعيفة"
                : "يدوي: يبقي " + regionName() + " فقط عند التشغيل";
        if (autoMode() && !autoSummary.isEmpty()) state += "\n" + autoSummary;
        return state + "\nقد يمنع الحجب العثور على مباراة أو يقطعها. أوقف التشغيل إن حدث ذلك.";
    }

    private void addBlockingControls() {
        boolean auto = autoMode();
        Button mode = actionButton(auto ? "وضع الحجب: تلقائي — اضغط لليدوي"
                : "وضع الحجب: يدوي — اضغط للتلقائي");
        mode.setOnClickListener(v -> {
            if (measuring) return;
            playTone();
            if (!auto && ObservedEndpointStore.isRunning(this)) {
                // Measure first so a stale result is never applied to a live match.
                measureThen(() -> setAutoMode(true));
            } else {
                setAutoMode(!auto);
            }
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(12);
        content.addView(mode, p);
        TextView hint = label(blockingHint(), 10, MUTED, false);
        blockHint = hint;
        hint.setPadding(0, dp(6), 0, 0);
        content.addView(hint);
    }

    private void setAutoMode(boolean auto) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putBoolean(RegionBlocker.KEY_AUTO, auto).apply();
        applyBlocking();
        renderPage();
    }

    private void measureThen(Runnable next) {
        measuring = true;
        autoSummary = "جارٍ قياس البينق…";
        refreshLiveValues();
        new Thread(() -> {
            RegionProber.Report report = null;
            try {
                report = RegionProber.run(getApplicationContext());
            } catch (Exception ignored) { }
            RegionProber.Report result = report;
            handler.post(() -> {
                measuring = false;
                if (isFinishing() || isDestroyed()) return;
                saveMeasurement(result);
                next.run();
                renderPage();
                refreshLiveValues();
            });
        }, "lucci-region-probe").start();
    }

    private void saveMeasurement(RegionProber.Report report) {
        java.util.Set<String> allowed = new java.util.HashSet<>(AutoRegionSelector.allowed(
                report == null ? new java.util.ArrayList<>() : report.stats));
        StringBuilder summary = new StringBuilder();
        boolean anyReachable = false;
        if (report != null) {
            for (AutoRegionSelector.Stats s : report.stats) {
                anyReachable |= s.reachable();
                summary.append(displayName(s.region)).append(": ");
                if (s.reachable()) {
                    summary.append(s.pingMs).append("ms ±").append(s.jitterMs)
                            .append(" فقد ").append(s.lossPercent).append('%');
                    if (report.estimated.contains(s.region)) summary.append(" (تقديري)");
                } else {
                    summary.append("لا رد");
                }
                summary.append(allowed.contains(s.region) ? " ✓" : " ✗").append('\n');
            }
        }
        if (!anyReachable) summary.append("تعذر القياس، لن يُحجب شيء.");
        autoSummary = summary.toString().trim();
        android.content.SharedPreferences.Editor editor =
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putStringSet(RegionBlocker.KEY_AUTO_ALLOWED, allowed)
                        .putString("auto_summary", autoSummary);
        if (report != null) editor.putStringSet(RegionBlocker.KEY_PROBED_HOSTS, report.hosts);
        editor.apply();
    }

    private void chooseRegion(String id) {
        selectedRegion = id;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_REGION, id)
                .putBoolean(RegionBlocker.KEY_AUTO, false).apply();
        applyBlocking();
        playTone();
        renderPage();
    }

    private void renderServers() {
        content.addView(label("DISCOVERED SERVERS", 19, WHITE, true));
        addGap(content, 4);
        content.addView(label("REGION  /  " + regionName().toUpperCase(), 10, CYAN, true));
        LinearLayout summary = panel();
        LinearLayout.LayoutParams sumP = new LinearLayout.LayoutParams(-1, -2);
        sumP.topMargin = dp(12);
        content.addView(summary, sumP);
        rowTitle(summary, "OBSERVED MATCH ENDPOINTS", "LOCAL");
        summary.addView(label(discoveredCount() + " discovered records", 18, WHITE, true));
        summary.addView(label("Records are created from observed OPBR match-pattern DNS names.", 10, MUTED, false));

        LinearLayout details = panel();
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(-1, -2);
        dp2.topMargin = dp(10);
        content.addView(details, dp2);
        details.addView(label("MATCH SERVER PATTERN", 10, CYAN, true));
        addGap(details, 6);
        details.addView(label("obr-{region}-act-{number}.bounty-rush.com", 12, WHITE, true));
        addGap(details, 8);
        details.addView(label("Selected region: " + regionName(), 11, MUTED, false));
        addGap(details, 5);
        details.addView(label("Login, gateway and shared game services are not listed as match servers.", 10, MUTED, false));

        content.addView(label("MATCH HOSTNAMES", 11, CYAN, true));
        JSONArray records = ServerDiscoveryStore.snapshot(this);
        int shown = 0;
        for (int i = 0; i < records.length(); i++) {
            org.json.JSONObject item = records.optJSONObject(i);
            if (item == null) continue;
            String token = item.optString("regionToken", "unknown").toLowerCase(java.util.Locale.ROOT);
            if (!selectedRegion.equals(token)) continue;
            String hostname = item.optString("hostname", "");
            if (hostname.isEmpty()) continue;
            LinearLayout server = panel();
            server.setPadding(dp(11), dp(10), dp(11), dp(10));
            LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-1, -2);
            row.topMargin = dp(7);
            content.addView(server, row);
            server.addView(label(hostname, 10, WHITE, true));
            TextView observations = label(item.optInt("observations", 1) + " observations  •  DETECTED", 9, MUTED, false);
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, -2);
            op.topMargin = dp(5);
            server.addView(observations, op);
            shown++;
        }
        if (shown == 0) {
            LinearLayout empty = panel();
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, -2);
            ep.topMargin = dp(7);
            content.addView(empty, ep);
            empty.addView(label("NO MATCH SERVERS DETECTED YET", 10, MUTED, true));
            empty.addView(label("The list will populate when the scanner observes matching DNS records.", 10, MUTED, false));
        }
        TextView note = label("While running, match servers outside the allowed regions are blocked.", 10, MUTED, false);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2);
        np.topMargin = dp(10);
        content.addView(note, np);
    }

    private void renderInfo() {
        content.addView(label("APPLICATION INFO", 19, WHITE, true));
        addGap(content, 10);
        LinearLayout info = panel();
        content.addView(info);
        infoRow(info, "APPLICATION", "LUCCI SERVER SCANNER");
        infoRow(info, "VERSION", BuildConfig.VERSION_NAME);
        infoRow(info, "SELECTED REGION", regionName());
        infoRow(info, "DISCOVERED SERVERS", discoveredCount());
        infoRow(info, "CONNECTION TIME", connectionDuration());
        infoRow(info, "LAST ACTIVITY", "Passive discovery");
        downloadSpeedInfoValue = infoRow(info, "DOWNLOAD SPEED", NetworkSpeedMonitor.getDownloadValue());
        uploadSpeedInfoValue = infoRow(info, "UPLOAD SPEED", NetworkSpeedMonitor.getUploadValue());
        Button sound = actionButton("SOUND: " + (soundsEnabled ? "ON" : "OFF"));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(46));
        bp.topMargin = dp(12);
        info.addView(sound, bp);
        sound.setOnClickListener(v -> {
            soundsEnabled = !soundsEnabled;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("sounds_enabled", soundsEnabled).apply();
            playTone();
            renderPage();
        });
        Button diagnostic = actionButton("COPY DIAGNOSTIC REPORT");
        LinearLayout.LayoutParams d = new LinearLayout.LayoutParams(-1, dp(46));
        d.topMargin = dp(8);
        info.addView(diagnostic, d);
        diagnostic.setOnClickListener(v -> copyDiagnostics());

        addGap(content, 14);
        content.addView(label("SERVER DISCOVERY", 16, WHITE, true));
        addGap(content, 6);
        LinearLayout servers = panel();
        content.addView(servers);
        rowTitle(servers, "OBSERVED MATCH ENDPOINTS", "LOCAL");
        servers.addView(label(discoveredCount() + " discovered records", 17, WHITE, true));
        servers.addView(label("Only observed OPBR match-pattern hostnames are listed. Login, gateway and shared services are excluded.", 10, MUTED, false));
        addGap(servers, 8);
        servers.addView(label("obr-{region}-act-{number}.bounty-rush.com", 11, CYAN, true));
        JSONArray records = ServerDiscoveryStore.snapshot(this);
        int shown = 0;
        for (int i = 0; i < records.length(); i++) {
            org.json.JSONObject item = records.optJSONObject(i);
            if (item == null) continue;
            String hostname = item.optString("hostname", "");
            if (hostname.isEmpty()) continue;
            String token = item.optString("regionToken", "unknown").toLowerCase(java.util.Locale.ROOT);
            if (!selectedRegion.equals(token)) continue;
            TextView host = label(hostname + "  •  " + item.optInt("observations", 1) + " obs.", 10, WHITE, true);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
            hp.topMargin = dp(7);
            servers.addView(host, hp);
            shown++;
        }
        if (shown == 0) servers.addView(label("No match servers detected for this region yet.", 10, MUTED, false));
        servers.addView(label("While running, match servers outside the allowed regions are blocked.", 9, MUTED, false));
    }

    private void renderNavigation() {
        nav.removeAllViews();
        addNavItem("HOME", 0);
        addNavItem("REGIONS", 1);
        addNavItem("INFO", 3);
    }

    private void addNavItem(String tab, int iconType) {
        LinearLayout item = new LinearLayout(this);
        item.setGravity(Gravity.CENTER);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(3), dp(4), dp(3), dp(3));
        boolean active = selectedTab.equals(tab);
        NavGlyph icon = new NavGlyph(this, iconType, active);
        item.addView(icon, new LinearLayout.LayoutParams(dp(25), dp(25)));
        TextView text = label(tab, 9, active ? WHITE : 0xFF9DAFC5, true);
        text.setGravity(Gravity.CENTER);
        text.setLetterSpacing(.05f);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, dp(19));
        tp.topMargin = dp(3);
        item.addView(text, tp);
        nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1f));
        item.setOnClickListener(v -> {
            selectedTab = tab;
            playTone();
            renderPage();
        });
    }

    private void toggleEngine() {
        if (ObservedEndpointStore.isRunning(this)) {
            Intent stop = new Intent(this, DnsMonitorVpnService.class).setAction(DnsMonitorVpnService.ACTION_STOP);
            try {
                startService(stop);
                Toast.makeText(this, "Stopping LUCCI…", Toast.LENGTH_SHORT).show();
                handler.postDelayed(this::refreshLiveValues, 700L);
            } catch (Exception e) {
                Toast.makeText(this, "Unable to stop the VPN service.", Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (measuring) return;
        Intent prepare = VpnService.prepare(this);
        if (prepare != null) startActivityForResult(prepare, VPN_REQUEST_CODE);
        else startWithBlocking();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VPN_REQUEST_CODE) {
            if (resultCode == RESULT_OK) startWithBlocking();
            else Toast.makeText(this, "VPN permission was not granted.", Toast.LENGTH_LONG).show();
        }
    }

    // Ask Android to stop battery optimisation from killing the running engine.
    private void requestBatteryExemption() {
        android.os.PowerManager power = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        if (power == null || power.isIgnoringBatteryOptimizations(getPackageName())) return;
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    android.net.Uri.parse("package:" + getPackageName())));
        } catch (Exception ignored) {
            Toast.makeText(this, "اضبط بطارية LUCCI على «بلا قيود» من إعدادات التطبيق.", Toast.LENGTH_LONG).show();
        }
    }

    private void startWithBlocking() {
        if (autoMode()) measureThen(this::startVpnEngine);
        else startVpnEngine();
    }

    private void startVpnEngine() {
        Intent service = new Intent(this, DnsMonitorVpnService.class).setAction(DnsMonitorVpnService.ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service); else startService(service);
            connectedSince = System.currentTimeMillis();
            Toast.makeText(this, "LUCCI activation requested.", Toast.LENGTH_SHORT).show();
            handler.postDelayed(this::refreshLiveValues, 1200L);
            requestBatteryExemption();
        } catch (Exception e) {
            Toast.makeText(this, "Unable to start LUCCI: " + e.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
        }
    }

    private void refreshLiveValues() {
        if (isFinishing() || isDestroyed()) return;
        boolean running = ObservedEndpointStore.isRunning(this);
        if (engineBadge != null) engineBadge.setText(running ? "ACTIVE" : "STANDBY");
        if (blockHint != null) blockHint.setText(blockingHint());
        if (statusValue != null) {
            statusValue.setText(running ? "● SYSTEM ACTIVE  /  DISCOVERY RUNNING" : "○ SYSTEM STANDBY");
            statusValue.setTextColor(running ? 0xFF83E0B0 : MUTED);
        }
        if (activationButton != null) activationButton.setActive(running);
        if (backdrop != null) backdrop.setActive(running);
        if (activationLabel != null) activationLabel.setText(running ? "TAP TO DEACTIVATE"
                : measuring ? "MEASURING SERVERS…" : "TAP TO ACTIVATE");
        if (lucciFormLabel != null) {
            lucciFormLabel.setText(running ? "LEOPARD FORM  /  ONLINE" : "HUMAN FORM  /  STANDBY");
            lucciFormLabel.setTextColor(running ? 0xFF8CE8C2 : GOLD);
        }
        if (downloadSpeedInfoValue != null) downloadSpeedInfoValue.setText(NetworkSpeedMonitor.getDownloadValue());
        if (uploadSpeedInfoValue != null) uploadSpeedInfoValue.setText(NetworkSpeedMonitor.getUploadValue());
        if (running && connectedSince == 0L) connectedSince = System.currentTimeMillis();
        if (!running) connectedSince = 0L;
        NetworkSpeedMonitor.sample();
        if (content != null && "HOME".equals(selectedTab)) {
            // Rebuild only the small dashboard metrics when returning from a tab.
            TextView region = findMetricValue("SELECTED REGION");
            TextView servers = findMetricValue("SERVERS FOUND");
            TextView time = findMetricValue("CONNECTION TIME");
            TextView speed = findMetricValue("NETWORK SPEED");
            if (region != null) region.setText(activeRegionLabel());
            if (servers != null) servers.setText(discoveredCount());
            if (time != null) time.setText(connectionDuration());
            if (speed != null) speed.setText(NetworkSpeedMonitor.getDisplayValue());
        }
    }

    private TextView findMetricValue(String title) {
        if (content == null) return null;
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (!(child instanceof LinearLayout)) continue;
            LinearLayout row = (LinearLayout) child;
            for (int j = 0; j < row.getChildCount(); j++) {
                View cell = row.getChildAt(j);
                if (!(cell instanceof LinearLayout)) continue;
                LinearLayout box = (LinearLayout) cell;
                if (box.getChildCount() >= 2 && box.getChildAt(0) instanceof TextView
                        && title.equals(((TextView) box.getChildAt(0)).getText().toString())) {
                    return (TextView) box.getChildAt(1);
                }
            }
        }
        return null;
    }

    private String discoveredCount() {
        try {
            JSONArray data = ServerDiscoveryStore.snapshot(this);
            return String.valueOf(data == null ? 0 : data.length());
        } catch (Exception e) { return "0"; }
    }

    private String regionName() {
        if ("tokyo".equals(selectedRegion)) return "Tokyo";
        if ("oregon".equals(selectedRegion)) return "Oregon";
        return "Frankfurt";
    }

    private String connectionDuration() {
        if (!ObservedEndpointStore.isRunning(this) || connectedSince == 0L) return "00:00";
        long seconds = Math.max(0L, (System.currentTimeMillis() - connectedSince) / 1000L);
        return String.format(java.util.Locale.US, "%02d:%02d", seconds / 60L, seconds % 60L);
    }

    private void copyDiagnostics() {
        RelayDiagnostics.flush(this);
        String report = "LUCCI SERVER SCANNER\n"
                + "time=" + System.currentTimeMillis() + "\n"
                + "vpn_running=" + ObservedEndpointStore.isRunning(this) + "\n"
                + "selected_region=" + selectedRegion + "\n"
                + "discovered_records=" + discoveredCount() + "\n"
                + "auto_mode=" + autoMode() + "\n"
                + "allowed=" + activeRegionLabel() + "\n"
                + "measurement=\n" + autoSummary + "\n"
                + "blocked_packets=" + RegionBlocker.droppedCount() + "\n"
                + "known_server_ips=\n" + RegionBlocker.summary()
                + "udp_5111_6001=\n" + PreMatchUdpProbeTracker.snapshot(this).optJSONArray("endpoints") + "\n"
                + "events_newest_first=\n" + RelayDiagnostics.getEvents(this).toString();
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("LUCCI diagnostics", report));
            Toast.makeText(this, "Diagnostic report copied.", Toast.LENGTH_LONG).show();
        }
    }

    private void playTone() {
        if (!soundsEnabled) return;
        try {
            if (tones == null) tones = new ToneGenerator(AudioManager.STREAM_SYSTEM, 30);
            tones.startTone(ToneGenerator.TONE_PROP_BEEP, 65);
        } catch (Exception ignored) { }
    }

    private LinearLayout panel() {
        ClawPanelLayout box = new ClawPanelLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(20), dp(12));
        box.setBackground(rounded(PANEL, 0xFF263A52, 17));
        return box;
    }

    // Decorative three-mark claw engraving on panel edges, inspired by the user's
    // parchment reference. The marks stay in the border zone and never cross text.
    private final class ClawPanelLayout extends LinearLayout {
        private final Paint scratch = new Paint(Paint.ANTI_ALIAS_FLAG);
        ClawPanelLayout(Activity context) {
            super(context);
            setWillNotDraw(false);
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            if (w <= dp(28) || h <= dp(28)) return;
            canvas.save();
            Path clip = new Path();
            clip.addRoundRect(new RectF(0, 0, w, h), dp(17), dp(17), Path.Direction.CW);
            canvas.clipPath(clip);
            // Four parallel claw tears, drawn behind the panel text.
            float len = Math.min(w * .95f, h * 2.4f);
            float gap = Math.min(dp(24), h * .26f);
            float cx = w * .62f, cy = h * .5f;
            canvas.rotate(-36f, cx, cy);
            for (int i = 0; i < 4; i++) {
                float y = cy + (i - 1.5f) * gap;
                float shift = (i % 2 == 0 ? -1f : 1f) * len * .05f;
                float half = len * (i == 0 || i == 3 ? .42f : .52f);
                float thick = gap * .24f;
                Path tear = tear(cx + shift, y, half, thick);
                scratch.setStyle(Paint.Style.STROKE);
                scratch.setStrokeJoin(Paint.Join.ROUND);
                scratch.setStrokeWidth(dp(7));
                scratch.setColor(0x307A3CFF);
                canvas.drawPath(tear, scratch);
                scratch.setStrokeWidth(dp(3));
                scratch.setColor(0x809A6BFF);
                canvas.drawPath(tear, scratch);
                scratch.setStyle(Paint.Style.FILL);
                scratch.setColor(0xF0080318);
                canvas.drawPath(tear, scratch);
                // Bright lip along the lower edge of each tear.
                scratch.setStyle(Paint.Style.STROKE);
                scratch.setStrokeWidth(dp(1.2f));
                scratch.setColor(0xB0E9DCFF);
                canvas.drawPath(tear(cx + shift, y + thick + dp(1), half * .7f, dp(.6f)), scratch);
            }
            canvas.restore();
        }

        private Path tear(float cx, float cy, float half, float thick) {
            Path p = new Path();
            p.moveTo(cx - half, cy);
            p.lineTo(cx - half * .45f, cy - thick * .65f);
            p.lineTo(cx - half * .38f, cy - thick * .45f);
            p.lineTo(cx + half * .15f, cy - thick);
            p.lineTo(cx + half * .55f, cy - thick * .6f);
            p.lineTo(cx + half, cy);
            p.lineTo(cx + half * .4f, cy + thick * .7f);
            p.lineTo(cx + half * .3f, cy + thick * .5f);
            p.lineTo(cx - half * .2f, cy + thick);
            p.close();
            return p;
        }
    }

        private LinearLayout metric(String title, String value, int index) {
        LinearLayout box = panel();
        box.setPadding(dp(11), dp(10), dp(10), dp(10));
        TextView t = label(title, 9, MUTED, true);
        t.setLetterSpacing(.04f);
        box.addView(t);
        TextView v = label(value, index == 2 ? 12 : 15, index == 2 ? CYAN : WHITE, true);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(-1, -2);
        vp.topMargin = dp(7);
        box.addView(v, vp);
        return box;
    }

    private void rowTitle(LinearLayout parent, String left, String right) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView a = label(left, 9, MUTED, true);
        row.addView(a, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(label(right, 8, CYAN, true));
        parent.addView(row);
    }

    private TextView infoRow(LinearLayout parent, String key, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        TextView k = label(key, 9, MUTED, true);
        row.addView(k, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView v = label(value, 10, WHITE, true);
        row.addView(v);
        parent.addView(row);
        View line = new View(this);
        line.setBackgroundColor(0x333B638A);
        parent.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
        return v;
    }

    private Button actionButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextColor(WHITE);
        button.setTextSize(11);
        button.setAllCaps(false);
        button.setMinHeight(dp(44));
        button.setPadding(dp(14), dp(8), dp(14), dp(8));
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setBackground(rounded(0xFF102A4D, BLUE, 13));
        return button;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return view;
    }

    private void addGap(LinearLayout parent, int dp) {
        parent.addView(new View(this), new LinearLayout.LayoutParams(1, this.dp(dp)));
    }

    private GradientDrawable rounded(int color, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1), stroke);
        return d;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }

    private final class AnimatedBackdrop extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private long started = System.currentTimeMillis();
        AnimatedBackdrop(Activity context) { super(context); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            paint.setShader(new RadialGradient(w * .72f, h * .18f, Math.max(w, h) * .72f,
                    new int[]{0x222A83FF, 0x110A2D5B, BG}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            float phase = ((System.currentTimeMillis() - started) % 12000L) / 12000f;
            for (int i = 0; i < 13; i++) {
                float x = (i * 83f + phase * 18f) % Math.max(1f, w);
                float y = (i * 137f + (float)Math.sin(phase * 6.28f + i) * 5f) % Math.max(1f, h);
                paint.setColor(i % 3 == 0 ? 0x4478C9FF : 0x225C9DDF);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(x, y, i % 4 == 0 ? dp(1.5f) : dp(1f), paint);
            }
            postInvalidateDelayed(900L);
        }
    }

        private final class EnergyButton extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean active;
        private long started=System.currentTimeMillis();
        EnergyButton(Activity context){super(context);setClickable(true);setFocusable(true);}
        void setActive(boolean value){if(active!=value){active=value;started=System.currentTimeMillis();invalidate();}}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float cx=getWidth()/2f,cy=getHeight()/2f;
            float r=Math.min(cx,cy)-dp(8);
            float phase=(System.currentTimeMillis()-started)/1000f;
            float pulse=(float)Math.sin(phase*2.4f)*dp(2);
            p.setStyle(Paint.Style.FILL);
            p.setColor(active?0x335FE5BC:0x332F91FF);
            canvas.drawCircle(cx,cy,r+dp(7)+pulse,p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2.5f));
            p.setColor(active?0xFF62E8B9:0xFF49A7FF);
            canvas.drawCircle(cx,cy,r,p);
            p.setStrokeWidth(dp(1));
            p.setColor(0x887DD9FF);
            canvas.drawCircle(cx,cy,r-dp(8),p);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx,cy,r,new int[]{0xFF1A4F82,0xFF102B4B,0xFF071321},null,Shader.TileMode.CLAMP));
            canvas.drawCircle(cx,cy,r-dp(13),p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(3));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(active?0xFF83F0C9:0xFF8BD9FF);
            canvas.drawArc(new RectF(cx-dp(29),cy-dp(29),cx+dp(29),cy+dp(29)),
                    active?45:135,270,false,p);
            canvas.drawLine(cx,cy-dp(32),cx,cy-dp(5),p);
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(dp(10));
            p.setColor(WHITE);
            canvas.drawText(active?"DEACTIVATE":"ACTIVATE",cx,cy+dp(44),p);
            postInvalidateDelayed(45L);
        }
    }

    private final class NavGlyph extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int type;
        private final boolean active;
        NavGlyph(Activity context,int type,boolean active){super(context);this.type=type;this.active=active;}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float w=getWidth(),h=getHeight(),cx=w/2f,cy=h/2f;
            p.setColor(active?CYAN:0xFF91A4BF);
            p.setStrokeWidth(dp(1.8f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStyle(Paint.Style.STROKE);
            Path path=new Path();
            if(type==0){
                path.moveTo(w*.16f,h*.48f);path.lineTo(cx,h*.16f);path.lineTo(w*.84f,h*.48f);
                path.moveTo(w*.28f,h*.43f);path.lineTo(w*.28f,h*.84f);path.lineTo(w*.72f,h*.84f);path.lineTo(w*.72f,h*.43f);
                canvas.drawPath(path,p);canvas.drawRect(w*.44f,h*.62f,w*.56f,h*.84f,p);
            }else if(type==1){
                canvas.drawCircle(cx,cy,Math.min(w,h)*.36f,p);
                canvas.drawOval(w*.34f,h*.14f,w*.66f,h*.86f,p);
                canvas.drawLine(w*.16f,cy,w*.84f,cy,p);
                canvas.drawArc(w*.18f,h*.32f,w*.82f,h*.68f,0,180,false,p);
            }else if(type==2){
                canvas.drawRoundRect(w*.18f,h*.18f,w*.82f,h*.38f,dp(3),dp(3),p);
                canvas.drawRoundRect(w*.18f,h*.44f,w*.82f,h*.64f,dp(3),dp(3),p);
                canvas.drawRoundRect(w*.18f,h*.70f,w*.82f,h*.90f,dp(3),dp(3),p);
            }else{
                canvas.drawCircle(cx,cy,Math.min(w,h)*.38f,p);
                p.setStyle(Paint.Style.FILL);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextSize(dp(17));
                canvas.drawText("i",cx,cy+dp(6),p);
            }
        }
    }

    private final class GlobeView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ScaleGestureDetector scaleDetector;
        private final java.util.ArrayList<float[]> countryRings=new java.util.ArrayList<>();
        private float zoom=1f,longitude=0f,latitude=.18f;
        private float lastX,lastY,downX,downY;
        private boolean dragging;
        private long lastFrame=System.nanoTime();
        GlobeView(Activity context){
            super(context);
            setLayerType(View.LAYER_TYPE_HARDWARE,null);
            scaleDetector=new ScaleGestureDetector(context,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
                @Override public boolean onScale(ScaleGestureDetector d){
                    zoom=Math.max(.85f,Math.min(2.2f,zoom*d.getScaleFactor()));invalidate();return true;
                }
            });
            loadCountryData();
        }
        private void loadCountryData(){
            try{
                java.io.InputStream in=getAssets().open("countries-110m.geojson");
                java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))>0)out.write(buf,0,n);
                in.close();
                org.json.JSONObject root=new org.json.JSONObject(out.toString("UTF-8"));
                org.json.JSONArray features=root.optJSONArray("features");
                if(features==null)return;
                for(int i=0;i<features.length();i++){
                    org.json.JSONObject feature=features.optJSONObject(i);
                    if(feature==null)continue;
                    org.json.JSONObject geometry=feature.optJSONObject("geometry");
                    if(geometry==null)continue;
                    String type=geometry.optString("type","");
                    org.json.JSONArray coords=geometry.optJSONArray("coordinates");
                    if(coords==null)continue;
                    if("Polygon".equals(type))addPolygon(coords);
                    else if("MultiPolygon".equals(type)){
                        for(int j=0;j<coords.length();j++){org.json.JSONArray poly=coords.optJSONArray(j);if(poly!=null)addPolygon(poly);}
                    }
                }
            }catch(Exception ignored){countryRings.clear();}
        }
        private void addPolygon(org.json.JSONArray rings){
            if(rings.length()==0)return;
            org.json.JSONArray outer=rings.optJSONArray(0);
            if(outer==null||outer.length()<4)return;
            int step=Math.max(1,outer.length()/100);
            java.util.ArrayList<Float> pts=new java.util.ArrayList<>();
            for(int i=0;i<outer.length();i+=step){
                org.json.JSONArray pair=outer.optJSONArray(i);
                if(pair!=null&&pair.length()>=2){pts.add((float)pair.optDouble(0));pts.add((float)pair.optDouble(1));}
            }
            if(pts.size()>=6){
                float[] ring=new float[pts.size()];
                for(int i=0;i<pts.size();i++)ring[i]=pts.get(i);
                countryRings.add(ring);
            }
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            long now=System.nanoTime();
            float dt=Math.min(.05f,Math.max(0f,(now-lastFrame)/1_000_000_000f));
            lastFrame=now;
            if(!dragging)longitude+=.24f*dt;
            float cx=getWidth()/2f,cy=getHeight()/2f;
            float radius=Math.min(getWidth(),getHeight())*.405f*zoom;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx-radius*.22f,cy-radius*.28f,radius*1.45f,
                    new int[]{0xFF174D78,0xFF0B2744,0xFF061426},null,Shader.TileMode.CLAMP));
            canvas.drawCircle(cx,cy,radius+dp(5),p);
            p.setShader(null);
            p.setColor(0xFF2D9BDA);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1.3f));
            canvas.drawCircle(cx,cy,radius,p);
            canvas.save();
            Path clip=new Path();clip.addCircle(cx,cy,radius,Path.Direction.CW);canvas.clipPath(clip);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx-radius*.25f,cy-radius*.32f,radius*1.4f,
                    new int[]{0xFF174D72,0xFF0A2743,0xFF061426},null,Shader.TileMode.CLAMP));
            canvas.drawCircle(cx,cy,radius,p);p.setShader(null);
            drawGraticule(canvas,cx,cy,radius);
            for(float[] ring:countryRings)drawCountryRing(canvas,ring,cx,cy,radius);
            drawMarkers(canvas,cx,cy,radius);
            canvas.restore();
            p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(dp(9));p.setColor(CYAN);
            canvas.drawText(countryRings.isEmpty()?"COUNTRY DATA UNAVAILABLE":"NATURAL EARTH  /  COUNTRY BORDERS",cx,getHeight()-dp(8),p);
            postInvalidateOnAnimation();
        }
        private float[] project(float latDeg,float lonDeg,float cx,float cy,float r){
            double lat=Math.toRadians(latDeg),dlon=Math.toRadians(lonDeg)-longitude;
            double cl=Math.cos(lat),sl=Math.sin(lat),cp=Math.cos(latitude),sp=Math.sin(latitude);
            double x=cl*Math.sin(dlon);
            double y=sl*cp-cl*Math.cos(dlon)*sp;
            double z=sl*sp+cl*Math.cos(dlon)*cp;
            return new float[]{(float)(cx+r*x),(float)(cy-r*y),(float)z};
        }
        private void drawCountryRing(Canvas canvas,float[] ring,float cx,float cy,float r){
            Path path=new Path();boolean started=false;int visible=0;
            for(int i=0;i+1<ring.length;i+=2){
                float[] q=project(ring[i+1],ring[i],cx,cy,r);
                if(q[2]>=-0.015f){
                    if(!started){path.moveTo(q[0],q[1]);started=true;}else path.lineTo(q[0],q[1]);
                    visible++;
                }else if(started){path.close();started=false;}
            }
            if(visible<3)return;
            path.close();
            p.setStyle(Paint.Style.FILL);p.setColor(0x663A86A9);canvas.drawPath(path,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(.55f));p.setColor(0xAA78C9E8);canvas.drawPath(path,p);
        }
        private void drawGraticule(Canvas canvas,float cx,float cy,float r){
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(.65f));p.setColor(0x3D8DD8FF);
            for(int lat=-60;lat<=60;lat+=30){
                Path line=new Path();boolean first=true;
                for(int lon=-180;lon<=180;lon+=4){
                    float[] q=project(lat,lon,cx,cy,r);
                    if(q[2]>=0){if(first){line.moveTo(q[0],q[1]);first=false;}else line.lineTo(q[0],q[1]);}
                    else first=true;
                }
                canvas.drawPath(line,p);
            }
            for(int lon=-150;lon<180;lon+=30){
                Path line=new Path();boolean first=true;
                for(int lat=-88;lat<=88;lat+=3){
                    float[] q=project(lat,lon,cx,cy,r);
                    if(q[2]>=0){if(first){line.moveTo(q[0],q[1]);first=false;}else line.lineTo(q[0],q[1]);}
                    else first=true;
                }
                canvas.drawPath(line,p);
            }
        }
        private void drawMarkers(Canvas canvas,float cx,float cy,float r){
            drawMarker(canvas,50.11f,8.68f,"FRA","frankfurt",cx,cy,r);
            drawMarker(canvas,35.68f,139.69f,"TYO","tokyo",cx,cy,r);
            drawMarker(canvas,45.52f,-122.68f,"OR","oregon",cx,cy,r);
        }
        private void drawMarker(Canvas canvas,float lat,float lon,String label,String id,float cx,float cy,float r){
            float[] q=project(lat,lon,cx,cy,r);
            if(q[2]<.03f)return;
            boolean selected=selectedRegion.equals(id);
            p.setStyle(Paint.Style.FILL);p.setColor(selected?0xFF8AF0FF:0xFF3D9BFF);
            canvas.drawCircle(q[0],q[1],dp(selected?4.5f:3),p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(0x9975D8FF);
            canvas.drawCircle(q[0],q[1],dp(selected?9:6),p);
            p.setStyle(Paint.Style.FILL);p.setTextSize(dp(8));p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextAlign(Paint.Align.CENTER);p.setColor(WHITE);
            canvas.drawText(label,q[0],q[1]-dp(10),p);
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            scaleDetector.onTouchEvent(e);
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    lastX=downX=e.getX();lastY=downY=e.getY();dragging=false;return true;
                case MotionEvent.ACTION_POINTER_DOWN:return true;
                case MotionEvent.ACTION_MOVE:
                    if(e.getPointerCount()==1&&!scaleDetector.isInProgress()){
                        float dx=e.getX()-lastX,dy=e.getY()-lastY;
                        if(Math.abs(e.getX()-downX)+Math.abs(e.getY()-downY)>dp(6))dragging=true;
                        longitude-=dx/(Math.max(1f,getWidth())*.105f);
                        latitude=Math.max(-1.35f,Math.min(1.35f,latitude+dy/(Math.max(1f,getHeight())*.14f)));
                        lastX=e.getX();lastY=e.getY();invalidate();
                    }return true;
                case MotionEvent.ACTION_UP:
                    if(!dragging&&!scaleDetector.isInProgress()){
                        float cx=getWidth()/2f,cy=getHeight()/2f,r=Math.min(getWidth(),getHeight())*.405f*zoom;
                        if(Math.hypot(e.getX()-cx,e.getY()-cy)<r){
                            chooseNearestRegion(e.getX(),e.getY(),cx,cy,r);
                        }
                    }
                    dragging=false;return true;
                case MotionEvent.ACTION_CANCEL:dragging=false;return true;
            }
            return true;
        }
        private void chooseNearestRegion(float x,float y,float cx,float cy,float r){
            String best=null;double distance=Double.MAX_VALUE;
            String[] ids={"frankfurt","tokyo","oregon"};
            float[][] coords={{50.11f,8.68f},{35.68f,139.69f},{45.52f,-122.68f}};
            for(int i=0;i<ids.length;i++){
                float[] q=project(coords[i][0],coords[i][1],cx,cy,r);
                if(q[2]<0)continue;
                double d=Math.hypot(q[0]-x,q[1]-y);
                if(d<distance){distance=d;best=ids[i];}
            }
            if(best!=null&&distance<dp(36))chooseRegion(best);
        }
    }

}
