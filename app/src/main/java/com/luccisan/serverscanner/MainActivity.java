package com.luccisan.serverscanner;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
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
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;

public class MainActivity extends Activity {
    private static final int BG = 0xFF050A14;
    private static final int PANEL = 0xD9162238;
    private static final int BLUE = 0xFF318BFF;
    private static final int CYAN = 0xFF71D5FF;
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
    private TextView regionValue;
    private TextView serverCountValue;
    private TextView connectionTimeValue;
    private TextView latencyValue;
    private TextView activationLabel;
    private EnergyButton activationButton;
    private ToneGenerator tones;
    private AnimatedBackdrop backdrop;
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
        AnimatedBackdrop glow = new AnimatedBackdrop(this);
        splash.addView(glow, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout stack = new LinearLayout(this);
        stack.setGravity(Gravity.CENTER);
        stack.setOrientation(LinearLayout.VERTICAL);
        ImageView lucci = new ImageView(this);
        lucci.setImageResource(R.drawable.lucci_brand);
        lucci.setScaleType(ImageView.ScaleType.FIT_CENTER);
        stack.addView(lucci, new LinearLayout.LayoutParams(dp(230), dp(230)));
        TextView brand = label("LUCCI", 30, WHITE, true);
        brand.setLetterSpacing(.22f);
        stack.addView(brand);
        TextView sub = label("SERVER SCANNER", 12, CYAN, true);
        sub.setLetterSpacing(.24f);
        stack.addView(sub);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -1);
        splash.addView(stack, p);
        setContentView(splash);
        lucci.setAlpha(0f);
        lucci.setScaleX(.94f);
        lucci.setScaleY(.94f);
        lucci.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(560)
                .setInterpolator(new DecelerateInterpolator()).start();
        handler.postDelayed(this::buildMainScreen, 720L);
    }

    private void buildMainScreen() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        backdrop = new AnimatedBackdrop(this);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        FrameLayout.LayoutParams shellParams = new FrameLayout.LayoutParams(-1, -1);
        root.addView(shell, shellParams);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(10), dp(18), dp(8));
        TextView brand = label("LUCCI", 22, WHITE, true);
        brand.setLetterSpacing(.16f);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView subtitle = label("SERVER SCANNER  /  CP0", 9, CYAN, true);
        subtitle.setLetterSpacing(.12f);
        header.addView(subtitle);
        shell.addView(header, new LinearLayout.LayoutParams(-1, dp(48)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(18));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(dp(6), dp(7), dp(6), dp(9));
        nav.setBackground(rounded(0xF20A1221, 0xFF1C3555, 18));
        LinearLayout.LayoutParams navParams = new LinearLayout.LayoutParams(-1, dp(66));
        navParams.setMargins(dp(12), dp(2), dp(12), dp(8));
        shell.addView(nav, navParams);

        renderPage();
        setContentView(root);
        refreshLiveValues();
    }

    private void renderPage() {
        if (content == null) return;
        content.removeAllViews();
        if ("HOME".equals(selectedTab)) renderHome();
        else if ("REGIONS".equals(selectedTab)) renderRegions();
        else if ("SERVERS".equals(selectedTab)) renderServers();
        else renderInfo();
        renderNavigation();
    }

    private void renderHome() {
        LinearLayout hero = panel();
        hero.setPadding(dp(14), dp(12), dp(14), dp(14));
        TextView eyebrow = label("NETWORK INTELLIGENCE  /  01", 9, CYAN, true);
        eyebrow.setLetterSpacing(.14f);
        hero.addView(eyebrow);
        ImageView portrait = new ImageView(this);
        portrait.setImageResource(R.drawable.lucci_brand);
        portrait.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams artParams = new LinearLayout.LayoutParams(-1, dp(180));
        artParams.topMargin = dp(2);
        hero.addView(portrait, artParams);
        portrait.animate().translationY(-dp(4)).setDuration(2600).withEndAction(() ->
                portrait.animate().translationY(0).setDuration(2600).start()).start();
        TextView name = label("LUCCI SERVER SCANNER", 19, WHITE, true);
        name.setLetterSpacing(.03f);
        hero.addView(name);
        TextView caption = label("MANUAL REGION CONTROL  •  PASSIVE DISCOVERY", 9, MUTED, true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = dp(5);
        hero.addView(caption, cp);
        content.addView(hero);

        LinearLayout status = panel();
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(12);
        content.addView(status, sp);
        rowTitle(status, "SYSTEM STATUS", "LIVE");
        statusValue = label("CHECKING ENGINE…", 13, CYAN, true);
        LinearLayout.LayoutParams svp = new LinearLayout.LayoutParams(-1, -2);
        svp.topMargin = dp(8);
        status.addView(statusValue, svp);

        activationButton = new EnergyButton(this);
        activationButton.setOnClickListener(v -> { playTone(); toggleEngine(); });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(172), dp(172));
        ap.gravity = Gravity.CENTER_HORIZONTAL;
        ap.topMargin = dp(15);
        content.addView(activationButton, ap);
        activationLabel = label("VPN ENGINE CONTROL", 9, MUTED, true);
        activationLabel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = dp(5);
        content.addView(activationLabel, alp);

        LinearLayout metrics = new LinearLayout(this);
        metrics.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
        mp.topMargin = dp(13);
        content.addView(metrics, mp);
        metrics.addView(metric("SELECTED REGION", regionName(), 0), new LinearLayout.LayoutParams(0, dp(76), 1f));
        metrics.addView(metric("SERVERS FOUND", discoveredCount(), 0), new LinearLayout.LayoutParams(0, dp(76), 1f));
        LinearLayout metrics2 = new LinearLayout(this);
        metrics2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams m2p = new LinearLayout.LayoutParams(-1, -2);
        m2p.topMargin = dp(8);
        content.addView(metrics2, m2p);
        metrics2.addView(metric("CONNECTION TIME", "00:00", 1), new LinearLayout.LayoutParams(0, dp(76), 1f));
        metrics2.addView(metric("LATENCY", "N/A", 2), new LinearLayout.LayoutParams(0, dp(76), 1f));
        regionValue = null;
        serverCountValue = null;
        connectionTimeValue = null;
        latencyValue = null;
    }

    private void renderRegions() {
        TextView title = label("REGION SELECTOR", 19, WHITE, true);
        content.addView(title);
        addGap(content, 4);
        content.addView(label("ZOOM THE HOLOGRAPHIC GLOBE AND SELECT A REGION", 9, MUTED, true));
        GlobeView globe = new GlobeView(this);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, dp(270));
        gp.topMargin = dp(12);
        content.addView(globe, gp);
        TextView selected = label("SELECTED  /  " + regionName().toUpperCase(), 12, CYAN, true);
        selected.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams selp = new LinearLayout.LayoutParams(-1, dp(42));
        selp.topMargin = dp(8);
        content.addView(selected, selp);
        regionChoice("MIDDLE EAST & NORTH AFRICA", "FRANKFURT", "frankfurt");
        regionChoice("EUROPE", "FRANKFURT", "frankfurt");
        regionChoice("EAST ASIA", "TOKYO", "tokyo");
        regionChoice("NORTH AMERICA", "OREGON", "oregon");
        TextView note = label("Region choice is saved locally. Routing enforcement is not enabled in this UI build.", 10, MUTED, false);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2);
        np.topMargin = dp(10);
        content.addView(note, np);
    }

    private View regionChoice(String area, String serverRegion, String id) {
        LinearLayout item = panel();
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(12), dp(11), dp(12), dp(11));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(58));
        p.topMargin = dp(7);
        TextView left = label(area, 10, WHITE, true);
        item.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView right = label(serverRegion + ("frankfurt".equals(selectedRegion) && "frankfurt".equals(id)
                || selectedRegion.equals(id) ? "  ✓" : ""), 11, selectedRegion.equals(id) ? CYAN : MUTED, true);
        item.addView(right);
        item.setOnClickListener(v -> chooseRegion(id));
        content.addView(item, p);
        return item;
    }

    private void chooseRegion(String id) {
        selectedRegion = id;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_REGION, id).apply();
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
        TextView note = label("The selected region is a saved preference only in this build; no traffic is forced to that region.", 10, MUTED, false);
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
        infoRow(info, "LATENCY", "N/A — no validated game RTT");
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
    }

    private void renderNavigation() {
        nav.removeAllViews();
        addNavItem("HOME", "⌂");
        addNavItem("REGIONS", "◎");
        addNavItem("SERVERS", "▤");
        addNavItem("INFO", "ⓘ");
    }

    private void addNavItem(String tab, String glyph) {
        LinearLayout item = new LinearLayout(this);
        item.setGravity(Gravity.CENTER);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(5), dp(3), dp(5), dp(2));
        boolean active = selectedTab.equals(tab);
        TextView icon = label(glyph, 20, active ? CYAN : MUTED, true);
        icon.setGravity(Gravity.CENTER);
        item.addView(icon);
        TextView text = label(tab, 8, active ? WHITE : MUTED, true);
        text.setLetterSpacing(.08f);
        item.addView(text);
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
        Intent prepare = VpnService.prepare(this);
        if (prepare != null) startActivityForResult(prepare, VPN_REQUEST_CODE);
        else startVpnEngine();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VPN_REQUEST_CODE) {
            if (resultCode == RESULT_OK) startVpnEngine();
            else Toast.makeText(this, "VPN permission was not granted.", Toast.LENGTH_LONG).show();
        }
    }

    private void startVpnEngine() {
        Intent service = new Intent(this, DnsMonitorVpnService.class).setAction(DnsMonitorVpnService.ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service); else startService(service);
            connectedSince = System.currentTimeMillis();
            Toast.makeText(this, "LUCCI activation requested.", Toast.LENGTH_SHORT).show();
            handler.postDelayed(this::refreshLiveValues, 1200L);
        } catch (Exception e) {
            Toast.makeText(this, "Unable to start LUCCI: " + e.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
        }
    }

    private void refreshLiveValues() {
        if (isFinishing() || isDestroyed()) return;
        boolean running = ObservedEndpointStore.isRunning(this);
        if (statusValue != null) {
            statusValue.setText(running ? "● SYSTEM ACTIVE  /  DISCOVERY RUNNING" : "○ SYSTEM STANDBY");
            statusValue.setTextColor(running ? 0xFF83E0B0 : MUTED);
        }
        if (activationButton != null) activationButton.setActive(running);
        if (activationLabel != null) activationLabel.setText(running ? "TAP TO DEACTIVATE" : "TAP TO ACTIVATE");
        if (running && connectedSince == 0L) connectedSince = System.currentTimeMillis();
        if (!running) connectedSince = 0L;
        if (content != null && "HOME".equals(selectedTab)) {
            // Rebuild only the small dashboard metrics when returning from a tab.
            TextView region = findMetricValue("SELECTED REGION");
            TextView servers = findMetricValue("SERVERS FOUND");
            TextView time = findMetricValue("CONNECTION TIME");
            TextView latency = findMetricValue("LATENCY");
            if (region != null) region.setText(regionName());
            if (servers != null) servers.setText(discoveredCount());
            if (time != null) time.setText(connectionDuration());
            if (latency != null) latency.setText("N/A");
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
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(13), dp(12), dp(13), dp(12));
        box.setBackground(rounded(PANEL, 0x663D76B5, 17));
        return box;
    }

    private LinearLayout metric(String title, String value, int index) {
        LinearLayout box = panel();
        box.setPadding(dp(10), dp(9), dp(8), dp(9));
        TextView t = label(title, 8, MUTED, true);
        t.setLetterSpacing(.04f);
        box.addView(t);
        TextView v = label(value, 14, index == 2 ? CYAN : WHITE, true);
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

    private void infoRow(LinearLayout parent, String key, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        TextView k = label(key, 9, MUTED, true);
        row.addView(k, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(label(value, 10, WHITE, true));
        parent.addView(row);
        View line = new View(this);
        line.setBackgroundColor(0x333B638A);
        parent.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
    }

    private Button actionButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextColor(WHITE);
        button.setTextSize(10);
        button.setAllCaps(false);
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
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean active;
        EnergyButton(Activity context) { super(context); setClickable(true); }
        void setActive(boolean value) { if (active != value) { active = value; invalidate(); } }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth()/2f, cy = getHeight()/2f;
            float r = Math.min(cx, cy) - dp(7);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(active ? 0xFF5FE0B0 : BLUE);
            canvas.drawCircle(cx, cy, r, paint);
            paint.setStrokeWidth(dp(1));
            paint.setColor(0x6675C7FF);
            canvas.drawCircle(cx, cy, r - dp(9), paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(cx, cy, r,
                    new int[]{0xFF1D5CA0, 0xFF102B50, 0xFF091629}, null, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, r - dp(13), paint);
            paint.setShader(null);
            paint.setColor(WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            paint.setTextSize(dp(25));
            canvas.drawText("⏻", cx, cy + dp(5), paint);
            paint.setTextSize(dp(10));
            canvas.drawText(active ? "DEACTIVATE" : "ACTIVATE", cx, cy + dp(31), paint);
        }
    }

    private final class GlobeView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ScaleGestureDetector scaleDetector;
        private float scale = 1f;
        private float downX, downY;
        private boolean moved;
        GlobeView(Activity context) {
            super(context);
            scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector detector) {
                    scale = Math.max(1f, Math.min(2.5f, scale * detector.getScaleFactor()));
                    invalidate();
                    return true;
                }
            });
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth()/2f, cy = getHeight()/2f;
            float radius = Math.min(getWidth(), getHeight()) * .40f * scale;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(cx, cy, radius,
                    new int[]{0xFF102B4D, 0xFF07162C, 0xFF050D1B}, null, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(0xFF2868A8);
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setColor(0x5546B7FF);
            canvas.drawOval(cx-radius*.42f, cy-radius, cx+radius*.42f, cy+radius, paint);
            canvas.drawOval(cx-radius*.76f, cy-radius, cx+radius*.76f, cy+radius, paint);
            canvas.drawOval(cx-radius, cy-radius*.35f, cx+radius, cy+radius*.35f, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x6644A8E8);
            Path land = new Path();
            land.moveTo(cx-radius*.72f, cy-radius*.25f);
            land.lineTo(cx-radius*.52f, cy-radius*.52f);
            land.lineTo(cx-radius*.24f, cy-radius*.46f);
            land.lineTo(cx-radius*.12f, cy-radius*.18f);
            land.lineTo(cx-radius*.33f, cy+radius*.02f);
            land.lineTo(cx-radius*.42f, cy+radius*.38f);
            land.lineTo(cx-radius*.62f, cy+radius*.22f);
            land.close();
            canvas.drawPath(land, paint);
            Path asia = new Path();
            asia.moveTo(cx+radius*.02f, cy-radius*.48f);
            asia.lineTo(cx+radius*.46f, cy-radius*.53f);
            asia.lineTo(cx+radius*.72f, cy-radius*.24f);
            asia.lineTo(cx+radius*.57f, cy+radius*.04f);
            asia.lineTo(cx+radius*.24f, cy+radius*.12f);
            asia.lineTo(cx+radius*.08f, cy-radius*.10f);
            asia.close();
            canvas.drawPath(asia, paint);
            drawMarker(canvas, cx-radius*.08f, cy-radius*.04f, "FRA", "frankfurt".equals(selectedRegion));
            drawMarker(canvas, cx+radius*.62f, cy-radius*.08f, "TYO", "tokyo".equals(selectedRegion));
            drawMarker(canvas, cx-radius*.58f, cy-radius*.16f, "OR", "oregon".equals(selectedRegion));
            paint.setColor(CYAN);
            paint.setTextSize(dp(9));
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("PINCH TO ZOOM  •  TAP A REGION", cx, getHeight()-dp(9), paint);
        }
        private void drawMarker(Canvas c, float x, float y, String text, boolean active) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(active ? 0xFF71D5FF : 0xFF318BFF);
            c.drawCircle(x, y, dp(active ? 6 : 4), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(0x8871D5FF);
            c.drawCircle(x, y, dp(active ? 11 : 8), paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(dp(8));
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(WHITE);
            c.drawText(text, x, y-dp(13), paint);
        }
        @Override public boolean onTouchEvent(MotionEvent event) {
            scaleDetector.onTouchEvent(event);
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                downX = event.getX(); downY = event.getY(); moved = false; return true;
            }
            if (event.getAction() == MotionEvent.ACTION_MOVE) {
                if (Math.abs(event.getX()-downX) > dp(8) || Math.abs(event.getY()-downY) > dp(8)) moved = true;
                return true;
            }
            if (event.getAction() == MotionEvent.ACTION_UP && !moved && !scaleDetector.isInProgress()) {
                float x = event.getX()/Math.max(1f,getWidth());
                if (x < .38f) chooseRegion("oregon");
                else if (x > .66f) chooseRegion("tokyo");
                else chooseRegion("frankfurt");
                return true;
            }
            return true;
        }
    }
}
