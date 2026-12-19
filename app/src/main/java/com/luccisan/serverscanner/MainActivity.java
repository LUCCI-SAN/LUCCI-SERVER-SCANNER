package com.luccisan.serverscanner;

import android.app.Activity;
import android.content.Context;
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
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int BG = 0xFF070B14;
    private static final int SURFACE = 0xFF111A2B;
    private static final int SURFACE_RAISED = 0xFF172238;
    private static final int RED = 0xFF287BFF;
    private static final int TEXT = 0xFFD5DCE8;
    private static final int MUTED = 0xFF9AA8BD;
    private static final int LINE = 0xFF263B5B;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private EditText hostInput;
    private EditText portInput;
    private Button testButton;
    private LinearLayout resultsContainer;
    private TextView resultSummary;
    private boolean activityDestroyed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window window = getWindow();
        window.setStatusBarColor(BG);
        window.setNavigationBarColor(BG);
        buildScreen();
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(18), dp(20), dp(30));
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        page.addView(buildTopBar());
        page.addView(space(10));
        page.addView(buildSetupButton());
        page.addView(space(16));
        page.addView(buildHeroCard());
        page.addView(space(16));
        page.addView(buildStatusCard());
        page.addView(space(12));
        page.addView(buildStatsRow());
        page.addView(space(20));
        page.addView(buildProbeCard());
        page.addView(space(14));
        page.addView(buildResultsCard());
        page.addView(space(14));
        page.addView(buildNoticeCard());
        setContentView(scroll);
    }

    private View buildTopBar() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView logo = text("LUCCI", 23, RED, true);
        logo.setLetterSpacing(0.12f);
        row.addView(logo, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView version = text("ANDROID  •  BETA 0.1", 10, MUTED, true);
        version.setPadding(dp(11), dp(8), dp(11), dp(8));
        version.setBackground(roundRect(SURFACE_RAISED, LINE, 1, 24));
        row.addView(version);
        return row;
    }

    private View buildSetupButton() {
        Button button = new Button(this);
        button.setText("إعداد التشغيل في الخلفية  ⚙");
        button.setTextColor(TEXT);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setBackground(roundRect(0xFF123A79, 0xFF287BFF, 1, 12));
        button.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, BackgroundSetupActivity.class)));
        return button;
    }

    private View buildHeroCard() {
        LinearLayout card = card();
        card.setBackground(gradient(new int[]{0xFF211016, 0xFF15151B}, RED, 1, 20));
        card.setPadding(dp(18), dp(20), dp(18), dp(20));
        TextView eyebrow = text("NETWORK INTELLIGENCE", 10, RED, true);
        eyebrow.setLetterSpacing(0.16f);
        card.addView(eyebrow);
        TextView title = text("SERVER SCANNER", 27, TEXT, true);
        title.setLetterSpacing(0.025f);
        LinearLayout.LayoutParams titleParams = params(-2, -2);
        titleParams.topMargin = dp(7);
        card.addView(title, titleParams);
        TextView description = text(
                "مختبر LUCCI لفحص نقاط الاتصال وقياس استجابتها.",
                13, 0xFFD0C9CE, false);
        LinearLayout.LayoutParams descriptionParams = params(-1, -2);
        descriptionParams.topMargin = dp(8);
        card.addView(description, descriptionParams);
        TextView foot = text(
                "الإصدار الأول: تشخيص DNS و TCP فقط — دون تعديل اتصال اللعبة.",
                11, MUTED, false);
        LinearLayout.LayoutParams footParams = params(-1, -2);
        footParams.topMargin = dp(13);
        card.addView(foot, footParams);
        return card;
    }

    private View buildStatusCard() {
        LinearLayout card = card();
        card.setPadding(dp(15), dp(15), dp(15), dp(15));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(text("●", 12, 0xFFE8B66A, true));
        TextView title = text("  حالة محرك المراقبة", 14, TEXT, true);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView state = text("وضع التشخيص", 10, 0xFFE8B66A, true);
        state.setPadding(dp(9), dp(6), dp(9), dp(6));
        state.setBackground(roundRect(0xFF302519, 0xFF59432B, 1, 18));
        row.addView(state);
        card.addView(row);
        TextView detail = text(
                "مصدر التقاط حركة OPBR غير مربوط بعد. لن نعرض عناوين على أنها خوادم للعبة قبل إثبات مصدرها.",
                12, MUTED, false);
        LinearLayout.LayoutParams detailParams = params(-1, -2);
        detailParams.topMargin = dp(9);
        card.addView(detail, detailParams);
        return card;
    }

    private View buildStatsRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(statCard("0", "عناوين مرصودة"), weightParams(1f));
        row.addView(new View(this), new LinearLayout.LayoutParams(dp(9), 1));
        row.addView(statCard("—", "خوادم OPBR مؤكدة"), weightParams(1f));
        row.addView(new View(this), new LinearLayout.LayoutParams(dp(9), 1));
        row.addView(statCard("0", "عمليات حجب"), weightParams(1f));
        return row;
    }

    private View statCard(String value, String label) {
        LinearLayout card = card();
        card.setPadding(dp(8), dp(14), dp(8), dp(14));
        TextView number = text(value, 22, TEXT, true);
        number.setGravity(Gravity.CENTER);
        card.addView(number);
        TextView caption = text(label, 10, MUTED, false);
        caption.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams captionParams = params(-1, -2);
        captionParams.topMargin = dp(5);
        card.addView(caption, captionParams);
        return card;
    }

    private View buildProbeCard() {
        LinearLayout card = card();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(text("اختبار عنوان يدوي", 17, TEXT, true));
        TextView hint = text(
                "أدخل نطاقاً أو IP ومنفذاً. سيجري التطبيق حل DNS ومحاولة فتح اتصال TCP.",
                12, MUTED, false);
        LinearLayout.LayoutParams hintParams = params(-1, -2);
        hintParams.topMargin = dp(6);
        card.addView(hint, hintParams);

        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.HORIZONTAL);
        fields.setGravity(Gravity.CENTER_VERTICAL);
        hostInput = input("النطاق أو IP", false);
        fields.addView(hostInput, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        fields.addView(new View(this), new LinearLayout.LayoutParams(dp(9), 1));
        portInput = input("443", true);
        portInput.setText("443");
        fields.addView(portInput, new LinearLayout.LayoutParams(dp(82),
                ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams fieldsParams = params(-1, 50);
        fieldsParams.topMargin = dp(14);
        card.addView(fields, fieldsParams);

        testButton = new Button(this);
        testButton.setText("اختبر الاتصال");
        testButton.setTextColor(0xFFFFFFFF);
        testButton.setTextSize(14);
        testButton.setAllCaps(false);
        testButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        testButton.setBackground(roundRect(RED, RED, 0, 12));
        testButton.setPadding(dp(12), dp(11), dp(12), dp(11));
        LinearLayout.LayoutParams buttonParams = params(-1, 48);
        buttonParams.topMargin = dp(12);
        card.addView(testButton, buttonParams);
        testButton.setOnClickListener(view -> startProbe());

        TextView note = text(
                "تنبيه: زمن TCP ليس Ping اللعبة، ولا يثبت أن العنوان تابع لخادم مباراة.",
                10, 0xFFE8B66A, false);
        LinearLayout.LayoutParams noteParams = params(-1, -2);
        noteParams.topMargin = dp(11);
        card.addView(note, noteParams);
        return card;
    }

    private View buildResultsCard() {
        LinearLayout card = card();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(text("نتائج الفحص", 17, TEXT, true));
        resultSummary = text("لم يتم إجراء اختبار بعد.", 12, MUTED, false);
        LinearLayout.LayoutParams summaryParams = params(-1, -2);
        summaryParams.topMargin = dp(7);
        card.addView(resultSummary, summaryParams);
        resultsContainer = new LinearLayout(this);
        resultsContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams resultsParams = params(-1, -2);
        resultsParams.topMargin = dp(12);
        card.addView(resultsContainer, resultsParams);
        return card;
    }

    private View buildNoticeCard() {
        LinearLayout card = card();
        card.setPadding(dp(15), dp(14), dp(15), dp(14));
        card.addView(text("ما الذي لا يفعله هذا الإصدار؟", 13, TEXT, true));
        TextView body = text(
                "لا يلتقط حركة اللعبة، ولا يحدد خوادم المباريات تلقائياً، ولا يقيس فقد الحزم، ولا يحجب أو يغيّر مسار أي اتصال. هذه حدود مقصودة إلى أن نضيف مصدر رصد موثوقاً ونختبره دون قطع اتصال اللعبة.",
                11, MUTED, false);
        LinearLayout.LayoutParams bodyParams = params(-1, -2);
        bodyParams.topMargin = dp(7);
        card.addView(body, bodyParams);
        return card;
    }

    private void startProbe() {
        final String host = hostInput.getText().toString().trim();
        final String portText = portInput.getText().toString().trim();
        if (host.isEmpty()) {
            hostInput.setError("أدخل نطاقاً أو عنوان IP");
            hostInput.requestFocus();
            return;
        }
        final int port;
        try {
            port = Integer.parseInt(portText);
            if (port < 1 || port > 65535) throw new NumberFormatException();
        } catch (NumberFormatException error) {
            portInput.setError("منفذ غير صالح");
            portInput.requestFocus();
            return;
        }

        hideKeyboard();
        testButton.setEnabled(false);
        testButton.setText("جارٍ الاختبار...");
        resultSummary.setText("يتم حل DNS وقياس إنشاء اتصال TCP...");
        resultsContainer.removeAllViews();
        worker.execute(() -> {
            try {
                List<ProbeResult> results = EndpointProbe.run(host, port);
                runOnUiThread(() -> {
                    if (!activityDestroyed) showResults(results);
                });
            } catch (IllegalArgumentException error) {
                runOnUiThread(() -> {
                    if (!activityDestroyed) showError(error.getMessage());
                });
            } catch (IOException error) {
                runOnUiThread(() -> {
                    if (!activityDestroyed) showError(
                            "تعذر حل النطاق أو الوصول إلى الشبكة. تحقق من العنوان والإنترنت.");
                });
            }
        });
    }

    private void showResults(List<ProbeResult> results) {
        testButton.setEnabled(true);
        testButton.setText("اختبر الاتصال");
        if (results == null || results.isEmpty()) {
            resultSummary.setText("لم يُرجع DNS أي عنوان لهذا الاسم.");
            return;
        }
        int successCount = 0;
        for (int i = 0; i < results.size(); i++) {
            ProbeResult result = results.get(i);
            if (result.connected) successCount++;
            resultsContainer.addView(resultRow(result));
            if (i < results.size() - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(LINE);
                LinearLayout.LayoutParams dividerParams = params(-1, 1);
                dividerParams.topMargin = dp(10);
                dividerParams.bottomMargin = dp(10);
                resultsContainer.addView(divider, dividerParams);
            }
        }
        resultSummary.setText("العناوين: " + results.size()
                + "  •  اتصالات TCP الناجحة: " + successCount);
    }

    private View resultRow(ProbeResult result) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView address = text(result.address, 13, TEXT, true);
        address.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        top.addView(address, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView quality = text(QualityClassifier.label(result), 10,
                QualityClassifier.color(result), true);
        top.addView(quality);
        row.addView(top);
        String timing = "DNS: " + result.dnsMillis + " ms";
        if (result.connected) timing += "    TCP: " + result.connectMillis + " ms";
        else timing += "    " + result.detail;
        TextView details = text(timing, 11, MUTED, false);
        LinearLayout.LayoutParams detailParams = params(-1, -2);
        detailParams.topMargin = dp(6);
        row.addView(details, detailParams);
        return row;
    }

    private void showError(String message) {
        testButton.setEnabled(true);
        testButton.setText("اختبر الاتصال");
        resultSummary.setText(message == null ? "حدث خطأ غير متوقع." : message);
    }

    private EditText input(String hint, boolean numeric) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setTextSize(13);
        field.setTextColor(TEXT);
        field.setHintTextColor(MUTED);
        field.setHint(hint);
        field.setPadding(dp(12), dp(8), dp(12), dp(8));
        field.setBackground(roundRect(SURFACE_RAISED, LINE, 1, 10));
        field.setInputType(numeric ? 2 : 33);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        return field;
    }

    private LinearLayout card() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackground(roundRect(SURFACE, LINE, 1, 16));
        return layout;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTypeface(Typeface.create("sans-serif", bold
                ? Typeface.BOLD : Typeface.NORMAL));
        view.setIncludeFontPadding(true);
        return view;
    }

    private GradientDrawable roundRect(int color, int strokeColor,
                                       int strokeWidth, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (strokeWidth > 0) drawable.setStroke(dp(strokeWidth), strokeColor);
        return drawable;
    }

    private GradientDrawable gradient(int[] colors, int strokeColor,
                                      int strokeWidth, int radius) {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, colors);
        drawable.setCornerRadius(dp(radius));
        if (strokeWidth > 0) drawable.setStroke(dp(strokeWidth), strokeColor);
        return drawable;
    }

    private View space(int heightDp) {
        View view = new View(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(1, dp(heightDp)));
        return view;
    }

    private LinearLayout.LayoutParams params(int width, int height) {
        return new LinearLayout.LayoutParams(width < 0 ? width : dp(width),
                height < 0 ? height : dp(height));
    }

    private LinearLayout.LayoutParams weightParams(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void hideKeyboard() {
        try {
            InputMethodManager manager =
                    (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (manager != null) manager.hideSoftInputFromWindow(hostInput.getWindowToken(), 0);
        } catch (Exception ignored) {
            // Keyboard visibility must not stop a network test.
        }
    }

    @Override
    protected void onDestroy() {
        activityDestroyed = true;
        worker.shutdownNow();
        super.onDestroy();
    }
}
