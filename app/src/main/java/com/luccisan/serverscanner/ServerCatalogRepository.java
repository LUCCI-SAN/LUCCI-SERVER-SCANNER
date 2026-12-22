package com.luccisan.serverscanner;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Read-only, remotely refreshable catalogue of observed OPBR match hostnames.
 *
 * The app never uploads the user's location or discovered endpoints. New
 * observations are stored locally and can be reviewed before being added to
 * the public catalogue by its maintainer.
 */
public final class ServerCatalogRepository {
    private static final String PREFS = "lucci_server_catalog";
    private static final String CACHED_JSON = "catalog_json";
    private static final String LAST_SYNC = "last_sync_success_ms";
    private static final long MIN_SYNC_INTERVAL_MS = 6L * 60L * 60L * 1000L;
    private static final int MAX_CATALOG_BYTES = 512 * 1024;
    private static final String CATALOG_URL =
            "https://raw.githubusercontent.com/LUCCI-SAN/LUCCI-SERVER-SCANNER/feat/location-aware-server-catalog/server-catalog/catalog.json";
    private static final Pattern MATCH_HOST = Pattern.compile(
            "^obr-([a-z0-9][a-z0-9-]*)-act-[0-9]+\\.bounty-rush\\.com$",
            Pattern.CASE_INSENSITIVE);
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ServerCatalogRepository() {}

    public interface Callback {
        void onCatalogReady(CatalogSnapshot snapshot, String source, String detail);
    }

    public static final class CatalogSnapshot {
        public final JSONObject json;
        public final int revision;
        public final String updatedAt;
        public final int regionCount;
        public final int verifiedRegionCount;
        public final int serverCount;

        private CatalogSnapshot(JSONObject value) {
            json = value;
            revision = value.optInt("revision", 0);
            updatedAt = value.optString("updatedAt", "");
            JSONArray regions = value.optJSONArray("regions");
            JSONArray servers = value.optJSONArray("servers");
            regionCount = regions == null ? 0 : regions.length();
            serverCount = servers == null ? 0 : servers.length();
            int verified = 0;
            if (regions != null) {
                for (int i = 0; i < regions.length(); i++) {
                    JSONObject region = regions.optJSONObject(i);
                    if (region != null && "verified".equalsIgnoreCase(
                            region.optString("status", "")) && hasCoordinates(region)) {
                        verified++;
                    }
                }
            }
            verifiedRegionCount = verified;
        }

        public String regionLabelForHost(String hostname) {
            String token = regionToken(hostname);
            if (token == null) return "منطقة غير معروفة";
            JSONArray regions = json.optJSONArray("regions");
            if (regions == null) return "المنطقة " + token + " (غير موثقة)";
            for (int i = 0; i < regions.length(); i++) {
                JSONObject region = regions.optJSONObject(i);
                if (region == null || !token.equalsIgnoreCase(region.optString("id", ""))) continue;
                String name = region.optString("name", token);
                return "verified".equalsIgnoreCase(region.optString("status", ""))
                        && hasCoordinates(region) ? name : name + " (غير موثقة)";
            }
            return token + " (اسم مستنتج من النطاق فقط)";
        }

        public String nearestVerifiedRegion(double userLatitude, double userLongitude) {
            JSONArray regions = json.optJSONArray("regions");
            if (regions == null) return "لا توجد مناطق موثقة في قاعدة البيانات";
            String bestName = null;
            double bestKm = Double.MAX_VALUE;
            for (int i = 0; i < regions.length(); i++) {
                JSONObject region = regions.optJSONObject(i);
                if (region == null
                        || !"verified".equalsIgnoreCase(region.optString("status", ""))
                        || !hasCoordinates(region)
                        || !hasAvailableServer(json, region.optString("id", ""))) continue;
                double lat = region.optDouble("latitude", Double.NaN);
                double lon = region.optDouble("longitude", Double.NaN);
                if (!Double.isFinite(lat) || !Double.isFinite(lon)) continue;
                double km = distanceKm(userLatitude, userLongitude, lat, lon);
                if (km < bestKm) {
                    bestKm = km;
                    bestName = region.optString("name", region.optString("id", "منطقة"));
                }
            }
            if (bestName == null) return "لم تُوثق إحداثيات أي منطقة سيرفرات بعد";
            return "أقرب منطقة موثقة: " + bestName + " (نحو "
                    + Math.round(bestKm) + " كم جغرافياً)";
        }
    }

