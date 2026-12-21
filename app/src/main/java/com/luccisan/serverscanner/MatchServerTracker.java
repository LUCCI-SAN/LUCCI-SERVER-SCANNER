package com.luccisan.serverscanner;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Detects likely OPBR match endpoints using a strict DNS name pattern plus
 * sustained bidirectional UDP/6001 traffic. Optional fallback testing drops
 * only outbound UDP/6001 packets to the first detected match endpoint for
 * a short, automatically restored window.
 */
public final class MatchServerTracker {
    private static final String PREFS = "lucci_match_tracker";
    private static final Pattern MATCH_DOMAIN = Pattern.compile(
            "^obr-[a-z0-9][a-z0-9-]*-act-[0-9]+\\.bounty-rush\\.com$",
            Pattern.CASE_INSENSITIVE);
    private static final long DNS_MAPPING_MAX_AGE_MS = 14L * 24L * 60L * 60L * 1000L;
    private static final long MATCH_CONFIRM_WINDOW_MS = 15_000L;
    private static final long MATCH_IDLE_END_MS = 90_000L;
    private static final long BLOCK_DURATION_MS = 6_000L;
    private static final long ALTERNATIVE_OBSERVE_MS = 25_000L;

    private static final Map<String, String> DOMAIN_BY_IP = new ConcurrentHashMap<>();
    private static final Map<String, Flow> FLOWS = new ConcurrentHashMap<>();
    private static final Object LOCK = new Object();
    private static final AtomicInteger DROPPED_PACKETS = new AtomicInteger();

    private static volatile Context appContext;
    private static volatile String state = "LOBBY";
    private static volatile String testState = "IDLE";
    private static volatile String testIp = "";
    private static volatile long blockUntil;
    private static volatile long testStartedAt;
    private static volatile long observeUntil;
    private static volatile long lastMatchActivity;
    private static volatile String firstServerIp = "";
    private static volatile String firstServerDomain = "";

    private MatchServerTracker() {}

    private static final class Flow {
        final String ip;
        final String domain;
        final long firstSeen;
        final AtomicInteger outbound = new AtomicInteger();
        final AtomicInteger inbound = new AtomicInteger();
        final AtomicInteger testOutbound = new AtomicInteger();
        final AtomicInteger testInbound = new AtomicInteger();
        volatile long lastSeen;

        Flow(String ip, String domain, long now) {
            this.ip = ip;
            this.domain = domain;
            this.firstSeen = now;
            this.lastSeen = now;
        }
    }

    public static void beginSession(Context context) {
        if (context == null) return;
        synchronized (LOCK) {
            appContext = context.getApplicationContext();
            DOMAIN_BY_IP.clear();
            FLOWS.clear();
            DROPPED_PACKETS.set(0);
            state = "LOBBY";
            testState = "IDLE";
            testIp = "";
            blockUntil = 0L;
            testStartedAt = 0L;
            observeUntil = 0L;
            lastMatchActivity = 0L;
            firstServerIp = "";
            firstServerDomain = "";

            long now = System.currentTimeMillis();
            JSONArray known = ObservedEndpointStore.getEndpoints(appContext);
            for (int i = 0; i < known.length(); i++) {
                JSONObject item = known.optJSONObject(i);
                if (item == null) continue;
                String domain = item.optString("domain", "").trim().toLowerCase(Locale.ROOT);
                String ip = item.optString("ip", "").trim();
                long lastSeen = item.optLong("lastSeen", 0L);
                if (isMatchDomain(domain) && !ip.isEmpty()
                        && now - lastSeen <= DNS_MAPPING_MAX_AGE_MS) {
                    DOMAIN_BY_IP.put(ip, domain);
                }
            }

            SharedPreferences prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            prefs.edit().putString("session_id", UUID.randomUUID().toString())
                    .putLong("session_started", now)
                    .putString("state", "LOBBY")
                    .putString("test_state", "IDLE")
                    .putString("test_ip", "")
                    .putLong("block_until", 0L)
                    .putLong("test_started", 0L)
                    .putLong("observe_until", 0L)
                    .putString("first_server_ip", "")
                    .putString("first_server_domain", "")
                    .putInt("dropped_packets", 0)
                    .putString("events", "[]")
                    .apply();
        }
    }

