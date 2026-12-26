package com.tiago.nuvemtiaruth;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Log;

import com.tiago.nuvemtiaruth.nucleo.Achados;
import com.tiago.nuvemtiaruth.nucleo.Cliente;
import com.tiago.nuvemtiaruth.nucleo.Convite;
import com.tiago.nuvemtiaruth.nucleo.Diario;
import com.tiago.nuvemtiaruth.nucleo.Util;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** O que as várias partes do app compartilham: ajustes, conexão e o aviso de "mudou" para a tela. */
final class Central {
    static final String TAG = "TiaRuth";
    static final String CANAL = "nuvem", CANAL_AVISO = "avisos";
    static final int PORTA = 8765, PORTA_PC = 8766;
    static final String PASTA = "Nuvem da Tia Ruth";
    static final ExecutorService EQUIPE = Executors.newFixedThreadPool(6);

    interface Ouvinte { void mudou(); }

    static volatile Ouvinte tela;
    private static Achados achados;
    private static JSONArray listaGuardada;

    private Central() {}

    static void avisa() {
        Ouvinte o = tela;
        if (o != null) o.mudou();
    }

    static SharedPreferences ajustes(Context c) {
        return c.getApplicationContext().getSharedPreferences("ajustes", Context.MODE_PRIVATE);
    }

    /** "usa" (celular da tia), "guarda" (o que fica em casa) ou vazio, antes da escolha. */
    static String modo(Context c) {
        return ajustes(c).getString("modo", "");
    }

    static boolean temAcesso() {
        return Environment.isExternalStorageManager();
    }

