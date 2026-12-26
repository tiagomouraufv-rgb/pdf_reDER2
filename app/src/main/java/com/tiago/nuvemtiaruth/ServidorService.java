package com.tiago.nuvemtiaruth;

import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.nsd.NsdManager;
import android.net.wifi.WifiManager;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import com.tiago.nuvemtiaruth.nucleo.Diario;
import com.tiago.nuvemtiaruth.nucleo.Http;
import com.tiago.nuvemtiaruth.nucleo.Nuvem;
import com.tiago.nuvemtiaruth.nucleo.Servico;
import com.tiago.nuvemtiaruth.nucleo.Tls;
import com.tiago.nuvemtiaruth.nucleo.Util;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** O celular que fica em casa: mantém a nuvem ligada o dia todo. */
public class ServidorService extends Service implements Servico.Aparelho {
    static volatile Nuvem nuvem;
    static volatile Servico servico;
    static volatile String erro = "", ultimo = "";

    private static ServidorService eu;
    private Http porta, portaPc;
    private NsdManager.RegistrationListener anuncio;
    private PowerManager.WakeLock acordado;
    private WifiManager.WifiLock wifi;
    private ScheduledExecutorService relogio;
    private long faxina;

    static void liga(Context c) {
        if (!Central.modo(c).equals("guarda") || Central.ajustes(c).getString("pasta", "").isEmpty()) return;
        try {
            c.startForegroundService(new Intent(c, ServidorService.class));
        } catch (IllegalStateException e) {
            Log.w(Central.TAG, "servidor", e);
        }
    }

    static boolean ligado() {
        ServidorService s = eu;
        return s != null && s.porta != null;
    }

    @Override public void onCreate() {
        eu = this;
        acordado = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tiaruth:nuvem");
        acordado.acquire();
        wifi = getSystemService(WifiManager.class).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "tiaruth:nuvem");
        wifi.acquire();
        relogio = Executors.newSingleThreadScheduledExecutor();
        relogio.scheduleWithFixedDelay(this::cuida, 0, 20, TimeUnit.SECONDS);
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        startForeground(1, Central.notificacao(this, Central.CANAL, "Nuvem ligada", "Deixe este celular na tomada e no Wi-Fi.", true), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        return START_STICKY;
    }

    /** Liga o que faltar e confere, a cada 20 segundos, se o cartão continua lá. */
    private void cuida() {
        try {
            if (nuvem == null) {
                nuvem = new Nuvem(new File(Central.ajustes(this).getString("pasta", "")));
                servico = new Servico(nuvem, new Diario(new File(getFilesDir(), "amigos.jsonl")), this);
            }
            if (porta == null) {
                Http p = new Http(Tls.servidor(Chave.gerentes()), Central.PORTA, true, servico::app);
                anuncio = Descoberta.anuncia(this, Chave.digital(), p.numero());
                porta = p;
                Central.avisa();
            }
            diz(nuvem.presente() ? "" : "O cartão de memória saiu do lugar.");
            if (portaPc != null && !servico.pcAberto()) fechaPc();
            if (System.currentTimeMillis() - faxina > 6 * 3600000L) {
                faxina = System.currentTimeMillis();
                nuvem.faxina(faxina);
                Atualizador.procura(this, false);
            }
        } catch (IOException | GeneralSecurityException | RuntimeException e) {
            Log.w(Central.TAG, "cuida", e);
            diz(nuvem == null ? "Não achei o cartão de memória." : "Não consegui ligar a nuvem. Vou tentar de novo.");
        }
    }

    private void diz(String novo) {
        if (novo.equals(erro)) return;
        erro = novo;
        getSystemService(NotificationManager.class).notify(1, Central.notificacao(this, Central.CANAL, novo.isEmpty() ? "Nuvem ligada" : "A nuvem precisa de ajuda", novo.isEmpty() ? "Deixe este celular na tomada e no Wi-Fi." : novo, true));
        Central.avisa();
    }

    /** Abre a página do computador e devolve o código. Fecha sozinha. */
    static synchronized String abrePc() throws IOException, GeneralSecurityException {
        ServidorService s = eu;
        if (s == null || servico == null) throw new IOException("A nuvem ainda está ligando.");
        String codigo = servico.abrePc();
        if (s.portaPc == null) s.portaPc = new Http(Tls.servidor(Chave.gerentes()), Central.PORTA_PC, false, servico::pc);
        return codigo;
    }

    static synchronized void fechaPc() {
        if (servico != null) servico.fechaPc();
        ServidorService s = eu;
        if (s != null && s.portaPc != null) {
            s.portaPc.fecha();
            s.portaPc = null;
            Central.avisa();
        }
    }

    @Override public void onDestroy() {
        relogio.shutdownNow();
        fechaPc();
        if (porta != null) porta.fecha();
        if (anuncio != null) getSystemService(NsdManager.class).unregisterService(anuncio);
        wifi.release();
        acordado.release();
        eu = null;
        nuvem = null;
        servico = null;
    }

    @Override public IBinder onBind(Intent i) {
        return null;
    }

    // ---------- o que o Servico pede ao Android ----------

    @Override public byte[] miniatura(File f, String tipo) {
        return Midia.miniatura(f, tipo, 512);
    }

    @Override public byte[] pagina(String nome) throws IOException {
        try (InputStream in = getAssets().open("web/" + nome)) {
            return Util.tudo(in, 4 << 20);
        }
    }

    @Override public void mudou(String frase) {
        ultimo = frase;
        Central.avisa();
    }

    @Override public String nome() {
        return Central.nomeDoAparelho();
    }
}
