package com.yg.superdim;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机后重新拉起卸载看护进程（应用仍在安装状态时才有意义）。 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, final Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        final Context c = context.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try { UninstallGuard.pushAndStart(c); } catch (Exception ignored) {}
            }
        }).start();
    }
}
