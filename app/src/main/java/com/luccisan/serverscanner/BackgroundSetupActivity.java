package com.luccisan.serverscanner;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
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
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class BackgroundSetupActivity extends Activity {
    private static final int BG=0xFF070B14, PANEL=0xFF111A2B, BLUE=0xFF287BFF;
    private static final int SILVER=0xFFD5DCE8, MUTED=0xFF9AA8BD;
    private SharedPreferences prefs;
    private Button continueButton;
    private CheckBox[] checks=new CheckBox[4];

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        prefs=getSharedPreferences("lucci_setup",MODE_PRIVATE);
        build();
    }

    private void build() {
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18),dp(18),dp(18),dp(28));
        scroll.addView(page,new ScrollView.LayoutParams(-1,-2));

        ImageView art=new ImageView(this);
        art.setImageResource(R.drawable.lucci_portrait);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(box(0xFF101D35,BLUE));
        art.setClipToOutline(true);
        page.addView(art,lp(-1,174));

        TextView brand=text("LUCCI SERVER SCANNER",20,SILVER,true);
        LinearLayout.LayoutParams bp=lp(-1,-2); bp.topMargin=dp(14); page.addView(brand,bp);
        TextView title=text("قبل البدء: أكمل إعداد التطبيق",19,BLUE,true);
        LinearLayout.LayoutParams tp=lp(-1,-2); tp.topMargin=dp(8); page.addView(title,tp);
        TextView intro=text("هذه الخطوات تساعد على تقليل احتمال إيقاف خدمة المراقبة أثناء لعب OPBR. افتح إعداد كل خطوة، نفّذها يدوياً، ثم ضع علامة تأكيد بجانبها.",13,MUTED,false);
        LinearLayout.LayoutParams ip=lp(-1,-2); ip.topMargin=dp(8); page.addView(intro,ip);

        addStep(page,0,"01","السماح بالتشغيل التلقائي",
            "من إعدادات Xiaomi افتح الأمان أو إدارة التطبيقات ← LUCCI SERVER SCANNER ← التشغيل التلقائي، ثم فعّله إذا كان الخيار موجوداً.",
            "فتح معلومات التطبيق",v->openAppInfo());
        addStep(page,1,"02","السماح بالعمل دون قيود بطارية",
            "من إعدادات البطارية الخاصة بالتطبيق اختر «بدون قيود» أو اسم الخيار المكافئ، ثم ارجع إلى LUCCI.",
            "فتح إعداد البطارية",v->openBatterySettings());
        addStep(page,2,"03","قفل التطبيق في شاشة التطبيقات الأخيرة",
            "افتح التطبيقات الأخيرة. من قائمة بطاقة LUCCI اختر رمز القفل إن كان متاحاً في إصدار MIUI لديك.",
            "عرض طريقة القفل",v->showRecentAppsTip());
        addStep(page,3,"04","السماح بإشعارات التطبيق",
            "اسمح بإشعارات LUCCI حتى يظهر إشعار خدمة المراقبة المستمرة عند تشغيلها. لا توقف الخدمة من الإشعار.",
            "فتح إعدادات الإشعارات",v->openNotificationSettings());

        TextView note=text("تنبيه: علامات التأكيد تعتمد على إقرارك أنت؛ لا يستطيع Android السماح للتطبيق بقراءة كل هذه الإعدادات تلقائياً. هذه الخطوات لا تضمن منع النظام من إيقاف الخدمة في كل الظروف.",11,0xFFE8B66A,false);
        note.setPadding(dp(13),dp(12),dp(13),dp(12));
        note.setBackground(box(0xFF211D16,0xFF69502B));
        LinearLayout.LayoutParams np=lp(-1,-2); np.topMargin=dp(14); page.addView(note,np);

        continueButton=button("أكملت جميع الخطوات — دخول التطبيق",true);
        LinearLayout.LayoutParams cp=lp(-1,50); cp.topMargin=dp(16); page.addView(continueButton,cp);
        continueButton.setOnClickListener(v->completeSetup());
        TextView footer=text("يجب تأكيد الخطوات الأربع للمتابعة. يمكنك فتح هذه الصفحة لاحقاً من زر إعداد التشغيل داخل التطبيق.",10,MUTED,false);
        LinearLayout.LayoutParams fp=lp(-1,-2); fp.topMargin=dp(10); page.addView(footer,fp);
        setContentView(scroll);
        refreshContinue();
    }

    private void addStep(LinearLayout parent,int index,String number,String heading,String body,String action,View.OnClickListener click) {
        LinearLayout card=new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14),dp(14),dp(14),dp(13));
        card.setBackground(box(PANEL,0xFF263B5B));
        LinearLayout top=new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView n=text(number,12,BLUE,true);
        n.setPadding(dp(9),dp(6),dp(9),dp(6));
        n.setBackground(box(0xFF10264A,BLUE));
        top.addView(n);
        TextView h=text(heading,15,SILVER,true);
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(0,-2,1f);
        hp.leftMargin=dp(10);
        top.addView(h,hp);
        card.addView(top);
        TextView description=text(body,12,MUTED,false);
        LinearLayout.LayoutParams dp=lp(-1,-2); dp.topMargin=dp(9); card.addView(description,dp);
        Button go=button(action,false);
        LinearLayout.LayoutParams gp=lp(-1,42); gp.topMargin=dp(10); card.addView(go,gp);
        go.setOnClickListener(click);
        CheckBox check=new CheckBox(this);
        check.setText("تم تنفيذ هذه الخطوة");
        check.setTextColor(SILVER);
        check.setTextSize(12);
        if (Build.VERSION.SDK_INT>=21) check.setButtonTintList(android.content.res.ColorStateList.valueOf(BLUE));
        check.setChecked(prefs.getBoolean("step_"+index,false));
        check.setOnCheckedChangeListener((buttonView,isChecked)->{
            SharedPreferences.Editor editor=prefs.edit().putBoolean("step_"+index,isChecked);
            if (!isChecked) editor.putBoolean("complete",false);
            editor.apply();
            refreshContinue();
        });
        LinearLayout.LayoutParams chk=lp(-1,-2); chk.topMargin=dp(5); card.addView(check,chk);
        checks[index]=check;
        LinearLayout.LayoutParams cardParams=lp(-1,-2); cardParams.topMargin=dp(12); parent.addView(card,cardParams);
    }

    private void refreshContinue() {
        if (continueButton==null) return;
        boolean all=true;
        for (CheckBox check:checks) if (check==null || !check.isChecked()) all=false;
        continueButton.setEnabled(all);
        continueButton.setAlpha(all?1f:0.45f);
    }

    private void completeSetup() {
        for (CheckBox check:checks) if (check==null || !check.isChecked()) {
            Toast.makeText(this,"أكمل الخطوات الأربع أولاً.",Toast.LENGTH_SHORT).show();
            return;
        }
        prefs.edit().putBoolean("complete",true).apply();
        startActivity(new Intent(this,MainActivity.class));
        finish();
    }

    private void openAppInfo() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
    }

    private void openBatterySettings() {
        try {
            if (Build.VERSION.SDK_INT>=23) {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,Uri.parse("package:"+getPackageName())));
            } else openAppInfo();
        } catch(Exception e) { openAppInfo(); }
    }

    private void openNotificationSettings() {
        try {
            Intent i=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName());
            startActivity(i);
        } catch(Exception e) { openAppInfo(); }
    }

    private void showRecentAppsTip() {
        new android.app.AlertDialog.Builder(this)
            .setTitle("قفل التطبيق في التطبيقات الأخيرة")
            .setMessage("افتح شاشة التطبيقات الأخيرة، ثم اضغط مطولاً على بطاقة LUCCI أو افتح قائمة البطاقة وابحث عن رمز القفل. قد لا تتوفر هذه الميزة في بعض أجهزة Xiaomi.")
            .setPositiveButton("حسناً",null).show();
    }

    @Override public void onBackPressed() {
        Toast.makeText(this,"أكمل إعداد التطبيق لتتمكن من المتابعة.",Toast.LENGTH_SHORT).show();
    }

    private Button button(String label,boolean primary) {
        Button b=new Button(this);
        b.setText(label); b.setAllCaps(false); b.setTextSize(12);
        b.setTypeface(Typeface.DEFAULT,Typeface.BOLD); b.setTextColor(SILVER);
        b.setBackground(box(primary?0xFF123A79:0xFF151D2C,primary?BLUE:0xFF34445E));
        return b;
    }

    private TextView text(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        return t;
    }

    private GradientDrawable box(int color,int stroke) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color);
        d.setCornerRadius(dp(15)); d.setStroke(dp(1),stroke); return d;
    }

    private LinearLayout.LayoutParams lp(int w,int h) {
        return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));
    }

    private int dp(float v) {
        return (int)(v*getResources().getDisplayMetrics().density+0.5f);
    }
}
