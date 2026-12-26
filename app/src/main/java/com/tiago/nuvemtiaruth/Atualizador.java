package com.tiago.nuvemtiaruth;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.util.Log;

import com.tiago.nuvemtiaruth.nucleo.Util;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.HttpsURLConnection;

/** Procura versão nova na página do app no GitHub, confere o arquivo e instala por cima, sem apagar nada. */
public final class Atualizador extends BroadcastReceiver {
    private static final String ENDERECO = "https://github.com/tiagomouraufv-rgb/pdf_reDER2/releases/latest/download/versao.json";
    private static final AtomicBoolean ocupado = new AtomicBoolean();

    /** "", procurando, nova, baixando, instalando, atual, erro */
    static volatile String situacao = "", versao = "", notas = "";
    static volatile int porcento;
    private static JSONObject nova;

    static JSONObject comoJson(Context c) throws JSONException {
        return new JSONObject().put("situacao", situacao).put("versao", versao).put("notas", notas).put("porcento", porcento).put("sozinho", sozinho(c)).put("podeInstalar", c.getPackageManager().canRequestPackageInstalls());
    }

    static boolean sozinho(Context c) {
        return Central.ajustes(c).getBoolean("atualizaSozinho", true);
    }

    private static void muda(String s) {
        situacao = s;
        Central.avisa();
    }

    private static HttpsURLConnection abre(String u) throws IOException {
        if (!u.startsWith("https://")) throw new IOException("endereço sem cadeado");
        HttpsURLConnection c = (HttpsURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setUseCaches(false);
        if (c.getResponseCode() != 200) throw new IOException("resposta " + c.getResponseCode());
        return c;
    }

    /** Roda fora da tela. "pediu" = ela tocou no botão; sem isso, só instala se "Atualizar sozinho" estiver ligado. */
    static void procura(Context c, boolean pediu) {
        if (!ocupado.compareAndSet(false, true)) return;
        try {
            muda("procurando");
            JSONObject j;
            try (InputStream in = abre(ENDERECO).getInputStream()) {
                j = new JSONObject(new String(Util.tudo(in, 1 << 16), StandardCharsets.UTF_8));
            }
            long minha = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode();
            if (j.getLong("versionCode") <= minha) {
                muda("atual");
                return;
            }
            nova = j;
            versao = j.getString("versionName");
            notas = j.optString("notas");
            muda("nova");
            // instalar pede, uma única vez, a permissão de instalar apps: isso só acontece quando ela toca no botão
            if (pediu || sozinho(c) && c.getPackageManager().canRequestPackageInstalls()) instala(c);
        } catch (Exception e) {
            Log.w(Central.TAG, "atualização", e);
            muda("erro");
        } finally {
            ocupado.set(false);
        }
    }

    private static void instala(Context c) throws IOException, JSONException {
        muda("baixando");
        File f = new File(c.getCacheDir(), "nova.apk");
        HttpsURLConnection h = abre(nova.getString("url"));
        long total = h.getContentLengthLong(), feito = 0;
        try (InputStream in = h.getInputStream(); FileOutputStream o = new FileOutputStream(f)) {
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) {
                o.write(b, 0, n);
                feito += n;
                int p = total > 0 ? (int) (100 * feito / total) : 0;
                if (p != porcento) {
                    porcento = p;
                    Central.avisa();
                }
            }
        }
        if (!Util.igual(nova.getString("sha256"), Util.sha(f))) {
            f.delete();
            throw new IOException("O arquivo baixado não confere.");
        }
        try {
            instala(c, f);
        } finally {
            f.delete();
        }
    }

    static void instala(Context c, File f) throws IOException {
        muda("instalando");
        PackageInstaller i = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        // o Android só aceita se for o mesmo app, com a mesma assinatura
        p.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = i.createSession(p);
        try (PackageInstaller.Session s = i.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream o = s.openWrite("app", 0, f.length())) {
                Util.copia(in, o);
                s.fsync(o);
            }
            Intent r = new Intent(c, Atualizador.class);
            s.commit(PendingIntent.getBroadcast(c, id, r, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
        }
    }

    @SuppressWarnings("deprecation")
    @Override public void onReceive(Context c, Intent i) {
        int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent pergunta = i.getParcelableExtra(Intent.EXTRA_INTENT);
            muda("nova");
            if (Central.tela != null && pergunta != null) c.startActivity(pergunta.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            else Central.notifica(c, 3, "Tem versão nova", "Toque para atualizar a Nuvem da Tia Ruth.");
        } else if (s != PackageInstaller.STATUS_SUCCESS) {
            Log.w(Central.TAG, "instalação " + s + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            muda(s == PackageInstaller.STATUS_FAILURE_ABORTED ? "nova" : "erro");
        }
    }
}
