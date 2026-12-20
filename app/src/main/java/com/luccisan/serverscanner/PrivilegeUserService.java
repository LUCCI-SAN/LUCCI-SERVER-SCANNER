package com.luccisan.serverscanner;

import android.system.Os;
import android.os.RemoteException;
import android.util.Log;

import rikka.shizuku.Shizuku;

public final class PrivilegeUserService extends IPrivilegeService.Stub {
    private static final String TAG = "LucciPrivilegeService";

    public PrivilegeUserService() {
        Log.i(TAG, "Shizuku UserService started");
    }

    @Override
    public String getRuntimeInfo() throws RemoteException {
        int uid = Os.getuid();
        int euid = Os.geteuid();
        int pid = Os.getpid();
        String identity = uid == 0 ? "ROOT (UID 0)" : (uid == 2000 ? "ADB SHELL (UID 2000)" : "UID " + uid);
        String selinux;
        try {
            selinux = Os.readlink("/proc/self/attr/current");
        } catch (Exception error) {
            selinux = "غير متاح";
        }
        return "تم تشغيل UserService بنجاح\n"
                + "الهوية الفعلية: " + identity + "\n"
                + "EUID: " + euid + " • PID: " + pid + "\n"
                + "SELinux: " + selinux + "\n"
                + "هذه نتيجة تنفيذ كود داخل عملية Shizuku نفسها. "
                + "صلاحية Shell لا تساوي Root ولا تمنح تلقائياً التحكم بجدار حماية Android.";
    }

    @Override
    public void destroy() {
        Log.i(TAG, "Shizuku UserService destroyed");
        System.exit(0);
    }
}