    public static void sync(Context context, Callback callback) {
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            JSONObject cached = readCachedOrBundled(app, prefs);
            if (cached != null && callback != null) {
                CatalogSnapshot snapshot = new CatalogSnapshot(cached);
                MAIN.post(() -> callback.onCatalogReady(snapshot,
                        prefs.contains(CACHED_JSON) ? "cache" : "bundled",
                        "تم تحميل قاعدة البيانات المتاحة على الجهاز."));
            }

            long lastSync = prefs.getLong(LAST_SYNC, 0L);
            if (System.currentTimeMillis() - lastSync < MIN_SYNC_INTERVAL_MS) return;

            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(CATALOG_URL).openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(8000);
                connection.setUseCaches(false);
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("User-Agent", "LUCCI-Server-Scanner/1");
                int code = connection.getResponseCode();
                if (code < 200 || code >= 300) throw new java.io.IOException(
                        "HTTP " + code);
                String body;
                try (InputStream input = connection.getInputStream()) {
                    body = readBounded(input, MAX_CATALOG_BYTES);
                }
                JSONObject remote = new JSONObject(body);
                validateCatalog(remote);
                prefs.edit().putString(CACHED_JSON, remote.toString())
                        .putLong(LAST_SYNC, System.currentTimeMillis()).apply();
                if (callback != null) {
                    CatalogSnapshot snapshot = new CatalogSnapshot(remote);
                    MAIN.post(() -> callback.onCatalogReady(snapshot,
                            "online", "تم تحديث قاعدة البيانات من المصدر الخارجي."));
                }
            } catch (Exception error) {
                if (cached == null && callback != null) {
                    String detail = "تعذر الوصول إلى قاعدة البيانات الخارجية واستخدام النسخة المضمنة: "
                            + error.getClass().getSimpleName();
                    MAIN.post(() -> callback.onCatalogReady(null, "unavailable", detail));
                }
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private static JSONObject readCachedOrBundled(Context context, SharedPreferences prefs) {
        String cached = prefs.getString(CACHED_JSON, null);
        if (cached != null) {
            try {
                JSONObject parsed = new JSONObject(cached);
                validateCatalog(parsed);
                return parsed;
            } catch (Exception ignored) { }
        }
        try (InputStream input = context.getAssets().open("server-catalog.json")) {
            JSONObject bundled = new JSONObject(readBounded(input, MAX_CATALOG_BYTES));
            validateCatalog(bundled);
            return bundled;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void validateCatalog(JSONObject json) throws JSONException {
        if (json.optInt("schemaVersion", -1) != 1
                || json.optJSONArray("regions") == null
                || json.optJSONArray("servers") == null) {
            throw new JSONException("Unsupported server catalogue schema");
        }
    }

    private static boolean hasAvailableServer(JSONObject catalog, String regionId) {
        JSONArray servers = catalog.optJSONArray("servers");
        if (servers == null || regionId.isEmpty()) return false;
        for (int i = 0; i < servers.length(); i++) {
            JSONObject server = servers.optJSONObject(i);
            if (server == null || !regionId.equalsIgnoreCase(server.optString("regionId", ""))) continue;
            String status = server.optString("status", "candidate");
            if (!"retired".equalsIgnoreCase(status) && !"disabled".equalsIgnoreCase(status)) return true;
        }
        return false;
    }

    private static boolean hasCoordinates(JSONObject region) {
        if (!region.has("latitude") || !region.has("longitude")
                || region.isNull("latitude") || region.isNull("longitude")) return false;
        double latitude = region.optDouble("latitude", Double.NaN);
        double longitude = region.optDouble("longitude", Double.NaN);
        return Double.isFinite(latitude) && Double.isFinite(longitude)
                && latitude >= -90.0 && latitude <= 90.0
                && longitude >= -180.0 && longitude <= 180.0;
    }

    private static String regionToken(String hostname) {
        if (hostname == null) return null;
        Matcher matcher = MATCH_HOST.matcher(hostname.trim().toLowerCase(Locale.ROOT));
        return matcher.matches() ? matcher.group(1) : null;
    }

    private static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        double earthRadiusKm = 6371.0088;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return earthRadiusKm * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static String readBounded(InputStream input, int maxBytes) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) throw new java.io.IOException("Catalogue too large");
            output.write(buffer, 0, read);
        }
        return new String(output.toByteArray(), StandardCharsets.UTF_8);
    }
}
