package com.tiago.nuvemtiaruth;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.util.Log;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;
import com.tiago.nuvemtiaruth.nucleo.Achados;
import com.tiago.nuvemtiaruth.nucleo.Util;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A única tela. O desenho dela está em assets/web. */
public class MainActivity extends Activity {
    private static final String CASA = "https://app.local/";
    private static final int PENDRIVE = 71;

    WebView web;
    private Ponte ponte;
    private final Handler maos = new Handler(Looper.getMainLooper());
    private final Runnable conta = () -> web.evaluateJavascript("window.mudou&&mudou()", null);
    private boolean esperandoInstalar;

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ponte = new Ponte(this);
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(0xf6, 0xf5, 0xf0));
        setContentView(web);
        ((android.view.View) web.getParent()).setBackgroundColor(Color.rgb(0xf6, 0xf5, 0xf0));
        ((android.view.View) web.getParent()).setOnApplyWindowInsetsListener((v, i) -> {
            Insets s = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(s.left, s.top, s.right, s.bottom);
            return WindowInsets.CONSUMED;
        });
        WindowInsetsController k = getWindow().getInsetsController();
        int claras = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        if (k != null) k.setSystemBarsAppearance(claras, claras);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.addJavascriptInterface(ponte, "Nativo");
        web.setWebViewClient(new Local());
        web.loadUrl(CASA + "index.html");
        if (Central.modo(this).equals("guarda")) ServidorService.liga(this);
        if (Central.modo(this).equals("usa")) EnvioJob.agenda(this);
        if (b == null) recebe(getIntent());
    }

    /** A tela só carrega o que veio dentro do app: nada da internet. */
    private final class Local extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            return !r.getUrl().toString().startsWith(CASA);
        }

        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl();
            byte[] b = null;
            String mime = "text/plain", caminho = u.getPath() == null ? "" : u.getPath();
            if ("app.local".equals(u.getHost())) {
                List<String> p = u.getPathSegments();
                if (p.size() == 3 && p.get(0).equals("mini")) {
                    b = ponte.miniatura(p.get(1).equals("aqui") ? "aqui" : "nuvem", p.get(2), "g".equals(u.getQuery()) ? 1200 : 320);
                    mime = "image/jpeg";
                } else if (!caminho.contains("..")) {
                    try (InputStream in = getAssets().open("web" + caminho)) {
                        b = Util.tudo(in, 8 << 20);
                        mime = caminho.endsWith(".html") ? "text/html" : caminho.endsWith(".js") ? "text/javascript" : caminho.endsWith(".css") ? "text/css" : caminho.endsWith(".woff2") ? "font/woff2" : "image/jpeg";
                    } catch (IOException naoExiste) { }
                }
            }
            if (b == null) return new WebResourceResponse("text/plain", "utf-8", 404, "nada", Map.of(), new ByteArrayInputStream(new byte[0]));
            return new WebResourceResponse(mime, "utf-8", 200, "ok", Map.of("Cache-Control", "no-store"), new ByteArrayInputStream(b));
        }

        @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
            recreate();
            return true;
        }
    }

    void responde(int id, boolean certo, String json) {
        maos.post(() -> web.evaluateJavascript("resposta(" + id + "," + certo + "," + json.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + ")", null));
    }

    @Override protected void onResume() {
        super.onResume();
        Central.tela = () -> {
            // várias mudanças seguidas viram uma só
            maos.removeCallbacks(conta);
            maos.postDelayed(conta, 150);
        };
        if (esperandoInstalar && getPackageManager().canRequestPackageInstalls()) {
            esperandoInstalar = false;
            Central.EQUIPE.execute(() -> Atualizador.procura(this, true));
        } else Central.EQUIPE.execute(() -> Atualizador.procura(this, false)); // toda vez que o app abre
        if (Central.modo(this).equals("usa")) {
            Central.EQUIPE.execute(() -> Analisador.roda(getApplicationContext()));
            Central.EQUIPE.execute(() -> Enviador.roda(getApplicationContext()));
        }
        Central.avisa();
    }

    @Override protected void onPause() {
        super.onPause();
        Central.tela = null;
    }

    @Override protected void onDestroy() {
        maos.removeCallbacksAndMessages(null);
        web.destroy();
        super.onDestroy();
    }

    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        web.evaluateJavascript("window.voltar?voltar():false", r -> {
            if (!"true".equals(r)) moveTaskToBack(true);
        });
    }

    // ---------- permissões ----------

    boolean podeAvisar() {
        return getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    void permite(String oque) {
        maos.post(() -> {
            Uri eu = Uri.parse("package:" + getPackageName());
            switch (oque) {
                case "arquivos": abre(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, eu), new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); break;
                case "avisos":
                    if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                    break;
                case "bateria": pedeBateria(eu); break;
                case "instalar":
                    esperandoInstalar = true;
                    abre(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, eu), new Intent(Settings.ACTION_SECURITY_SETTINGS));
                    break;
                default:
            }
        });
    }

    @SuppressLint("BatteryLife") // a nuvem precisa responder com a tela apagada; não vai para a Play Store
    private void pedeBateria(Uri eu) {
        abre(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, eu), new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
    }

    private void abre(Intent i, Intent reserva) {
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            startActivity(reserva);
        }
    }

    @Override public void onRequestPermissionsResult(int k, String[] p, int[] r) {
        super.onRequestPermissionsResult(k, p, r);
        Central.avisa();
    }

    // ---------- QR code e pendrive ----------

    void leQr() {
        maos.post(() -> new IntentIntegrator(this).setDesiredBarcodeFormats(IntentIntegrator.QR_CODE).setPrompt("Aponte para o quadradinho que aparece no outro celular").setBeepEnabled(false).setOrientationLocked(false).initiateScan());
    }

    void escolhePendrive() {
        maos.post(() -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION), PENDRIVE));
    }

    @Override protected void onActivityResult(int k, int r, Intent d) {
        super.onActivityResult(k, r, d);
        if (k == PENDRIVE) {
            if (r == RESULT_OK && d != null && d.getData() != null) ponte.copiaPara(d.getData());
            return;
        }
        IntentResult q = IntentIntegrator.parseActivityResult(k, r, d);
        if (q != null) web.evaluateJavascript("leu(" + (q.getContents() == null ? "null" : JSONObject.quote(q.getContents())) + ")", null);
    }

    // ---------- botão Compartilhar de outros apps ----------

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        recebe(i);
    }

    @SuppressWarnings("deprecation")
    private void recebe(Intent i) {
        List<Uri> l = new ArrayList<>();
        if (Intent.ACTION_SEND.equals(i.getAction())) l.add(i.getParcelableExtra(Intent.EXTRA_STREAM));
        else if (Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) {
            List<Uri> v = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (v != null) l.addAll(v);
        }
        l.removeIf(u -> u == null || !"content".equals(u.getScheme()));
        if (l.isEmpty() || !Central.modo(this).equals("usa") || !Central.temAcesso()) return;
        Central.EQUIPE.execute(() -> {
            File pasta = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Compartilhados com a nuvem");
            pasta.mkdirs();
            List<String> novos = new ArrayList<>();
            try {
                for (Uri u : l) {
                    String nome = "arquivo";
                    try (Cursor q = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                        if (q != null && q.moveToFirst() && q.getString(0) != null) nome = q.getString(0);
                    }
                    nome = Util.nomeSeguro(nome);
                    File f = new File(pasta, nome);
                    for (int n = 2; f.exists(); n++) f = new File(pasta, n + " " + nome);
                    try (InputStream in = getContentResolver().openInputStream(u); FileOutputStream o = new FileOutputStream(f)) {
                        if (in == null) throw new IOException("não abriu");
                        Util.copia(in, o);
                    }
                    f.setLastModified(System.currentTimeMillis() - 60000);
                    novos.add(f.getPath());
                }
                Achados a = Central.achados(this);
                a.procura(Central.raizes(), Central.ajustes(this).getBoolean("audios", false), System.currentTimeMillis());
                List<String> ids = new ArrayList<>();
                for (JSONObject o : a.todos()) if (novos.contains(o.optString("onde"))) ids.add(o.optString("id"));
                a.decide(ids, "enviar", true); // é uma cópia nossa: sai do celular depois de guardada
                EnvioService.envia(this);
                int n = novos.size();
                maos.post(() -> web.evaluateJavascript("window.recebeu&&recebeu(" + n + ")", null));
            } catch (Exception e) {
                Log.w(Central.TAG, "compartilhar", e);
            }
        });
    }
}
