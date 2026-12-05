package com.archmoba.robotruntime;

import android.content.*;

/** Resume only an explicitly enabled bubble after reboot or package replacement. */
public final class FloatingFaceRecovery extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        String a=i.getAction();
        if(Intent.ACTION_BOOT_COMPLETED.equals(a)||Intent.ACTION_MY_PACKAGE_REPLACED.equals(a))FloatingFaceService.startIfAllowed(c);
    }
}
