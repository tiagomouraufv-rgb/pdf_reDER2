package com.tiago.nuvemtiaruth;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Depois de religar o celular ou de atualizar o app, a nuvem volta sozinha. */
public class Receptor extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        if (Central.modo(c).equals("guarda")) ServidorService.liga(c);
        else if (Central.modo(c).equals("usa")) EnvioJob.agenda(c);
    }
}
