package com.luccisan.serverscanner;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class BackgroundSetupActivity extends Activity {
    private static final int BG = 0xFF070B14;
    private static final int PANEL = 0xFF111A2B;
    private static final int BLUE = 0xFF287BFF;
    private static final int SILVER = 0xFFD5DCE8;
    private static final int MUTED = 0xFF9AA8BD;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        build();
    }

    private void build() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(20), dp(20), dp(28));
        scroll.addView(page);

        Button back = button("‹   العودة إلى LUCCI", false);
        page.addView(back, lp(-1, 48));
        back.setOnClickListener(v -> finish());

        TextView title = text("إعداد التشغيل في الخلفية", 23, SILVER, true);
        LinearLayout.LayoutParams tp = lp(-1, -2); tp.topMargin=dp(24); page.addView(title,tp);
        TextView intro = text("اضبط هذه الخيارات حتى يتمكن LUCCI من مواصلة مراقبة اتصال الشبكة أثناء لعب OPBR. تختلف أسماء القوائم حسب إصدار MIUI أو HyperOS.", 14, MUTED, false);
        LinearLayout.LayoutParams ip=lp(-1,-2); ip.topMargin=dp(9); page.addView(intro,ip);

        addStep(page,"01","السماح بالتشغيل التلقائي","افتح إعدادات الأمان في Xiaomi ثم التطبيقات ← إدارة التطبيقات ← LUCCI SERVER SCANNER ← التشغيل التلقائي، وفعّله إذا كان الخيار متاحاً.","افتح معلومات التطبيق",v->openAppInfo());
        addStep(page,"02","السماح بنشاط الخلفية","من صفحة معلومات التطبيق افتح البطارية، واختر «بدون قيود» أو «السماح بنشاط الخلفية» إن ظهر هذا الخيار.","فتح إعدادات البطارية",v->openBatterySettings());
        addStep(page,"03","تثبيت التطبيق في التطبيقات الأخيرة","افتح LUCCI ثم شاشة التطبيقات الأخيرة. إذا كان جهازك يوفر خيار القفل، استخدمه لإبقاء التطبيق مثبتاً. هذه الخطوة تختلف حسب إصدار النظام.","فهم الخطوة",v->showRecentAppsTip());
        addStep(page,"04","السماح بإشعار خدمة VPN","عند تشغيل المراقبة سيطلب Android موافقتك على اتصال VPN، وقد يظهر إشعار دائم للخدمة. اترك الإشعار ظاهراً ولا توقف الخدمة من لوحة الإشعارات.","معلومات عن VPN",v->showVpnTip());

        TextView note=text("مهم: هذه الإعدادات تقلل احتمال إيقاف التطبيق لكنها لا تضمن بقاءه دائماً؛ قد يوقف النظام الخدمة عند نفاد الذاكرة أو إعادة تشغيل الهاتف. لا يستطيع LUCCI تفعيل هذه الخيارات سراً، وستحتاج إلى تأكيدها بنفسك.",12,0xFFE9C27A,false);
        note.setPadding(dp(14),dp(14),dp(14),dp(14)); note.setBackground(box(0xFF211D16,0xFF69502B));
        LinearLayout.LayoutParams np=lp(-1,-2); np.topMargin=dp(16); page.addView(note,np);

        TextView footer=text("بعد إكمال الخطوات، ارجع إلى LUCCI. سنضيف فحصاً لما يمكن للنظام إظهاره من حالة الصلاحيات قبل بدء المراقبة.",12,MUTED,false);
        LinearLayout.LayoutParams fp=lp(-1,-2); fp.topMargin=dp(16); page.addView(footer,fp);
        setContentView(scroll);
    }

    private void addStep(LinearLayout parent,String number,String heading,String body,String action,android.view.View.OnClickListener click) {
        LinearLayout card=new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(dp(15),dp(15),dp(15),dp(15)); card.setBackground(box(PANEL,0xFF263B5B));
        LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView n=text(number,13,BLUE,true); n.setPadding(dp(10),dp(6),dp(10),dp(6)); n.setBackground(box(0xFF10264A,BLUE));
        top.addView(n); TextView h=text(heading,16,SILVER,true); LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(0,android.view.ViewGroup.LayoutParams.WRAP_CONTENT,1f); hp.leftMargin=dp(10); top.addView(h,hp);
        card.addView(top);
        TextView b=text(body,13,MUTED,false); LinearLayout.LayoutParams bp=lp(-1,-2); bp.topMargin=dp(10); card.addView(b,bp);
        Button go=button(action,true); LinearLayout.LayoutParams gp=lp(-1,44); gp.topMargin=dp(12); card.addView(go,gp); go.setOnClickListener(click);
        LinearLayout.LayoutParams cp=lp(-1,-2); cp.topMargin=dp(12); parent.addView(card,cp);
    }

    private void openAppInfo() {
        Intent i=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:"+getPackageName()));
        startActivity(i);
    }
    private void openBatterySettings() {
        try {
            Intent i;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) i=new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:"+getPackageName()));
            else i=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()));
            startActivity(i);
        } catch(Exception e) { openAppInfo(); }
    }
    private void showRecentAppsTip() {
        new android.app.AlertDialog.Builder(this).setTitle("التطبيقات الأخيرة")
            .setMessage("افتح شاشة التطبيقات الأخيرة، ثم اضغط مطولاً على بطاقة LUCCI أو افتح قائمة البطاقة وابحث عن رمز القفل. قد لا تتوفر هذه الميزة في بعض الأجهزة.")
            .setPositiveButton("حسناً",null).show();
    }
    private void showVpnTip() {
        new android.app.AlertDialog.Builder(this).setTitle("خدمة VPN المحلية")
            .setMessage("سيطلب Android موافقتك قبل إنشاء اتصال VPN محلي. هذه الخدمة مخصصة لرصد اتصالات الشبكة فقط في البداية، ولن يبدأ الحجب التلقائي. قد يظهر رمز VPN وإشعار مستمر أثناء عملها.")
            .setPositiveButton("حسناً",null).show();
    }
    private Button button(String label,boolean primary) {
        Button b=new Button(this); b.setText(label); b.setAllCaps(false); b.setTextSize(13); b.setTypeface(Typeface.DEFAULT,Typeface.BOLD); b.setTextColor(SILVER); b.setBackground(box(primary?0xFF123A79:0xFF151D2C,primary?BLUE:0xFF34445E)); return b;
    }
    private TextView text(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setGravity(Gravity.CENTER_VERTICAL); t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL)); return t;
    }
    private GradientDrawable box(int color,int stroke) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(15)); d.setStroke(dp(1),stroke); return d;
    }
    private LinearLayout.LayoutParams lp(int w,int h) {
        return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));
    }
    private int dp(float v) { return (int)(v*getResources().getDisplayMetrics().density+0.5f); }
}