    public static boolean isMatchDomain(String domain) {
        return domain != null && MATCH_DOMAIN.matcher(
                domain.trim().toLowerCase(Locale.ROOT)).matches();
    }

    public static void onDnsResolved(Context context, String domain, String ip) {
        if (context == null || !isMatchDomain(domain) || ip == null || ip.trim().isEmpty()) return;
        String normalizedDomain = domain.trim().toLowerCase(Locale.ROOT);
        String normalizedIp = ip.trim();
        String previous = DOMAIN_BY_IP.put(normalizedIp, normalizedDomain);
        if (!normalizedDomain.equals(previous)) {
            addEvent(context, "تم ربط نطاق خادم مباراة مرشح " + normalizedDomain
                    + " بعنوان " + normalizedIp + ".");
        }
    }

    public static void onObservedTraffic(Context context, String address,
                                         int port, String protocol) {
        if (context == null || address == null || protocol == null || port != 6001) return;
        if (!"UDP".equals(protocol) && !"UDP_RX".equals(protocol)) return;

        String ip = address.trim();
        String domain = DOMAIN_BY_IP.get(ip);
        if (domain == null || !isMatchDomain(domain)) return;

        long now = System.currentTimeMillis();
        Flow flow = FLOWS.computeIfAbsent(ip + ":" + port,
                ignored -> new Flow(ip, domain, now));
        flow.lastSeen = now;
        if ("UDP".equals(protocol)) {
            flow.outbound.incrementAndGet();
        } else {
            flow.inbound.incrementAndGet();
        }
        lastMatchActivity = now;

        synchronized (LOCK) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (("BLOCKING".equals(testState) || "OBSERVING".equals(testState))
                    && now >= testStartedAt && !ip.equals(testIp)) {
                if ("UDP".equals(protocol)) flow.testOutbound.incrementAndGet();
                else flow.testInbound.incrementAndGet();
            }

            if (!"MATCH_ACTIVE".equals(state)) {
                if (!"MATCH_PENDING".equals(state)) {
                    state = "MATCH_PENDING";
                    prefs.edit().putString("state", state).apply();
                    addEvent(context, "ظهرت حركة UDP/6001 إلى خادم مباراة مرشح؛ جارٍ تأكيد التدفق ثنائي الاتجاه.");
                }
                boolean confirmed = flow.outbound.get() >= 2
                        && flow.inbound.get() >= 2
                        && now - flow.firstSeen <= MATCH_CONFIRM_WINDOW_MS;
                if (confirmed) {
                    state = "MATCH_ACTIVE";
                    if (firstServerIp.isEmpty()) {
                        firstServerIp = ip;
                        firstServerDomain = domain;
                        prefs.edit().putString("first_server_ip", ip)
                                .putString("first_server_domain", domain).apply();
                    }
                    prefs.edit().putString("state", state).putLong("match_confirmed_at", now).apply();
                    ObservedTrafficStore.setPhase(context, "MATCH");
                    addEvent(context, "تأكدت حالة MATCH_ACTIVE من تدفق UDP/6001 ثنائي الاتجاه إلى "
                            + domain + " (" + ip + ")؛ تم تثبيته كأول خادم مباراة مؤكد.");
                    startFallbackTestIfArmed(context);
                }
            } else {
                startFallbackTestIfArmed(context);
            }

            checkAlternative(context, flow, now);
        }
    }

    private static void startFallbackTestIfArmed(Context context) {
        if (!"ARMED".equals(testState) || firstServerIp.isEmpty()) return;
        testIp = firstServerIp;
        long now = System.currentTimeMillis();
        testStartedAt = now;
        blockUntil = now + BLOCK_DURATION_MS;
        observeUntil = blockUntil + ALTERNATIVE_OBSERVE_MS;
        testState = "BLOCKING";
        DROPPED_PACKETS.set(0);
        for (Flow flow : FLOWS.values()) {
            flow.testOutbound.set(0);
            flow.testInbound.set(0);
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("test_state", testState)
                .putString("test_ip", testIp)
                .putLong("test_started", testStartedAt)
                .putLong("block_until", blockUntil)
                .putLong("observe_until", observeUntil)
                .putInt("dropped_packets", 0)
                .apply();
        addEvent(context, "بدأ اختبار الانتقال: إسقاط UDP/6001 إلى أول خادم مرشح لمدة "
                + (BLOCK_DURATION_MS / 1000L) + " ثوانٍ، ثم إعادة المرور تلقائياً.");
    }

    private static void checkAlternative(Context context, Flow flow, long now) {
        if (!"BLOCKING".equals(testState) && !"OBSERVING".equals(testState)) return;
        if (flow.ip.equals(testIp) || DROPPED_PACKETS.get() == 0) return;
        if (flow.testOutbound.get() >= 2 && flow.testInbound.get() >= 2) {
            testState = "ALTERNATIVE_SEEN";
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("test_state", testState)
                    .putString("alternative_ip", flow.ip)
                    .putString("alternative_domain", flow.domain)
                    .putLong("alternative_seen_at", now)
                    .apply();
            addEvent(context, "رُصد بعد الاختبار تدفق UDP/6001 ثنائي الاتجاه إلى وجهة بديلة: "
                    + flow.domain + " (" + flow.ip + "). هذا يثبت رصد البديل، لا يثبت وحده استمرار اللعب بنجاح.");
        }
    }

    /** Called immediately before sending a game-originated UDP datagram upstream. */
    public static boolean shouldDropUdp(String address, int port) {
        if (port != 6001 || address == null) return false;
        long now = System.currentTimeMillis();
        if (!"BLOCKING".equals(testState) || now >= blockUntil
                || !address.trim().equals(testIp)) return false;
        int count = DROPPED_PACKETS.incrementAndGet();
        if (count == 1 || count % 100 == 0) {
            Context context = appContext;
            if (context != null) {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putInt("dropped_packets", count).apply();
            }
        }
        return true;
    }

    public static void tick(Context context) {
        if (context == null) return;
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            if ("BLOCKING".equals(testState) && now >= blockUntil) {
                testState = "OBSERVING";
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putString("test_state", testState).apply();
                addEvent(context, "انتهت نافذة إسقاط الحزم؛ أُعيد تمرير UDP/6001 إلى الخادم الأول.");
            }
            if ("OBSERVING".equals(testState) && now >= observeUntil) {
                testState = DROPPED_PACKETS.get() == 0
                        ? "NO_PACKETS_DROPPED" : "NO_ALTERNATIVE_OBSERVED";
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putString("test_state", testState).apply();
                addEvent(context, DROPPED_PACKETS.get() == 0
                        ? "لم تُسقط أي حزمة من الخادم الأول أثناء نافذة الاختبار؛ النتيجة غير حاسمة."
                        : "أُسقطت حزم من الخادم الأول، لكن لم يُرصد تدفق ثنائي الاتجاه إلى خادم مباراة بديل خلال المهلة.");
            }
            if ("MATCH_PENDING".equals(state) && lastMatchActivity > 0L
                    && now - lastMatchActivity >= 25_000L) {
                state = "LOBBY";
                FLOWS.clear();
                firstServerIp = "";
                firstServerDomain = "";
                lastMatchActivity = 0L;
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putString("state", state)
                        .putString("first_server_ip", "")
                        .putString("first_server_domain", "")
                        .putLong("pending_timed_out_at", now).apply();
                addEvent(context, "لم تتأكد حالة المباراة خلال 25 ثانية؛ أُلغي MATCH_PENDING وعاد التصنيف إلى LOBBY.");
            }
            if ("MATCH_ACTIVE".equals(state) && lastMatchActivity > 0L
                    && now - lastMatchActivity >= MATCH_IDLE_END_MS) {
                state = "LOBBY";
                FLOWS.clear();
                firstServerIp = "";
                firstServerDomain = "";
                lastMatchActivity = 0L;
                ObservedTrafficStore.setPhase(context, "LOBBY");
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putString("state", state)
                        .putString("first_server_ip", "")
                        .putString("first_server_domain", "")
                        .putLong("match_idle_ended_at", now).apply();
                addEvent(context, "عاد التصنيف إلى LOBBY بعد خمول خوادم المباريات المرصودة لمدة 90 ثانية؛ هذا استنتاج زمني.");
            }
        }
    }

    public static boolean armFallbackTest(Context context) {
        if (context == null || !ObservedEndpointStore.isRunning(context)) return false;
        synchronized (LOCK) {
            if ("MATCH_ACTIVE".equals(state) || "MATCH_PENDING".equals(state)) return false;
            testState = "ARMED";
            testIp = "";
            blockUntil = 0L;
            testStartedAt = 0L;
            observeUntil = 0L;
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("test_state", testState)
                    .putString("test_ip", "")
                    .putLong("block_until", 0L)
                    .putLong("test_started", 0L)
                    .putLong("observe_until", 0L)
                    .putInt("dropped_packets", 0)
                    .remove("alternative_ip")
                    .remove("alternative_domain")
                    .apply();
            addEvent(context, "تم تجهيز اختبار الانتقال للمباراة القادمة. سيبدأ فقط بعد تأكيد MATCH_ACTIVE.");
            return true;
        }
    }

    public static void cancelFallbackTest(Context context, String reason) {
        if (context == null) return;
        synchronized (LOCK) {
            boolean wasActive = "ARMED".equals(testState) || "BLOCKING".equals(testState)
                    || "OBSERVING".equals(testState);
            if (!wasActive) return;
            testState = "CANCELLED";
            blockUntil = 0L;
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("test_state", testState)
                    .putLong("block_until", 0L).apply();
            addEvent(context, "أُلغي اختبار الانتقال"
                    + (reason == null || reason.trim().isEmpty() ? "." : ": " + reason));
        }
    }

    public static void forceLobby(Context context) {
        if (context == null) return;
        cancelFallbackTest(context, "انتهت المباراة أو عاد المستخدم إلى الواجهة");
        synchronized (LOCK) {
            boolean hadActiveMatch = !"LOBBY".equals(state)
                    || !"LOBBY".equals(ObservedTrafficStore.getPhase(context))
                    || !FLOWS.isEmpty()
                    || !firstServerIp.isEmpty()
                    || !firstServerDomain.isEmpty();
            state = "LOBBY";
            FLOWS.clear();
            firstServerIp = "";
            firstServerDomain = "";
            lastMatchActivity = 0L;
            ObservedTrafficStore.setPhase(context, "LOBBY");
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("state", state)
                    .putString("first_server_ip", "")
                    .putString("first_server_domain", "").apply();
            if (hadActiveMatch) {
                addEvent(context, "تم إنهاء تسجيل المباراة والعودة إلى LOBBY.");
            }
        }
    }

    public static JSONObject snapshot(Context context) {
        JSONObject result = new JSONObject();
        if (context == null) return result;
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            result.put("state", state);
            result.put("testState", testState);
            result.put("firstServerIp", firstServerIp);
            result.put("firstServerDomain", firstServerDomain);
            result.put("testIp", testIp);
            result.put("droppedPackets", DROPPED_PACKETS.get());
            result.put("lastMatchActivity", lastMatchActivity);
            JSONArray servers = new JSONArray();
            for (Flow flow : FLOWS.values()) {
                JSONObject item = new JSONObject();
                item.put("ip", flow.ip);
                item.put("domain", flow.domain);
                item.put("port", 6001);
                item.put("outbound", flow.outbound.get());
                item.put("inbound", flow.inbound.get());
                item.put("firstSeen", flow.firstSeen);
                item.put("lastSeen", flow.lastSeen);
                servers.put(item);
            }
            result.put("servers", servers);
            result.put("alternativeIp", prefs.getString("alternative_ip", ""));
            result.put("alternativeDomain", prefs.getString("alternative_domain", ""));
            result.put("testStarted", prefs.getLong("test_started", 0L));
            result.put("events", new JSONArray(prefs.getString("events", "[]")));
        } catch (JSONException ignored) {
        }
        return result;
    }

    private static void addEvent(Context context, String message) {
        if (context == null || message == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray old;
        try {
            old = new JSONArray(prefs.getString("events", "[]"));
        } catch (JSONException error) {
            old = new JSONArray();
        }
        JSONArray next = new JSONArray();
        JSONObject event = new JSONObject();
        try {
            event.put("time", System.currentTimeMillis());
            event.put("message", message.length() > 220 ? message.substring(0, 217) + "..." : message);
            next.put(event);
            for (int i = 0; i < old.length() && i < 14; i++) {
                JSONObject previous = old.optJSONObject(i);
                if (previous != null) next.put(previous);
            }
            prefs.edit().putString("events", next.toString()).apply();
        } catch (JSONException ignored) {
        }
        RelayDiagnostics.event(context, message);
    }
}
