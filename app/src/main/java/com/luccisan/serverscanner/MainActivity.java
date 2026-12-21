package com.luccisan.serverscanner;

import android.app.Activity;
import android.content.Context;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.Build;
import android.os.IBinder;
import android.os.RemoteException;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private static final int BG=0xFF070B14, PANEL=0xFF111A2B, RAISED=0xFF172238;
    private static final int BLUE=0xFF287BFF, SILVER=0xFFD5DCE8, MUTED=0xFF9AA8BD, LINE=0xFF263B5B;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private EditText hostInput, portInput;
    private Button testButton;
    private LinearLayout resultsContainer;
    private TextView resultSummary;
    private boolean destroyed;
    private LinearLayout pageHost;
    private Button[] navButtons;
    private int activePage = 0;
    private static final int VPN_REQUEST_CODE = 8041;
    private TextView discoverySummary;
    private LinearLayout discoveryRows;
    private TextView shizukuStatus;
    private IPrivilegeService privilegeService;
    private boolean privilegeServiceBound;
    private static final int SHIZUKU_REQUEST_CODE = 9137;
    private final Shizuku.OnRequestPermissionResultListener shizukuPermissionListener = (requestCode, grantResult) -> {
        if (requestCode == SHIZUKU_REQUEST_CODE) {
            refreshShizukuCard();
            if (grantResult == PackageManager.PERMISSION_GRANTED) bindPrivilegeService();
            if (shizukuStatus != null && grantResult != PackageManager.PERMISSION_GRANTED) {
                shizukuStatus.setText("لم يتم منح الصلاحية. سيستمر التطبيق في وضعه العادي.");
            }
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!getSharedPreferences("lucci_setup", MODE_PRIVATE).getBoolean("complete", false)) {
            startActivity(new Intent(this, BackgroundSetupActivity.class));
            finish();
            return;
        }
        Window w=getWindow(); w.setStatusBarColor(BG); w.setNavigationBarColor(BG);
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener);
        buildScreen();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                    6204);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 6204) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                android.widget.Toast.makeText(this, "تم تفعيل إذن إشعارات LUCCI.", android.widget.Toast.LENGTH_SHORT).show();
            } else {
                android.widget.Toast.makeText(this, "الإشعارات غير مفعلة. يمكنك السماح بها من إعدادات التطبيق.", android.widget.Toast.LENGTH_LONG).show();
            }
        }
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(1);
        root.setBackgroundColor(BG);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(12), dp(18), dp(10));
        TextView brand = txt("LUCCI", 23, SILVER, true);
        brand.setLetterSpacing(.12f);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        TextView subtitle = txt("SERVER SCANNER", 11, BLUE, true);
        header.addView(subtitle);
        root.addView(header, lp(-1, 52));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        pageHost = new LinearLayout(this);
        pageHost.setOrientation(1);
        pageHost.setPadding(dp(16), dp(8), dp(16), dp(18));
        scroll.addView(pageHost, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(dp(5), dp(7), dp(5), dp(7));
        nav.setBackground(shape(0xFF090F1C, LINE, 1, 16));
        String[] labels = {"الرئيسية", "السيرفرات", "الإحصائيات", "الإعدادات", "معلومات"};
        navButtons = new Button[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int page = i;
            Button item = new Button(this);
            item.setText(labels[i]);
            item.setTextSize(10);
            item.setAllCaps(false);
            item.setMinWidth(0);
            item.setPadding(dp(2), 0, dp(2), 0);
            item.setTextColor(i == activePage ? BLUE : MUTED);
            item.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            nav.addView(item, new LinearLayout.LayoutParams(0, dp(48), 1));
            navButtons[i] = item;
            item.setOnClickListener(v -> showPage(page));
        }
        LinearLayout.LayoutParams navParams = lp(-1, 58);
        navParams.setMargins(dp(10), dp(4), dp(10), dp(8));
        root.addView(nav, navParams);
        setContentView(root);
        showPage(0);
        requestNotificationPermission();
    }

    private void showPage(int page) {
        activePage = page;
        if (navButtons != null) for (int i = 0; i < navButtons.length; i++) navButtons[i].setTextColor(i == page ? BLUE : MUTED);
        if (pageHost == null) return;
        pageHost.removeAllViews();
        switch (page) {
            case 0:
                pageHost.addView(hero());
                pageHost.addView(gap(12));
                pageHost.addView(statusCard());
                pageHost.addView(gap(12));
                TextView intro = txt("اكتشاف اتصالات OPBR ومتابعة استقرارها دون تغيير مسارها أو حجبها.", 13, MUTED, false);
                pageHost.addView(intro);
                Button openServers = button("فتح قائمة السيرفرات والاتصالات", true);
                LinearLayout.LayoutParams op = lp(-1, 48); op.topMargin = dp(14);
                pageHost.addView(openServers, op);
                openServers.setOnClickListener(v -> showPage(1));
                break;
            case 1:
                pageHost.addView(discoveryCard());
                break;
            case 2:
                pageHost.addView(statsPage());
                break;
            case 3:
                Button setup = button("إعداد التشغيل في الخلفية  ⚙", false);
                pageHost.addView(setup, lp(-1, 46));
                setup.setOnClickListener(v -> startActivity(new Intent(this, BackgroundSetupActivity.class)));
                pageHost.addView(gap(12));
                pageHost.addView(shizukuCard());
                break;
            default:
                pageHost.addView(noteCard());
                pageHost.addView(gap(12));
                pageHost.addView(cardText("عن LUCCI SERVER SCANNER",
                        "أداة تشخيص لاتصالات لعبة One Piece Bounty Rush. تعرض الوجهات التي تمر عبر النفق وسجلات DNS وبيانات TCP/UDP. لا تعتبر أي عنوان خادم مباراة مؤكداً لمجرد ظهوره، ولا تقيس أزمنة TCP على أنها Ping اللعبة."));
                break;
        }
    }

    private View statsPage() {
        LinearLayout c = card();
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        c.addView(txt("الإحصائيات وسجل المباراة", 17, SILVER, true));
        TextView explanation = txt("يكتشف التطبيق المباراة تلقائياً من نطاق خادم مطابق للنمط obr-…-act-… مع حركة UDP/6001 ثنائية الاتجاه. يمكنك استخدام الأزرار يدوياً كتصحيح عند الحاجة.", 11, MUTED, false);
        LinearLayout.LayoutParams ep = lp(-1, -2); ep.topMargin = dp(7); c.addView(explanation, ep);
        LinearLayout phases = new LinearLayout(this);
        phases.setGravity(Gravity.CENTER_VERTICAL);
        Button match = button("بدء تسجيل المباراة", true);
        Button lobby = button("إنهاء المباراة", false);
        phases.addView(match, new LinearLayout.LayoutParams(0, dp(44), 1));
        View spacer = new View(this); phases.addView(spacer, new LinearLayout.LayoutParams(dp(8), 1));
        phases.addView(lobby, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams pp = lp(-1, 44); pp.topMargin = dp(12); c.addView(phases, pp);
        match.setOnClickListener(v -> setTrafficPhase("MATCH"));
        lobby.setOnClickListener(v -> setTrafficPhase("LOBBY"));
        TextView phase = txt("المرحلة الحالية: " + ("MATCH".equals(ObservedTrafficStore.getPhase(this)) ? "داخل المباراة" : "الواجهة الرئيسية / خارج المباراة"), 12, BLUE, true);
        LinearLayout.LayoutParams ph = lp(-1, -2); ph.topMargin = dp(10); c.addView(phase, ph);
        Button copy = button("نسخ التقرير النصي الكامل", true);
        LinearLayout.LayoutParams cp = lp(-1, 48); cp.topMargin = dp(14); c.addView(copy, cp);
        copy.setOnClickListener(v -> copyDiagnosticReport());
        TextView hint = txt("بعد نسخ التقرير، الصقه مباشرة في المحادثة. سيشمل الوجهات وDNS والإحصاءات وأوقات الرصد والمرحلة التي سُجلت فيها.", 11, MUTED, false);
        LinearLayout.LayoutParams hp = lp(-1, -2); hp.topMargin = dp(8); c.addView(hint, hp);
        return c;
    }

    private void setTrafficPhase(String phase) {
        if ("LOBBY".equals(phase)) MatchServerTracker.forceLobby(this);
        else ObservedTrafficStore.setPhase(this, phase);
        RelayDiagnostics.event(this, "تم تحديد المرحلة يدوياً: " + ("MATCH".equals(phase) ? "بداية المباراة" : "العودة إلى الواجهة"));
        android.widget.Toast.makeText(this, "تم تحديث مرحلة التسجيل.", android.widget.Toast.LENGTH_SHORT).show();
        showPage(2);
    }

    private void copyDiagnosticReport() {
        StringBuilder report = new StringBuilder();
        report.append("LUCCI SERVER SCANNER - تقرير تشخيصي\n");
        report.append("وقت التصدير: ").append(android.text.format.DateFormat.format("yyyy-MM-dd HH:mm:ss", System.currentTimeMillis())).append("\n");
        report.append("المرحلة الحالية: ").append(ObservedTrafficStore.getPhase(this)).append("\n");
        report.append("حالة المحرك: ").append(ObservedEndpointStore.getStatus(this)).append("\n");
        report.append("=== اكتشاف المباراة واختبار الانتقال ===\n");
        report.append(MatchServerTracker.snapshot(this).toString()).append("\n\n");
        PreMatchUdpProbeTracker.flush(this);
        report.append("=== قرار قابلية قياس RTT السلبي لخوادم المباراة ===\n");
        report.append(PreMatchUdpProbeTracker.matchRttFeasibilitySnapshot().toString()).append("\n\n");
        report.append("=== التحليل السلبي لحركة UDP/5111 وUDP/6001 ===\n");
        report.append(PreMatchUdpProbeTracker.snapshot(this).toString()).append("\n\n");
        JSONArray traffic = ObservedTrafficStore.getDestinations(this);
        report.append("=== وجهات TCP/UDP ===\n");
        for (int i = 0; i < traffic.length(); i++) {
            JSONObject item = traffic.optJSONObject(i);
            if (item == null) continue;
            report.append(item.optString("protocol")).append(" ")
                    .append(item.optString("address")).append(":").append(item.optInt("port"))
                    .append(" | observations=").append(item.optInt("observations"))
                    .append(" | lobby=").append(item.optInt("lobbyObservations"))
                    .append(" | match=").append(item.optInt("matchObservations"))
                    .append(" | firstSeen=").append(item.optLong("firstSeen"))
                    .append(" | lastSeen=").append(item.optLong("lastSeen"));
            if (item.has("tcpConnectCount")) {
                report.append(" | TCP connect count=").append(item.optInt("tcpConnectCount"))
                        .append(" average=").append(item.optLong("tcpConnectAverageMs")).append("ms");
            }
            report.append("\n");
        }
        report.append("\n=== DNS ===\n");
        JSONArray dns = ObservedEndpointStore.getEndpoints(this);
        for (int i = 0; i < dns.length(); i++) {
            JSONObject item = dns.optJSONObject(i);
            if (item == null) continue;
            report.append(item.optString("domain")).append(" -> ").append(item.optString("ip"))
                    .append(" | observations=").append(item.optInt("observations"))
                    .append(" | firstSeen=").append(item.optLong("firstSeen"))
                    .append(" | lastSeen=").append(item.optLong("lastSeen"));
            if (item.optBoolean("tcpTested")) {
                report.append(" | TCP/443=").append(item.optBoolean("tcpReachable")
                        ? item.optLong("tcpMillis") + "ms" : "unavailable");
            }
            report.append("\n");
        }
        long[] relay = RelayDiagnostics.snapshot(this);
        report.append("\n=== RELAY ===\n");
        report.append("SOCKS accepts=").append(relay[RelayDiagnostics.SOCKS_ACCEPTS])
                .append(" greetings=").append(relay[RelayDiagnostics.SOCKS_GREETINGS])
                .append(" requests=").append(relay[RelayDiagnostics.SOCKS_REQUESTS]).append("\n");
        report.append("TCP attempts=").append(relay[RelayDiagnostics.TCP_ATTEMPTS])
                .append(" success=").append(relay[RelayDiagnostics.TCP_SUCCESS])
                .append(" failures=").append(relay[RelayDiagnostics.TCP_FAILURES]).append("\n");
        report.append("UDP tx packets=").append(relay[RelayDiagnostics.UDP_GAME_TO_SERVER_PACKETS])
                .append(" rx packets=").append(relay[RelayDiagnostics.UDP_SERVER_TO_GAME_PACKETS])
                .append(" send failures=").append(relay[RelayDiagnostics.UDP_SEND_FAILURES]).append("\n");
        report.append("\nNote: UDP/5111 section is passive current-session Lobby traffic only. Packet spacing is not RTT. Exact-payload return matches are diagnostic candidates, not proof of game-protocol RTT. No probe packets are generated and no server traffic is blocked by this measurement. Match candidates require an obr-*-act-* DNS mapping and UDP/6001 traffic. MATCH_ACTIVE is a network heuristic, not direct game-state access. Fallback test only drops outbound UDP/6001 to the first candidate for 6 seconds, then restores forwarding; alternative traffic does not prove gameplay recovery. TCP connect time is not in-game ping.\n");
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("LUCCI diagnostic report", report.toString()));
            android.widget.Toast.makeText(this, "تم نسخ التقرير. الصقه في المحادثة.", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private View cardText(String title, String body) {
        LinearLayout c = card(); c.setPadding(dp(14), dp(14), dp(14), dp(14));
        c.addView(txt(title, 16, SILVER, true));
        TextView text = txt(body, 12, MUTED, false);
        LinearLayout.LayoutParams p = lp(-1, -2); p.topMargin = dp(8); c.addView(text, p);
        return c;
    }

    private View hero() {
        LinearLayout card=new LinearLayout(this); card.setOrientation(1);
        card.setBackground(gradient(new int[]{0xFF102B5B,0xFF111A2B,0xFF080D18},BLUE,1,20));
        card.setPadding(dp(14),dp(14),dp(14),dp(16));
        ImageView art=new ImageView(this); art.setImageResource(R.drawable.lucci_brand);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ap=lp(-1,300); card.addView(art,ap);
        TextView tag=txt("CP0  •  NETWORK INTELLIGENCE",10,BLUE,true); tag.setLetterSpacing(.13f);
        LinearLayout.LayoutParams tp=lp(-1,-2); tp.topMargin=dp(13); card.addView(tag,tp);
        TextView title=txt("LUCCI SERVER SCANNER",21,SILVER,true);
        LinearLayout.LayoutParams hp=lp(-1,-2); hp.topMargin=dp(5); card.addView(title,hp);
        TextView desc=txt("مراقبة جودة نقاط الاتصال وتشخيص استجابتها.",13,MUTED,false);
        LinearLayout.LayoutParams dp=lp(-1,-2); dp.topMargin=dp(6); card.addView(desc,dp);
        return card;
    }

    private View statusCard() {
        LinearLayout c=card(); c.setPadding(dp(14),dp(14),dp(14),dp(14));
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(txt("●",12,BLUE,true));
        row.addView(txt("  حالة محرك المراقبة",14,SILVER,true),new LinearLayout.LayoutParams(0,-2,1));
        TextView badge=txt("وضع التشخيص",10,BLUE,true); badge.setPadding(dp(8),dp(5),dp(8),dp(5)); badge.setBackground(shape(0xFF10264A,BLUE,1,18)); row.addView(badge); c.addView(row);
        TextView d=txt("المراقبة العادية تمرّر اتصالات OPBR دون حجب. اكتشاف المباراة يعتمد على نطاق obr-…-act-… وحركة UDP/6001؛ والحجب المؤقت لا يحدث إلا عند تفعيل اختبار الانتقال اختيارياً.",12,MUTED,false);
        LinearLayout.LayoutParams p=lp(-1,-2); p.topMargin=dp(8); c.addView(d,p); return c;
    }

    private View shizukuCard() {
        LinearLayout c = card();
        c.setPadding(dp(15), dp(15), dp(15), dp(15));
        c.addView(txt("مساعد Shizuku الاختياري", 16, SILVER, true));
        TextView description = txt("يسمح للتطبيق بالتحقق من اتصال Shizuku ومستوى صلاحية ADB/Root بعد موافقتك. عدم تثبيته لا يؤثر على المراقبة الأساسية.", 12, MUTED, false);
        LinearLayout.LayoutParams descriptionParams = lp(-1, -2);
        descriptionParams.topMargin = dp(6);
        c.addView(description, descriptionParams);
        shizukuStatus = txt("جارٍ التحقق من حالة Shizuku…", 11, BLUE, true);
        LinearLayout.LayoutParams statusParams = lp(-1, -2);
        statusParams.topMargin = dp(10);
        c.addView(shizukuStatus, statusParams);
        Button connect = button("تشغيل فحص الصلاحيات الفعلية", false);
        LinearLayout.LayoutParams buttonParams = lp(-1, 44);
        buttonParams.topMargin = dp(10);
        c.addView(connect, buttonParams);
        connect.setOnClickListener(v -> requestShizukuAccess());
        refreshShizukuCard();
        return c;
    }

    private void requestShizukuAccess() {
        if (!Shizuku.pingBinder()) {
            shizukuStatus.setText("Shizuku غير متصل. شغّل خدمته من تطبيقها، أو تابع دونها.");
            return;
        }
        try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                refreshShizukuCard();
                bindPrivilegeService();
            } else if (Shizuku.shouldShowRequestPermissionRationale()) {
                shizukuStatus.setText("الصلاحية مرفوضة سابقاً. راجع أذونات LUCCI من تطبيق Shizuku.");
            } else {
                Shizuku.requestPermission(SHIZUKU_REQUEST_CODE);
                shizukuStatus.setText("بانتظار موافقتك على طلب Shizuku…");
            }
        } catch (Exception e) {
            shizukuStatus.setText("تعذر التواصل مع Shizuku. المراقبة العادية ما زالت متاحة.");
        }
    }

    private void refreshShizukuCard() {
        if (shizukuStatus == null) return;
        try {
            if (!Shizuku.pingBinder()) {
                shizukuStatus.setText("غير متصل — المراقبة الأساسية تعمل دون Shizuku.");
                shizukuStatus.setTextColor(MUTED);
                return;
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                shizukuStatus.setText("متصل، لكن LUCCI لم يحصل على الإذن بعد.");
                shizukuStatus.setTextColor(0xFFE8B66A);
                return;
            }
            int uid = Shizuku.getUid();
            String level = uid == 0 ? "Root" : (uid == 2000 ? "ADB / Shell" : "UID " + uid);
            shizukuStatus.setText("Shizuku متصل • الهوية المتاحة: " + level
                    + "\nجارٍ اختبار خدمة الصلاحيات الفعلية…");
            shizukuStatus.setTextColor(0xFF8FC6A0);
        } catch (Exception e) {
            shizukuStatus.setText("Shizuku غير جاهز حالياً. المراقبة الأساسية متاحة.");
            shizukuStatus.setTextColor(MUTED);
        }
    }

    private final ServiceConnection privilegeConnection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            privilegeServiceBound = true;
            privilegeService = IPrivilegeService.Stub.asInterface(binder);
            worker.execute(() -> {
                String info;
                try {
                    info = privilegeService.getRuntimeInfo();
                } catch (Exception error) {
                    info = "تعذر قراءة معلومات خدمة Shizuku: " + error.getMessage();
                }
                final String result = info;
                runOnUiThread(() -> {
                    if (!destroyed && shizukuStatus != null) {
                        shizukuStatus.setText(result);
                        shizukuStatus.setTextColor(0xFF8FC6A0);
                    }
                });
            });
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            privilegeService = null;
            privilegeServiceBound = false;
            if (shizukuStatus != null) {
                shizukuStatus.setText("انقطع اتصال خدمة Shizuku. أعد تشغيل الفحص عند الحاجة.");
                shizukuStatus.setTextColor(0xFFE8B66A);
            }
        }
    };

    private void bindPrivilegeService() {
        if (!Shizuku.pingBinder()
                || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            if (shizukuStatus != null) shizukuStatus.setText("امنح إذن Shizuku أولاً.");
            return;
        }
        try {
            if (Shizuku.getVersion() < 10) {
                shizukuStatus.setText("يلزم Shizuku API 10 أو أحدث لخدمة UserService.");
                return;
            }
            Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
                    new ComponentName(getPackageName(), PrivilegeUserService.class.getName()))
                    .daemon(false)
                    .processNameSuffix("privilege")
                    .debuggable(BuildConfig.DEBUG)
                    .version(1);
            Shizuku.bindUserService(args, privilegeConnection);
            shizukuStatus.setText("جارٍ تشغيل خدمة منفصلة بهوية Shizuku…");
            shizukuStatus.setTextColor(BLUE);
        } catch (Exception error) {
            shizukuStatus.setText("فشل تشغيل خدمة Shizuku: " + error.getMessage());
            shizukuStatus.setTextColor(0xFFE8B66A);
        }
    }

    private View stats() {
        LinearLayout row=new LinearLayout(this);
        row.addView(stat("0","عناوين مرصودة"),new LinearLayout.LayoutParams(0,-2,1));
        View spacer=new View(this); row.addView(spacer,new LinearLayout.LayoutParams(dp(8),1));
        row.addView(stat("—","خوادم مؤكدة"),new LinearLayout.LayoutParams(0,-2,1));
        row.addView(new View(this),new LinearLayout.LayoutParams(dp(8),1));
        row.addView(stat("0","عمليات حجب"),new LinearLayout.LayoutParams(0,-2,1)); return row;
    }
    private View stat(String value,String label) {
        LinearLayout c=card(); c.setPadding(dp(6),dp(13),dp(6),dp(13));
        TextView v=txt(value,22,SILVER,true); v.setGravity(Gravity.CENTER); c.addView(v);
        TextView l=txt(label,10,MUTED,false); l.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams p=lp(-1,-2); p.topMargin=dp(4); c.addView(l,p); return c;
    }


    private View discoveryCard() {
        LinearLayout c = card();
        c.setPadding(dp(15), dp(15), dp(15), dp(15));
        c.addView(txt("اكتشاف وجهات اتصال OPBR", 17, SILVER, true));
        TextView intro = txt("يمرّر LUCCI اتصالات IPv4 الخاصة باللعبة عبر محرك Hev (TCP وUDP)، ويسجل عناوين IP والمنافذ التي تمر عبر وسيط SOCKS5 المحلي، مع ربط إجابات DNS بالنطاقات عند توفرها.", 12, MUTED, false);
        LinearLayout.LayoutParams ip = lp(-1, -2); ip.topMargin = dp(7); c.addView(intro, ip);

        TextView safety = txt("وضع المراقبة يمرّر الاتصالات دون حجب. اختبار الانتقال اختياري ويوقف UDP/6001 إلى أول خادم مرشح لمدة 6 ثوانٍ فقط ثم يعيد التمرير تلقائياً. IPv6 يبقى خارج النفق في هذه المرحلة.", 11, 0xFF9FC2FF, false);
        safety.setPadding(dp(10), dp(9), dp(10), dp(9));
        safety.setBackground(shape(0xFF0C1B33, 0xFF244B82, 1, 10));
        LinearLayout.LayoutParams sp = lp(-1, -2); sp.topMargin = dp(10); c.addView(safety, sp);

        LinearLayout actions = new LinearLayout(this); actions.setGravity(Gravity.CENTER_VERTICAL);
        Button start = button("تشغيل محرك VPN", true);
        Button stop = button("إيقاف المحرك", false);
        actions.addView(start, new LinearLayout.LayoutParams(0, dp(46), 1f));
        View gap = new View(this); actions.addView(gap, new LinearLayout.LayoutParams(dp(8), 1));
        actions.addView(stop, new LinearLayout.LayoutParams(0, dp(46), 1f));
        LinearLayout.LayoutParams ap = lp(-1, 46); ap.topMargin = dp(12); c.addView(actions, ap);
        start.setOnClickListener(v -> requestDnsMonitor());
        stop.setOnClickListener(v -> {
            Intent stopIntent = new Intent(this, DnsMonitorVpnService.class)
                    .setAction(DnsMonitorVpnService.ACTION_STOP);
            try {
                startService(stopIntent);
                discoverySummary.setText("جارٍ إيقاف محرك VPN وإغلاق واجهة TUN…");
                discoverySummary.setTextColor(0xFFE8B66A);
                stop.setEnabled(false);
                stop.setText("جارٍ الإيقاف…");
                discoverySummary.postDelayed(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        refreshDiscoveryCard();
                        stop.setEnabled(true);
                        stop.setText("إيقاف المحرك");
                    }
                }, 900);
            } catch (Exception error) {
                discoverySummary.setText("تعذر إرسال أمر الإيقاف: " + error.getMessage());
                discoverySummary.setTextColor(0xFFE8B66A);
                stop.setEnabled(true);
                stop.setText("إيقاف المحرك");
            }
        });

        Button refresh = button("تحديث النتائج", false);
        LinearLayout.LayoutParams rp = lp(-1, 40); rp.topMargin = dp(8); c.addView(refresh, rp);
        refresh.setOnClickListener(v -> refreshDiscoveryCard());

        discoverySummary = txt("محرك VPN متوقف", 12, BLUE, true);
        LinearLayout.LayoutParams dsp = lp(-1, -2); dsp.topMargin = dp(12); c.addView(discoverySummary, dsp);
        discoveryRows = new LinearLayout(this); discoveryRows.setOrientation(1);
        LinearLayout.LayoutParams drp = lp(-1, -2); drp.topMargin = dp(7); c.addView(discoveryRows, drp);
        TextView limitation = txt("العنوان والمنفذ المرصودان يثبتان أن اتصالاً مرّ عبر النفق، لكنهما لا يثبتان وحدهما أن الوجهة خادم مباراة. اختبار TCP/443 ليس Ping اللعبة ولا يقيس فقد الحزم. لن نفعّل الحجب قبل تحديد خوادم المباراة وقياس استقرارها.", 10, 0xFFE8B66A, false);
        LinearLayout.LayoutParams np = lp(-1, -2); np.topMargin = dp(10); c.addView(limitation, np);
        refreshDiscoveryCard();
        return c;
    }

    private void requestDnsMonitor() {
        Intent prepare = VpnService.prepare(this);
        if (prepare != null) {
            startActivityForResult(prepare, VPN_REQUEST_CODE);
        } else {
            startDnsMonitorService();
        }
    }

    private void startDnsMonitorService() {
        Intent service = new Intent(this, DnsMonitorVpnService.class).setAction(DnsMonitorVpnService.ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
        else startService(service);
        if (discoverySummary != null) {
            discoverySummary.setText("تم إرسال طلب تشغيل محرك VPN. اضغط «تحديث النتائج» للتحقق من حالة تمرير الاتصالات.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VPN_REQUEST_CODE) {
            if (resultCode == RESULT_OK) startDnsMonitorService();
            else if (discoverySummary != null) discoverySummary.setText("لم تتم الموافقة على اتصال VPN؛ لم تبدأ المراقبة.");
        }
    }

    private void refreshDiscoveryCard() {
        if (discoverySummary == null || discoveryRows == null) return;
        JSONArray dnsEntries = ObservedEndpointStore.getEndpoints(this);
        JSONArray trafficEntries = ObservedTrafficStore.getDestinations(this);
        boolean running = ObservedEndpointStore.isRunning(this);
        long[] engineStats = ObservedTrafficStore.getEngineStats(this);
        long txBytes = engineStats.length > 1 ? engineStats[1] : 0;
        long rxBytes = engineStats.length > 3 ? engineStats[3] : 0;
        long txPackets = engineStats.length > 0 ? engineStats[0] : 0;
        long rxPackets = engineStats.length > 2 ? engineStats[2] : 0;
        discoverySummary.setText((running ? "● " : "○ ") + ObservedEndpointStore.getStatus(this)
                + "\nوجهات فعلية: " + trafficEntries.length()
                + "  •  سجلات DNS: " + dnsEntries.length()
                + "\nعبر النفق: ↑ " + txPackets + " حزمة / " + (txBytes / 1024) + " KB"
                + "   ↓ " + rxPackets + " حزمة / " + (rxBytes / 1024) + " KB");
        discoverySummary.setTextColor(running ? BLUE : MUTED);
        discoveryRows.removeAllViews();

        JSONObject matchSnapshot = MatchServerTracker.snapshot(this);
        String detectedState = matchSnapshot.optString("state", "LOBBY");
        String detectedTest = matchSnapshot.optString("testState", "IDLE");
        String stateLabel = "LOBBY".equals(detectedState) ? "الواجهة / لم تُكتشف مباراة"
                : "MATCH_PENDING".equals(detectedState) ? "مؤشرات مباراة — جارٍ التأكيد"
                : "MATCH_ACTIVE".equals(detectedState) ? "تم رصد تدفق مباراة نشط"
                : detectedState;
        TextView matchTitle = txt("اكتشاف خوادم المباريات تلقائياً", 14, SILVER, true);
        discoveryRows.addView(matchTitle);
        TextView matchStatus = txt("الحالة: " + stateLabel
                + "\nاختبار الانتقال: " + fallbackTestLabel(detectedTest)
                + (matchSnapshot.optString("firstServerIp", "").isEmpty() ? ""
                    : "\nأول خادم مرشح: " + matchSnapshot.optString("firstServerDomain", "")
                        + " — " + matchSnapshot.optString("firstServerIp", "")),
                11, "MATCH_ACTIVE".equals(detectedState) ? 0xFF8FC6A0 : 0xFFB9C9E4, false);
        LinearLayout.LayoutParams matchStatusParams = lp(-1, -2);
        matchStatusParams.topMargin = dp(6);
        discoveryRows.addView(matchStatus, matchStatusParams);

        JSONArray matchServers = matchSnapshot.optJSONArray("servers");
        if (matchServers == null || matchServers.length() == 0) {
            TextView none = txt("لم يظهر بعد عنوان يجمع بين نطاق obr-…-act-… وحركة UDP/6001.", 10, MUTED, false);
            LinearLayout.LayoutParams noneParams = lp(-1, -2);
            noneParams.topMargin = dp(5);
            discoveryRows.addView(none, noneParams);
        } else {
            for (int i = 0; i < matchServers.length(); i++) {
                JSONObject server = matchServers.optJSONObject(i);
                if (server == null) continue;
                String rowText = server.optString("domain") + "  •  " + server.optString("ip")
                        + ":6001\nUDP صادر: " + server.optInt("outbound")
                        + "  •  UDP وارد: " + server.optInt("inbound");
                TextView serverRow = txt(rowText, 11, SILVER, false);
                serverRow.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
                LinearLayout.LayoutParams serverParams = lp(-1, -2);
                serverParams.topMargin = dp(6);
                discoveryRows.addView(serverRow, serverParams);
            }
        }

        Button fallbackButton;
        if ("ARMED".equals(detectedTest) || "BLOCKING".equals(detectedTest)
                || "OBSERVING".equals(detectedTest)) {
            fallbackButton = button("إلغاء اختبار الانتقال", false);
            fallbackButton.setOnClickListener(v -> {
                MatchServerTracker.cancelFallbackTest(this, "إلغاء من واجهة التطبيق");
                refreshDiscoveryCard();
            });
        } else {
            fallbackButton = button("تجهيز اختبار الانتقال للمباراة القادمة", false);
            boolean canArm = !"MATCH_ACTIVE".equals(detectedState)
                    && !"MATCH_PENDING".equals(detectedState);
            fallbackButton.setEnabled(canArm && ObservedEndpointStore.isRunning(this));
            fallbackButton.setOnClickListener(v -> new android.app.AlertDialog.Builder(this)
                    .setTitle("اختبار انتقال الخادم")
                    .setMessage("بعد تأكيد المباراة، سيُسقط التطبيق حزم UDP/6001 المتجهة إلى أول خادم مباراة مرشح لمدة 6 ثوانٍ فقط، ثم يعيد تمريرها تلقائياً. قد يؤدي ذلك إلى انقطاع المباراة أو خسارتها. سيبحث التطبيق عن تدفق ثنائي الاتجاه إلى خادم بديل، لكن ذلك لا يضمن أن اللعب استمر بنجاح. فعّل الاختبار فقط عندما تقبل هذه المخاطرة.")
                    .setNegativeButton("إلغاء", null)
                    .setPositiveButton("تفعيل للاختبار القادم", (dialog, which) -> {
                        boolean armed = MatchServerTracker.armFallbackTest(this);
                        android.widget.Toast.makeText(this,
                                armed ? "تم تجهيز الاختبار. سيبدأ بعد اكتشاف المباراة تلقائياً."
                                        : "شغّل المحرك وانتظر العودة إلى الواجهة قبل تجهيز الاختبار.",
                                android.widget.Toast.LENGTH_LONG).show();
                        refreshDiscoveryCard();
                    }).show());
        }
        LinearLayout.LayoutParams fallbackParams = lp(-1, 46);
        fallbackParams.topMargin = dp(10);
        discoveryRows.addView(fallbackButton, fallbackParams);

        Button refreshMatchButton = button("تحديث حالة الاكتشاف", true);
        LinearLayout.LayoutParams refreshMatchParams = lp(-1, 42);
        refreshMatchParams.topMargin = dp(7);
        discoveryRows.addView(refreshMatchButton, refreshMatchParams);
        refreshMatchButton.setOnClickListener(v -> refreshDiscoveryCard());

        long[] relay = RelayDiagnostics.snapshot(this);
        TextView relayTitle = txt("تشخيص مرور البيانات عبر SOCKS5", 13, SILVER, true);
        discoveryRows.addView(relayTitle);
        String relaySummary =
                "جلسات SOCKS: " + relay[RelayDiagnostics.SOCKS_ACCEPTS]
                + " • تحيات ناجحة: " + relay[RelayDiagnostics.SOCKS_GREETINGS]
                + " • طلبات: " + relay[RelayDiagnostics.SOCKS_REQUESTS]
                + "\nTCP: محاولات " + relay[RelayDiagnostics.TCP_ATTEMPTS]
                + " • نجح " + relay[RelayDiagnostics.TCP_SUCCESS]
                + " • فشل " + relay[RelayDiagnostics.TCP_FAILURES]
                + "\nبيانات TCP: من اللعبة إلى الخادم "
                + (relay[RelayDiagnostics.TCP_GAME_TO_SERVER_BYTES] / 1024) + " KB"
                + " • عائدة إلى اللعبة "
                + (relay[RelayDiagnostics.TCP_SERVER_TO_GAME_BYTES] / 1024) + " KB"
                + "\nUDP: طلبات ربط " + relay[RelayDiagnostics.UDP_ASSOC_ATTEMPTS]
                + " • نجحت " + relay[RelayDiagnostics.UDP_ASSOC_SUCCESS]
                + "\nUDP للخادم: " + relay[RelayDiagnostics.UDP_GAME_TO_SERVER_PACKETS]
                + " حزمة / " + (relay[RelayDiagnostics.UDP_GAME_TO_SERVER_BYTES] / 1024) + " KB"
                + " • ردود من الخادم: " + relay[RelayDiagnostics.UDP_SERVER_TO_GAME_PACKETS]
                + " / " + (relay[RelayDiagnostics.UDP_SERVER_TO_GAME_BYTES] / 1024) + " KB"
                + "\nردود غير مرتبطة: " + relay[RelayDiagnostics.UDP_UNMATCHED_RESPONSES]
                + " • فشل إرسال: " + relay[RelayDiagnostics.UDP_SEND_FAILURES]
                + " • فشل إعادة الرد: " + relay[RelayDiagnostics.UDP_REPLY_FAILURES]
                + "\nحزم UDP غير صالحة: " + relay[RelayDiagnostics.UDP_MALFORMED]
                + " • أخطاء نسخ TCP: " + relay[RelayDiagnostics.TCP_COPY_ERRORS];
        TextView relayStats = txt(relaySummary, 10, 0xFFB9C9E4, false);
        relayStats.setPadding(dp(10), dp(8), dp(10), dp(8));
        relayStats.setBackground(shape(0xFF0C1B33, 0xFF244B82, 1, 10));
        LinearLayout.LayoutParams relayParams = lp(-1, -2);
        relayParams.topMargin = dp(7);
        discoveryRows.addView(relayStats, relayParams);

        JSONArray relayEvents = RelayDiagnostics.getEvents(this);
        if (relayEvents.length() > 0) {
            TextView eventsTitle = txt("آخر مراحل الاتصال والأخطاء", 11, SILVER, true);
            LinearLayout.LayoutParams eventTitleParams = lp(-1, -2);
            eventTitleParams.topMargin = dp(8);
            discoveryRows.addView(eventsTitle, eventTitleParams);
            for (int i = 0; i < Math.min(6, relayEvents.length()); i++) {
                JSONObject event = relayEvents.optJSONObject(i);
                if (event == null) continue;
                String time = android.text.format.DateFormat.format(
                        "HH:mm:ss", event.optLong("time")).toString();
                TextView eventRow = txt(time + "  " + event.optString("message", ""),
                        10, 0xFFE8B66A, false);
                LinearLayout.LayoutParams eventParams = lp(-1, -2);
                eventParams.topMargin = dp(3);
                discoveryRows.addView(eventRow, eventParams);
            }
        } else {
            TextView noEvents = txt("لم تُسجل مراحل SOCKS5 بعد؛ هذا يساعدنا على معرفة هل تصل طلبات اللعبة إلى الوسيط.", 10, MUTED, false);
            LinearLayout.LayoutParams eventParams = lp(-1, -2);
            eventParams.topMargin = dp(6);
            discoveryRows.addView(noEvents, eventParams);
        }

        View relayDivider = new View(this);
        relayDivider.setBackgroundColor(LINE);
        LinearLayout.LayoutParams relayDividerParams = lp(-1, 1);
        relayDividerParams.topMargin = dp(12);
        relayDividerParams.bottomMargin = dp(10);
        discoveryRows.addView(relayDivider, relayDividerParams);

        TextView trafficTitle = txt("وجهات الاتصال الفعلية عبر TCP/UDP", 13, SILVER, true);
        discoveryRows.addView(trafficTitle);
        if (trafficEntries.length() == 0) {
            TextView emptyTraffic = txt("لا توجد وجهات مسجلة بعد. شغّل المحرك ثم افتح OPBR ونفّذ نشاطاً عادياً داخل اللعبة.", 11, MUTED, false);
            LinearLayout.LayoutParams ep = lp(-1, -2); ep.topMargin = dp(5); discoveryRows.addView(emptyTraffic, ep);
        } else {
            List<JSONObject> destinations = new ArrayList<>();
            for (int i = 0; i < trafficEntries.length(); i++) {
                JSONObject item = trafficEntries.optJSONObject(i);
                if (item != null) destinations.add(item);
            }
            Collections.sort(destinations, (a, b) ->
                    Long.compare(b.optLong("lastSeen", 0), a.optLong("lastSeen", 0)));
            int count = Math.min(destinations.size(), 12);
            for (int i = 0; i < count; i++) {
                JSONObject item = destinations.get(i);
                String address = item.optString("address", "—");
                String displayAddress = address.contains(":") ? "[" + address + "]" : address;
                String protocol = item.optString("protocol", "?");
                int port = item.optInt("port", 0);
                TextView endpoint = txt(protocol + "  " + displayAddress + ":" + port,
                        12, SILVER, true);
                endpoint.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                LinearLayout.LayoutParams p = lp(-1, -2);
                p.topMargin = dp(7);
                discoveryRows.addView(endpoint, p);
                TextView history = txt("مرات الرصد: " + item.optInt("observations", 1)
                        + "  •  جلسات الظهور: " + item.optInt("sessionsSeen", 1),
                        10, MUTED, false);
                LinearLayout.LayoutParams hp = lp(-1, -2); hp.topMargin = dp(2);
                discoveryRows.addView(history, hp);
                if ("TCP".equals(protocol) && item.optInt("tcpConnectCount", 0) > 0) {
                    String timing = "زمن إنشاء اتصال TCP — آخر: "
                            + item.optLong("tcpConnectLastMs", -1) + " ms"
                            + "  •  متوسط: " + item.optLong("tcpConnectAverageMs", -1) + " ms"
                            + "  •  أفضل: " + item.optLong("tcpConnectMinMs", -1) + " ms";
                    TextView tcpTiming = txt(timing, 10, 0xFF8FB7FF, false);
                    LinearLayout.LayoutParams tp = lp(-1, -2);
                    tp.topMargin = dp(3);
                    discoveryRows.addView(tcpTiming, tp);
                } else if ("UDP".equals(protocol)
                        && hasRecentUdpReply(trafficEntries, address, port,
                                item.optLong("lastSeen", 0))) {
                    TextView udpDuplex = txt("لوحظ إرسال واستقبال UDP من الطرف نفسه؛ ليس تأكيداً أنه خادم مباراة.", 10, 0xFF8FB7FF, false);
                    LinearLayout.LayoutParams dp = lp(-1, -2);
                    dp.topMargin = dp(3);
                    discoveryRows.addView(udpDuplex, dp);
                } else if ("UDP_RX".equals(protocol)) {
                    TextView udpReturn = txt("تم رصد رد UDP من هذه الوجهة؛ هذا لا يمثل Ping المباراة.", 10, MUTED, false);
                    LinearLayout.LayoutParams up = lp(-1, -2);
                    up.topMargin = dp(3);
                    discoveryRows.addView(udpReturn, up);
                }
            }
        }

        View divider = new View(this);
        divider.setBackgroundColor(LINE);
        LinearLayout.LayoutParams dividerParams = lp(-1, 1);
        dividerParams.topMargin = dp(12);
        dividerParams.bottomMargin = dp(10);
        discoveryRows.addView(divider, dividerParams);

        TextView dnsTitle = txt("النطاقات المرتبطة بإجابات DNS", 13, SILVER, true);
        discoveryRows.addView(dnsTitle);
        if (dnsEntries.length() == 0) {
            TextView emptyDns = txt("لم تُلتقط إجابات DNS بعد؛ قد تستخدم اللعبة عناوين مخزنة مؤقتاً أو طريقة حل أخرى.", 11, MUTED, false);
            LinearLayout.LayoutParams p = lp(-1, -2); p.topMargin = dp(5); discoveryRows.addView(emptyDns, p);
            return;
        }

        List<JSONObject> ranked = new ArrayList<>();
        for (int i = 0; i < dnsEntries.length(); i++) {
            JSONObject candidate = dnsEntries.optJSONObject(i);
            if (candidate != null) ranked.add(candidate);
        }
        Collections.sort(ranked, Comparator.comparingLong(item -> {
            if (!item.optBoolean("tcpTested", false)) return Long.MAX_VALUE;
            if (!item.optBoolean("tcpReachable", false)) return Long.MAX_VALUE - 1;
            return item.optLong("tcpMillis", Long.MAX_VALUE - 2);
        }));
        int shown = Math.min(ranked.size(), 10);
        for (int i = 0; i < shown; i++) {
            JSONObject item = ranked.get(i);
            String domain = item.optString("domain", "unknown");
            String ip = item.optString("ip", "—");
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(1);
            TextView d = txt(domain, 12, SILVER, true);
            TextView a = txt(ip, 11, BLUE, false);
            a.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
            row.addView(d); row.addView(a);
            TextView history = txt("مرات الرصد: " + item.optInt("observations", 1)
                    + "  •  جلسات الظهور: " + item.optInt("sessionsSeen", 1), 10, MUTED, false);
            LinearLayout.LayoutParams historyParams = lp(-1, -2);
            historyParams.topMargin = dp(2);
            row.addView(history, historyParams);
            if (item.optBoolean("tcpTested", false)) {
                String timing = item.optBoolean("tcpReachable", false)
                        ? "  •  TCP/443: " + item.optLong("tcpMillis", -1) + " ms"
                        : "  •  TCP/443 غير متاح";
                TextView q = txt("اختبار تشخيصي:" + timing, 10,
                        item.optBoolean("tcpReachable", false) ? 0xFF8FB7FF : 0xFFE8B66A, false);
                LinearLayout.LayoutParams qp = lp(-1, -2); qp.topMargin = dp(3); row.addView(q, qp);
            } else {
                TextView pending = txt("اختبار TCP/443 قيد الانتظار…", 10, MUTED, false);
                LinearLayout.LayoutParams pp = lp(-1, -2); pp.topMargin = dp(3); row.addView(pending, pp);
            }
            LinearLayout.LayoutParams p = lp(-1, -2); p.topMargin = dp(8); discoveryRows.addView(row, p);
            if (i < shown - 1) {
                View line = new View(this); line.setBackgroundColor(LINE);
                LinearLayout.LayoutParams lp = lp(-1, 1); lp.topMargin = dp(6); discoveryRows.addView(line, lp);
            }
        }
    }


    private String fallbackTestLabel(String state) {
        if ("ARMED".equals(state)) return "مجهّز — ينتظر اكتشاف المباراة";
        if ("BLOCKING".equals(state)) return "إسقاط محدود لحزم الخادم الأول";
        if ("OBSERVING".equals(state)) return "إعادة المرور ومراقبة البديل";
        if ("ALTERNATIVE_SEEN".equals(state)) return "رُصد تدفق إلى خادم بديل";
        if ("NO_ALTERNATIVE_OBSERVED".equals(state)) return "أُسقطت حزم ولم يُرصد بديل ضمن المهلة";
        if ("NO_PACKETS_DROPPED".equals(state)) return "لم تُسقط حزم — الاختبار غير حاسم";
        if ("CANCELLED".equals(state)) return "أُلغي";
        return "غير مفعّل";
    }

    private boolean hasRecentUdpReply(JSONArray entries, String address, int port,
                                      long outboundLastSeen) {
        if (entries == null || address == null || outboundLastSeen <= 0) return false;
        for (int i = 0; i < entries.length(); i++) {
            JSONObject candidate = entries.optJSONObject(i);
            if (candidate == null) continue;
            if ("UDP_RX".equals(candidate.optString("protocol", ""))
                    && address.equals(candidate.optString("address", ""))
                    && port == candidate.optInt("port", -1)) {
                long replyLastSeen = candidate.optLong("lastSeen", 0);
                if (replyLastSeen > 0
                        && Math.abs(replyLastSeen - outboundLastSeen) <= 60_000L) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override protected void onResume() {
        super.onResume();
        refreshDiscoveryCard();
        refreshShizukuCard();
    }

    private View probeCard() {
        LinearLayout c=card(); c.setPadding(dp(15),dp(15),dp(15),dp(15));
        c.addView(txt("اختبار عنوان يدوي",17,SILVER,true));
        TextView hint=txt("أدخل نطاقاً أو IP ومنفذاً لفحص DNS ومحاولة إنشاء اتصال TCP.",12,MUTED,false);
        LinearLayout.LayoutParams hp=lp(-1,-2); hp.topMargin=dp(6); c.addView(hint,hp);
        LinearLayout fields=new LinearLayout(this); fields.setGravity(Gravity.CENTER_VERTICAL);
        hostInput=input("النطاق أو IP",false); fields.addView(hostInput,new LinearLayout.LayoutParams(0,-1,1));
        fields.addView(new View(this),new LinearLayout.LayoutParams(dp(8),1));
        portInput=input("443",true); portInput.setText("443"); fields.addView(portInput,lp(78,-1));
        LinearLayout.LayoutParams fp=lp(-1,50); fp.topMargin=dp(12); c.addView(fields,fp);
        testButton=button("اختبر الاتصال",true); LinearLayout.LayoutParams bp=lp(-1,48); bp.topMargin=dp(10); c.addView(testButton,bp);
        testButton.setOnClickListener(v->startProbe());
        TextView n=txt("زمن TCP ليس Ping اللعبة، ولا يثبت أن العنوان تابع لخادم مباراة.",10,0xFFE8B66A,false);
        LinearLayout.LayoutParams np=lp(-1,-2); np.topMargin=dp(9); c.addView(n,np); return c;
    }

    private View resultsCard() {
        LinearLayout c=card(); c.setPadding(dp(15),dp(15),dp(15),dp(15)); c.addView(txt("نتائج الفحص",17,SILVER,true));
        resultSummary=txt("لم يتم إجراء اختبار بعد.",12,MUTED,false);
        LinearLayout.LayoutParams sp=lp(-1,-2); sp.topMargin=dp(7); c.addView(resultSummary,sp);
        resultsContainer=new LinearLayout(this); resultsContainer.setOrientation(1);
        LinearLayout.LayoutParams rp=lp(-1,-2); rp.topMargin=dp(10); c.addView(resultsContainer,rp); return c;
    }

    private View noteCard() {
        LinearLayout c=card(); c.setPadding(dp(14),dp(13),dp(14),dp(13));
        c.addView(txt("حدود محرك VPN الحالية",13,SILVER,true));
        TextView b=txt("المحرك يمرّر TCP وUDP الخاصين بـ OPBR عبر Hev ووسيط SOCKS5 محلي، ويصنف مرشحي خوادم المباريات عند تطابق نطاق obr-…-act-… مع IP وحركة UDP/6001 ثنائية الاتجاه. التنفيذ الحالي يوجه IPv4 فقط؛ IPv6 يواصل استخدام مساره الطبيعي خارج النفق. لا يقيس التطبيق Ping اللعبة الحقيقي. اختبار الانتقال الاختياري يسقط حزم أول مرشح لمدة 6 ثوانٍ ثم يعيد التمرير تلقائياً؛ وقد يقطع المباراة.",11,MUTED,false);
        LinearLayout.LayoutParams p=lp(-1,-2); p.topMargin=dp(6); c.addView(b,p); return c;
    }

    private void startProbe() {
        String host=hostInput.getText().toString().trim(), portText=portInput.getText().toString().trim();
        if(host.isEmpty()){hostInput.setError("أدخل نطاقاً أو عنوان IP");hostInput.requestFocus();return;}
        final int port;
        try{port=Integer.parseInt(portText);if(port<1||port>65535)throw new NumberFormatException();}
        catch(NumberFormatException e){portInput.setError("منفذ غير صالح");portInput.requestFocus();return;}
        try{InputMethodManager m=(InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);if(m!=null)m.hideSoftInputFromWindow(hostInput.getWindowToken(),0);}catch(Exception ignored){}
        testButton.setEnabled(false);testButton.setText("جارٍ الاختبار...");resultSummary.setText("يتم حل DNS وقياس إنشاء اتصال TCP...");resultsContainer.removeAllViews();
        worker.execute(()->{try{List<ProbeResult> results=EndpointProbe.run(host,port);runOnUiThread(()->{if(!destroyed)showResults(results);});}
            catch(IllegalArgumentException e){runOnUiThread(()->{if(!destroyed)showError(e.getMessage());});}
            catch(IOException e){runOnUiThread(()->{if(!destroyed)showError("تعذر حل النطاق أو الوصول إلى الشبكة. تحقق من العنوان والإنترنت.");});}});
    }
    private void showResults(List<ProbeResult> results) {
        testButton.setEnabled(true);testButton.setText("اختبر الاتصال");
        if(results==null||results.isEmpty()){resultSummary.setText("لم يُرجع DNS أي عنوان.");return;}
        int ok=0;for(int i=0;i<results.size();i++){ProbeResult r=results.get(i);if(r.connected)ok++;resultsContainer.addView(resultRow(r));
            if(i<results.size()-1){View line=new View(this);line.setBackgroundColor(LINE);LinearLayout.LayoutParams p=lp(-1,1);p.topMargin=dp(9);p.bottomMargin=dp(9);resultsContainer.addView(line,p);}}
        resultSummary.setText("العناوين: "+results.size()+"  •  اتصالات TCP الناجحة: "+ok);
    }
    private View resultRow(ProbeResult r) {
        LinearLayout row=new LinearLayout(this);row.setOrientation(1);LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        TextView address=txt(r.address,13,SILVER,true);address.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);top.addView(address,new LinearLayout.LayoutParams(0,-2,1));
        top.addView(txt(QualityClassifier.label(r),10,QualityClassifier.color(r),true));row.addView(top);
        String timing="DNS: "+r.dnsMillis+" ms"+(r.connected?"    TCP: "+r.connectMillis+" ms":"    "+r.detail);
        TextView details=txt(timing,11,MUTED,false);LinearLayout.LayoutParams p=lp(-1,-2);p.topMargin=dp(5);row.addView(details,p);return row;
    }
    private void showError(String s){testButton.setEnabled(true);testButton.setText("اختبر الاتصال");resultSummary.setText(s==null?"حدث خطأ غير متوقع.":s);}
    private EditText input(String hint,boolean numeric){EditText e=new EditText(this);e.setSingleLine(true);e.setTextSize(13);e.setTextColor(SILVER);e.setHintTextColor(MUTED);e.setHint(hint);e.setPadding(dp(11),dp(7),dp(11),dp(7));e.setBackground(shape(RAISED,LINE,1,10));e.setInputType(numeric?2:33);e.setImeOptions(EditorInfo.IME_ACTION_DONE);return e;}
    private Button button(String s,boolean primary){Button b=new Button(this);b.setText(s);b.setTextColor(SILVER);b.setTextSize(13);b.setAllCaps(false);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setBackground(shape(primary?BLUE:0xFF123A79,primary?BLUE:0xFF376FC1,1,12));return b;}
    private LinearLayout card(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setBackground(shape(PANEL,LINE,1,16));return l;}
    private TextView txt(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER_VERTICAL);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));return t;}
    private GradientDrawable shape(int color,int stroke,int sw,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(sw>0)d.setStroke(dp(sw),stroke);return d;}
    private GradientDrawable gradient(int[] colors,int stroke,int sw,int radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors);d.setCornerRadius(dp(radius));if(sw>0)d.setStroke(dp(sw),stroke);return d;}
    private View gap(int h){View v=new View(this);v.setLayoutParams(new LinearLayout.LayoutParams(1,dp(h)));return v;}
    private LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));}
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    @Override protected void onDestroy(){destroyed=true;Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener);if(privilegeServiceBound){try{Shizuku.unbindUserService(new Shizuku.UserServiceArgs(new ComponentName(getPackageName(),PrivilegeUserService.class.getName())).daemon(false).processNameSuffix("privilege").debuggable(BuildConfig.DEBUG).version(1),privilegeConnection,true);}catch(Exception ignored){}}worker.shutdownNow();super.onDestroy();}
}