    static String versao(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    // ---------- avisos do Android ----------

    static Notification notificacao(Context c, String canal, String titulo, String texto, boolean fixa) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CANAL, "Nuvem ligada", NotificationManager.IMPORTANCE_LOW));
        m.createNotificationChannel(new NotificationChannel(CANAL_AVISO, "Avisos", NotificationManager.IMPORTANCE_DEFAULT));
        return new Notification.Builder(c, canal).setSmallIcon(R.drawable.ic_nuvem).setContentTitle(titulo).setContentText(texto).setOngoing(fixa).setAutoCancel(!fixa)
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build();
    }

    static void notifica(Context c, int id, String titulo, String texto) {
        c.getSystemService(NotificationManager.class).notify(id, notificacao(c, CANAL_AVISO, titulo, texto, false));
    }

    // ---------- celular da tia ----------

    static synchronized Achados achados(Context c) throws IOException {
        if (achados == null) achados = new Achados(new Diario(new File(c.getFilesDir(), "achados.jsonl")));
        return achados;
    }

    static List<Achados.Raiz> raizes() {
        File r = Environment.getExternalStorageDirectory();
        List<Achados.Raiz> l = new ArrayList<>();
        l.add(new Achados.Raiz(new File(r, "Android/media/com.whatsapp/WhatsApp/Media"), "WhatsApp"));
        l.add(new Achados.Raiz(new File(r, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media"), "WhatsApp"));
        l.add(new Achados.Raiz(new File(r, "WhatsApp/Media"), "WhatsApp"));
        for (String t : new String[]{"org.telegram.messenger", "org.telegram.messenger.web"}) l.add(new Achados.Raiz(new File(r, "Android/media/" + t + "/Telegram"), "Telegram"));
        l.add(new Achados.Raiz(new File(r, "Telegram"), "Telegram"));
        l.add(new Achados.Raiz(new File(r, "DCIM"), "Câmera"));
        l.add(new Achados.Raiz(new File(r, "Pictures"), "Imagens"));
        l.add(new Achados.Raiz(new File(r, "Movies"), "Vídeos"));
        l.add(new Achados.Raiz(new File(r, "Download"), "Baixados"));
        l.add(new Achados.Raiz(new File(r, "Documents"), "Documentos"));
        return l;
    }

    static boolean pareado(Context c) {
        return Util.ehSha(ajustes(c).getString("digital", ""));
    }

    /** Lê o QR code e apresenta este celular ao que guarda. */
    static String pareia(Context c, Convite v) throws IOException, GeneralSecurityException, JSONException {
        Cliente x = new Cliente(v.ip, v.porta, v.digital, Chave.gerentes());
        String nome = x.pareia(v.segredo, nomeDoAparelho()).optString("nome");
        ajustes(c).edit().putString("digital", v.digital).putString("ip", v.ip).putInt("porta", v.porta).putString("servidor", nome).apply();
        return nome;
    }

    static String nomeDoAparelho() {
        return android.os.Build.MANUFACTURER.toLowerCase(java.util.Locale.ROOT).equals("samsung") ? "Samsung " + android.os.Build.MODEL : android.os.Build.MODEL;
    }

    static boolean noWifi(Context c) {
        ConnectivityManager m = c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities n = m.getNetworkCapabilities(m.getActiveNetwork());
        return n != null && (n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || n.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET));
    }

    /** Uma conexão que respondeu agora. Se o endereço mudou, procura o celular na rede de casa. */
    static Cliente conecta(Context c) throws IOException {
        SharedPreferences a = ajustes(c);
        String digital = a.getString("digital", ""), ip = a.getString("ip", "");
        int porta = a.getInt("porta", PORTA);
        try {
            Cliente x = new Cliente(ip, porta, digital, Chave.gerentes());
            try {
                guardaEstado(c, x.estado());
                return x;
            } catch (Cliente.Recusado r) {
                throw r;
            } catch (IOException naoRespondeu) {
                String[] novo = Descoberta.procura(c, digital);
                if (novo == null) throw naoRespondeu;
                x = new Cliente(novo[0], Integer.parseInt(novo[1]), digital, Chave.gerentes());
                guardaEstado(c, x.estado());
                a.edit().putString("ip", novo[0]).putInt("porta", Integer.parseInt(novo[1])).apply();
                return x;
            }
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    private static void guardaEstado(Context c, JSONObject e) {
        ajustes(c).edit().putString("estado", e.toString()).putLong("visto", System.currentTimeMillis()).apply();
    }

    private static File arquivoDaLista(Context c) {
        return new File(c.getFilesDir(), "nuvem.json");
    }

    static synchronized JSONArray listaGuardada(Context c) {
        if (listaGuardada == null) {
            listaGuardada = new JSONArray();
            File f = arquivoDaLista(c);
            if (f.isFile()) try (FileInputStream in = new FileInputStream(f)) {
                listaGuardada = new JSONArray(new String(Util.tudo(in, 64 << 20), StandardCharsets.UTF_8));
            } catch (IOException | JSONException e) {
                Log.w(TAG, "lista", e);
            }
        }
        return listaGuardada;
    }

    static synchronized void guardaLista(Context c, JSONArray l) {
        listaGuardada = l;
        try (FileOutputStream o = new FileOutputStream(arquivoDaLista(c))) {
            o.write(l.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Log.w(TAG, "lista", e);
        }
    }

    static List<JSONObject> comoLista(JSONArray a) {
        List<JSONObject> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) l.add(a.optJSONObject(i));
        return l;
    }

    // ---------- celular que guarda ----------

    /** Onde dá para guardar: os cartões de memória primeiro, a memória do celular por último. */
    static JSONArray lugares(Context c) throws JSONException {
        JSONArray a = new JSONArray();
        StorageManager m = c.getSystemService(StorageManager.class);
        for (int passo = 0; passo < 2; passo++) for (StorageVolume v : m.getStorageVolumes()) {
            File d = v.getDirectory();
            if (d == null || v.isPrimary() != (passo == 1) || !Environment.MEDIA_MOUNTED.equals(v.getState())) continue;
            a.put(new JSONObject().put("pasta", new File(d, PASTA).getPath()).put("cartao", !v.isPrimary()).put("nome", v.isPrimary() ? "Memória do celular" : "Cartão de memória")
                    .put("livre", d.getUsableSpace()).put("total", d.getTotalSpace()));
        }
        return a;
    }

    /** O endereço deste celular na rede de casa. */
    static String meuIp() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                String nome = n.getName();
                boolean casa = nome.startsWith("wlan") || nome.startsWith("eth") || nome.startsWith("swlan") || nome.startsWith("ap");
                for (InetAddress i : Collections.list(n.getInetAddresses()))
                    if (casa && i instanceof Inet4Address && i.isSiteLocalAddress()) return i.getHostAddress();
            }
        } catch (java.net.SocketException e) {
            Log.w(TAG, "rede", e);
        }
        return null;
    }
}
