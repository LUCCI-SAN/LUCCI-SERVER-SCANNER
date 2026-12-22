package com.luccisan.serverscanner;

import android.app.Activity;
import android.content.Intent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int BG = 0xFF070B14;
    private static final int PANEL = 0xFF111A2B;
    private static final int BLUE = 0xFF287BFF;
    private static final int SILVER = 0xFFD5DCE8;
    private static final int MUTED = 0xFF9AA8BD;
    private static final int LOCATION_REQUEST_CODE = 6210;
    private static final int VPN_REQUEST_CODE = 8041;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private TextView engineStatus;
    private TextView locationStatus;
    private TextView catalogStatus;
    private Button toggleButton;
    private Location latestLocation;
    private ServerCatalogRepository.CatalogSnapshot catalogSnapshot;
    private LocationManager locationManager;
    private LocationListener pendingLocationListener;
    private Runnable locationTimeout;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window window = getWindow();
        window.setStatusBarColor(BG);
        window.setNavigationBarColor(BG);
        buildScreen();
        restoreSavedLocation();
        refreshEngineStatus();
        refreshCatalog();
    }

    @Override
    protected void onResume() {
        super.onResume();
        restoreSavedLocation();
        refreshEngineStatus();
    }

    private void restoreSavedLocation() {
        android.content.SharedPreferences prefs =
                getSharedPreferences("lucci_local_location", MODE_PRIVATE);
        if (!prefs.contains("latitude") || !prefs.contains("longitude")) {
            renderLocationStatus();
            return;
        }
        long capturedAt = prefs.getLong("captured_at", 0L);
        if (capturedAt <= 0L || System.currentTimeMillis() - capturedAt > 7L * 24L * 60L * 60L * 1000L) {
            locationStatus.setText("موقع محفوظ قديم؛ جارٍ تحديثه عند تشغيل LUCCI.");
            return;
        }
        Location saved = new Location("lucci-local-cache");
        saved.setLatitude(prefs.getFloat("latitude", 0f));
        saved.setLongitude(prefs.getFloat("longitude", 0f));
        saved.setTime(capturedAt);
        latestLocation = saved;
        renderLocationStatus();
    }

    @Override
    protected void onDestroy() {
        stopLocationUpdates();
        super.onDestroy();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(12), dp(20), dp(8));
        TextView brand = text("LUCCI", 23, SILVER, true);
        brand.setLetterSpacing(.12f);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1f));
        header.addView(text("SERVER SCANNER", 10, BLUE, true));
        root.addView(header, new LinearLayout.LayoutParams(-1, dp(52)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(8), dp(16), dp(22));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(14), dp(14), dp(14), dp(16));
        hero.setBackground(gradient(new int[]{0xFF102B5B, 0xFF111A2B, 0xFF080D18}));
        ImageView artwork = new ImageView(this);
        artwork.setImageResource(R.drawable.lucci_brand);
        artwork.setScaleType(ImageView.ScaleType.FIT_CENTER);
        hero.addView(artwork, new LinearLayout.LayoutParams(-1, dp(250)));
        TextView tagline = text("CP0  •  NETWORK INTELLIGENCE", 10, BLUE, true);
        tagline.setLetterSpacing(.12f);
        LinearLayout.LayoutParams tagParams = lp(-1, -2);
        tagParams.topMargin = dp(12);
        hero.addView(tagline, tagParams);
        TextView title = text("LUCCI SERVER SCANNER", 20, SILVER, true);
        LinearLayout.LayoutParams titleParams = lp(-1, -2);
        titleParams.topMargin = dp(5);
        hero.addView(title, titleParams);
        TextView description = text("اكتشاف سيرفرات المباريات وتصنيف مناطقها تلقائياً.", 13, MUTED, false);
        LinearLayout.LayoutParams descriptionParams = lp(-1, -2);
        descriptionParams.topMargin = dp(6);
        hero.addView(description, descriptionParams);
        page.addView(hero);

        LinearLayout status = card();
        status.addView(text("حالة LUCCI", 15, SILVER, true));
        engineStatus = text("جارٍ التحقق من حالة المحرك…", 12, BLUE, true);
        LinearLayout.LayoutParams engineParams = lp(-1, -2);
        engineParams.topMargin = dp(9);
        status.addView(engineStatus, engineParams);

        locationStatus = text("موقعك التقريبي: لم يتم تحديده بعد.", 12, MUTED, false);
        LinearLayout.LayoutParams locationParams = lp(-1, -2);
        locationParams.topMargin = dp(9);
        status.addView(locationStatus, locationParams);

        catalogStatus = text("قاعدة السيرفرات: جارٍ تحميل البيانات…", 12, MUTED, false);
        LinearLayout.LayoutParams catalogParams = lp(-1, -2);
        catalogParams.topMargin = dp(9);
        status.addView(catalogStatus, catalogParams);
        LinearLayout.LayoutParams statusParams = lp(-1, -2);
        statusParams.topMargin = dp(14);
        page.addView(status, statusParams);

        toggleButton = button("تشغيل LUCCI", true);
        LinearLayout.LayoutParams actionParams = lp(-1, 54);
        actionParams.topMargin = dp(16);
        page.addView(toggleButton, actionParams);
        toggleButton.setOnClickListener(v -> toggleEngine());

        Button diagnosticButton = button("نسخ التقرير التشخيصي", false);
        LinearLayout.LayoutParams diagnosticParams = lp(-1, 46);
        diagnosticParams.topMargin = dp(9);
        page.addView(diagnosticButton, diagnosticParams);
        diagnosticButton.setOnClickListener(v -> copyDiagnostics());

        TextView footer = text(
                "يعمل الاكتشاف في الخلفية. تُحفظ إحداثيات الموقع على الجهاز فقط. لن تُستبعد أي منطقة اعتماداً على اسم غير موثّق.",
                10, MUTED, false);
        LinearLayout.LayoutParams footerParams = lp(-1, -2);
        footerParams.topMargin = dp(13);
        page.addView(footer, footerParams);

        setContentView(root);
    }

    private void copyDiagnostics() {
        RelayDiagnostics.flush(this);
        StringBuilder report = new StringBuilder();
        report.append("LUCCI SERVER SCANNER - LOCATION DIAGNOSTICS\\n");
        report.append("time=").append(System.currentTimeMillis()).append('\\n');
        report.append("vpn_running=").append(ObservedEndpointStore.isRunning(this)).append('\\n');
        report.append("location_permission=")
                .append(checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED).append('\\n');
        android.content.SharedPreferences location =
                getSharedPreferences("lucci_local_location", MODE_PRIVATE);
        report.append("saved_location=")
                .append(location.contains("latitude") && location.contains("longitude")).append('\\n');
        if (location.contains("latitude") && location.contains("longitude")) {
            report.append("captured_at=").append(location.getLong("captured_at", 0L)).append('\\n');
        }
        report.append("events_newest_first=\\n")
                .append(RelayDiagnostics.getEvents(this).toString());
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("LUCCI diagnostics", report.toString()));
            Toast.makeText(this, "تم نسخ التقرير التشخيصي؛ الصقه هنا.", Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, "تعذر الوصول إلى الحافظة.", Toast.LENGTH_LONG).show();
        }
    }

    private void toggleEngine() {
        if (ObservedEndpointStore.isRunning(this)) {
            Intent stop = new Intent(this, DnsMonitorVpnService.class)
                    .setAction(DnsMonitorVpnService.ACTION_STOP);
            try {
                startService(stop);
                engineStatus.setText("جارٍ إيقاف LUCCI…");
                toggleButton.setEnabled(false);
                mainHandler.postDelayed(() -> {
                    toggleButton.setEnabled(true);
                    refreshEngineStatus();
                }, 900);
            } catch (Exception error) {
                engineStatus.setText("تعذر إيقاف المحرك. افتح إشعار LUCCI للتحقق.");
                toggleButton.setEnabled(true);
            }
            return;
        }

        if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION},
                    LOCATION_REQUEST_CODE);
        } else {
            beginStartFlow();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_REQUEST_CODE) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                requestApproximateLocation();
            } else {
                locationStatus.setText("لم تُمنح صلاحية الموقع؛ سيعمل الاكتشاف دون ترتيب المناطق جغرافياً.");
            }
            requestVpnPermission();
        }
    }

    private void beginStartFlow() {
        requestApproximateLocation();
        requestVpnPermission();
    }

    private void requestVpnPermission() {
        Intent prepare = VpnService.prepare(this);
        if (prepare != null) {
            startActivityForResult(prepare, VPN_REQUEST_CODE);
        } else {
            startVpnEngine();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VPN_REQUEST_CODE) {
            if (resultCode == RESULT_OK) {
                startVpnEngine();
            } else {
                engineStatus.setText("لم تتم الموافقة على اتصال VPN؛ لم يبدأ LUCCI.");
            }
        }
    }

    private void startVpnEngine() {
        Intent service = new Intent(this, DnsMonitorVpnService.class)
                .setAction(DnsMonitorVpnService.ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
            else startService(service);
            engineStatus.setText("تم إرسال أمر التشغيل؛ جارٍ تهيئة المحرك…");
            toggleButton.setEnabled(false);
            mainHandler.postDelayed(() -> {
                toggleButton.setEnabled(true);
                refreshEngineStatus();
            }, 1400);
        } catch (Exception error) {
            engineStatus.setText("تعذر تشغيل المحرك: " + error.getClass().getSimpleName());
            toggleButton.setEnabled(true);
        }
    }

    private void refreshEngineStatus() {
        boolean running = ObservedEndpointStore.isRunning(this);
        engineStatus.setText(running
                ? "● LUCCI يعمل — اكتشاف الاتصالات نشط"
                : "○ LUCCI متوقف");
        engineStatus.setTextColor(running ? 0xFF8FC6A0 : MUTED);
        if (toggleButton != null) {
            toggleButton.setText(running ? "إيقاف LUCCI" : "تشغيل LUCCI");
            toggleButton.setBackground(shape(running ? 0xFF3A2028 : 0xFF123A79,
                    running ? 0xFF8C4653 : BLUE, 16));
        }
    }

    private void refreshCatalog() {
        ServerCatalogRepository.sync(this, (snapshot, source, detail) -> {
            if (isFinishing() || isDestroyed()) return;
            if (snapshot != null) {
                catalogSnapshot = snapshot;
                String sourceLabel = "online".equals(source) ? "متصل" : "نسخة محفوظة";
                int discoveries = ServerDiscoveryStore.snapshot(MainActivity.this).length();
                catalogStatus.setText("قاعدة السيرفرات: " + sourceLabel
                        + " • إصدار " + snapshot.revision
                        + " • " + snapshot.serverCount + " نطاقات"
                        + " • " + snapshot.verifiedRegionCount + " مناطق موثقة"
                        + " • " + discoveries + " اكتشافات محلية");
                catalogStatus.setTextColor(snapshot.verifiedRegionCount > 0
                        ? 0xFF8FC6A0 : MUTED);
                renderLocationStatus();
            } else {
                catalogStatus.setText("قاعدة السيرفرات غير متاحة حالياً؛ سيستمر الاكتشاف المحلي.");
                catalogStatus.setTextColor(MUTED);
            }
        });
    }

    private void requestApproximateLocation() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) return;
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (locationManager == null) {
            locationStatus.setText("خدمة الموقع غير متاحة على الجهاز.");
            return;
        }

        Location best = null;
        String[] providers = new String[]{
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER,
                LocationManager.GPS_PROVIDER
        };
        for (String provider : providers) {
            try {
                if (!locationManager.isProviderEnabled(provider)) continue;
                Location candidate = locationManager.getLastKnownLocation(provider);
                if (candidate != null && (best == null || candidate.getTime() > best.getTime())) {
                    best = candidate;
                }
            } catch (SecurityException | IllegalArgumentException ignored) { }
        }
        if (best != null && System.currentTimeMillis() - best.getTime() < 24L * 60L * 60L * 1000L) {
            acceptLocation(best);
            return;
        }

        locationStatus.setText("جارٍ الحصول على موقع تقريبي من Android…");
        try {
            pendingLocationListener = new LocationListener() {
                @Override
                public void onLocationChanged(Location location) {
                    acceptLocation(location);
                    stopLocationUpdates();
                }
                @Override public void onProviderEnabled(String provider) { }
                @Override public void onProviderDisabled(String provider) { }
                @Override public void onStatusChanged(String provider, int status, android.os.Bundle extras) { }
            };
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestSingleUpdate(LocationManager.NETWORK_PROVIDER,
                        pendingLocationListener, Looper.getMainLooper());
                locationTimeout = () -> {
                    stopLocationUpdates();
                    if (latestLocation == null) {
                        locationStatus.setText("تعذر الحصول على موقع حديث؛ سيعمل الاكتشاف دون ترتيب المناطق.");
                    }
                };
                mainHandler.postDelayed(locationTimeout, 12000);
            } else {
                locationStatus.setText("فعّل خدمة الموقع للحصول على ترتيب جغرافي للمناطق.");
            }
        } catch (SecurityException | IllegalArgumentException error) {
            locationStatus.setText("تعذر الحصول على الموقع؛ سيعمل الاكتشاف دون ترتيب المناطق.");
            stopLocationUpdates();
        }
    }

    private void acceptLocation(Location location) {
        if (location == null) return;
        latestLocation = new Location(location);
        getSharedPreferences("lucci_local_location", MODE_PRIVATE).edit()
                .putFloat("latitude", (float) location.getLatitude())
                .putFloat("longitude", (float) location.getLongitude())
                .putLong("captured_at", location.getTime())
                .apply();
        renderLocationStatus();
    }

    private void renderLocationStatus() {
        if (locationStatus == null) return;
        if (latestLocation == null) {
            locationStatus.setText("موقعك التقريبي: لم يتوفر موقع حديث بعد.");
            return;
        }
        String nearest = catalogSnapshot == null
                ? "قاعدة المناطق لم تكتمل بعد"
                : catalogSnapshot.nearestVerifiedRegion(
                        latestLocation.getLatitude(), latestLocation.getLongitude());
        locationStatus.setText("تم تحديد موقع تقريبي على الجهاز. " + nearest);
    }

    private void stopLocationUpdates() {
        if (locationManager != null && pendingLocationListener != null) {
            try { locationManager.removeUpdates(pendingLocationListener); }
            catch (SecurityException ignored) { }
        }
        pendingLocationListener = null;
        if (locationTimeout != null) {
            mainHandler.removeCallbacks(locationTimeout);
            locationTimeout = null;
        }
    }

    private LinearLayout card() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(dp(14), dp(14), dp(14), dp(14));
        view.setBackground(shape(PANEL, 0xFF263B5B, 16));
        return view;
    }

    private Button button(String label, boolean primary) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setTextColor(SILVER);
        button.setBackground(shape(primary ? 0xFF123A79 : 0xFF151D2C,
                primary ? BLUE : 0xFF34445E, 16));
        return button;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return view;
    }

    private GradientDrawable shape(int color, int stroke, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private GradientDrawable gradient(int[] colors) {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, colors);
        drawable.setCornerRadius(dp(20));
        drawable.setStroke(dp(1), 0xFF244B82);
        return drawable;
    }

    private LinearLayout.LayoutParams lp(int width, int height) {
        return new LinearLayout.LayoutParams(width < 0 ? width : dp(width),
                height < 0 ? height : dp(height));
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
