package com.luccisan.serverscanner;

final class QualityClassifier {
    private QualityClassifier() {
    }

    static String label(ProbeResult result) {
        if (result == null || !result.connected) return "لم يكتمل الاتصال";
        if (result.connectMillis <= 120L) return "جيد مبدئياً";
        if (result.connectMillis <= 250L) return "متوسط مبدئياً";
        return "مرتفع مبدئياً";
    }

    static int color(ProbeResult result) {
        if (result == null || !result.connected) return 0xFFE8B66A;
        if (result.connectMillis <= 120L) return 0xFF68C99A;
        if (result.connectMillis <= 250L) return 0xFFE8B66A;
        return 0xFFE56A76;
    }
}
