package com.xiao.guard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class GuardReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Prefs p = new Prefs(context);
        if (!p.running()) return;
        String a = intent.getAction();
        Intent s = new Intent(context, GuardService.class);
        if (GuardService.ACTION_CHECK_MAIL.equals(a)) {
            s.setAction(GuardService.ACTION_CHECK_MAIL);
        } else {
            s.setAction(GuardService.ACTION_CHECK);
        }
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(s);
        else context.startService(s);
    }
}
