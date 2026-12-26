package com.tiago.nuvemtiaruth;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.util.Log;

import java.util.ArrayDeque;

/** Mantém o app vivo enquanto ela manda ou copia arquivos, mesmo com a tela apagada. */
public class EnvioService extends Service {
    private static final ArrayDeque<Runnable> tarefas = new ArrayDeque<>();
    private static boolean rodando;

    static void envia(Context c) {
        Context a = c.getApplicationContext();
        faz(a, () -> Enviador.roda(a));
    }

    static void faz(Context c, Runnable r) {
        synchronized (tarefas) {
            tarefas.add(r);
        }
        try {
            c.startForegroundService(new Intent(c, EnvioService.class));
        } catch (IllegalStateException emSegundoPlano) {
            Log.w(Central.TAG, "serviço", emSegundoPlano);
            Central.EQUIPE.execute(() -> esvazia(null));
        }
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        startForeground(2, Central.notificacao(this, Central.CANAL, "Guardando seus arquivos", "Pode usar o celular normalmente.", true), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        Central.EQUIPE.execute(() -> esvazia(this));
        return START_NOT_STICKY;
    }

    private static void esvazia(EnvioService s) {
        synchronized (tarefas) {
            if (rodando) return;
            rodando = true;
        }
        for (Runnable r; ; ) {
            synchronized (tarefas) {
                r = tarefas.poll();
                if (r == null) {
                    rodando = false;
                    if (s != null) s.stopSelf();
                    return;
                }
            }
            try {
                r.run();
            } catch (RuntimeException e) {
                Log.e(Central.TAG, "tarefa", e);
            }
        }
    }

    /** O Android limita este tipo de serviço a 6 horas por dia; o resto continua pelo EnvioJob. */
    @Override public void onTimeout(int id, int tipo) {
        stopSelf();
    }

    @Override public IBinder onBind(Intent i) {
        return null;
    }
}
