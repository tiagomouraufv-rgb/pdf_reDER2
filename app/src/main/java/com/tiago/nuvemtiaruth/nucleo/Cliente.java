package com.tiago.nuvemtiaruth.nucleo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Proxy;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLSocketFactory;

/** O lado do celular da tia: fala só com o servidor do QR code. */
public final class Cliente {
    public interface Andamento {
        /** Devolve false para parar. */
        boolean foi(long feito, long total);
    }

    /** O servidor respondeu, mas recusou. */
    public static final class Recusado extends IOException {
        public final int codigo;

        Recusado(int codigo, String m) {
            super(m);
            this.codigo = codigo;
        }
    }

    public static final class Parado extends IOException { }

    private final String base, digital;
    private final SSLSocketFactory tls;

    public Cliente(String ip, int porta, String digital, KeyManager[] chaves) throws GeneralSecurityException {
        this.base = "https://" + ip + ":" + porta;
        this.digital = digital;
        tls = Tls.cliente(chaves, digital).getSocketFactory();
    }

    private HttpsURLConnection abre(String metodo, String caminho) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection) new URL(base + caminho).openConnection(Proxy.NO_PROXY);
        c.setSSLSocketFactory(tls);
        // o nome é um IP que muda; quem prova a identidade é a impressão digital, conferida de novo aqui
        c.setHostnameVerifier((h, s) -> {
            try {
                return Util.igual(digital, Tls.digitalDoOutro(s));
            } catch (IOException e) {
                return false;
            }
        });
        c.setConnectTimeout(6000);
        c.setReadTimeout(120000);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setRequestMethod(metodo);
        return c;
    }

    private static InputStream resposta(HttpsURLConnection c) throws IOException {
        int k = c.getResponseCode();
        if (k == 200) return c.getInputStream();
        String m = "O celular que guarda recusou (" + k + ").";
        try (InputStream e = c.getErrorStream()) {
            if (e != null) m = new JSONObject(new String(Util.tudo(e, 1 << 16), StandardCharsets.UTF_8)).optString("erro", m);
        } catch (JSONException ignorado) { }
        throw new Recusado(k, m);
    }

    private static String texto(HttpsURLConnection c) throws IOException {
        try (InputStream in = resposta(c)) {
            return new String(Util.tudo(in, 64 << 20), StandardCharsets.UTF_8);
        }
    }

    private JSONObject objeto(String metodo, String caminho, String corpo) throws IOException {
        HttpsURLConnection c = abre(metodo, caminho);
        if (metodo.equals("POST")) {
            byte[] b = corpo.getBytes(StandardCharsets.UTF_8);
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(b.length);
            try (OutputStream o = c.getOutputStream()) {
                o.write(b);
            }
        }
        try {
            return new JSONObject(texto(c));
        } catch (JSONException e) {
            throw new IOException("resposta estranha", e);
        }
    }

    public JSONObject pareia(String segredo, String nome) throws IOException, JSONException {
        return objeto("POST", "/parear", new JSONObject().put("segredo", segredo).put("nome", nome).toString());
    }

    public JSONObject estado() throws IOException {
        return objeto("GET", "/estado", null);
    }

    public JSONArray lista() throws IOException {
        try {
            return new JSONArray(texto(abre("GET", "/lista")));
        } catch (JSONException e) {
            throw new IOException("resposta estranha", e);
        }
    }

    public JSONObject acao(String qual, String id, String... extras) throws IOException {
        StringBuilder q = new StringBuilder("/" + qual + "?id=" + cod(id));
        for (int i = 0; i + 1 < extras.length; i += 2) if (extras[i + 1] != null) q.append('&').append(extras[i]).append('=').append(cod(extras[i + 1]));
        return objeto("POST", q.toString(), "");
    }

    public JSONObject situacao(String sha, long tam) throws IOException {
        return objeto("GET", "/situacao?sha=" + sha + "&tam=" + tam, null);
    }

    private static String cod(String s) throws IOException {
        return URLEncoder.encode(s, "UTF-8");
    }

    public byte[] miniatura(String id) throws IOException {
        try (InputStream in = resposta(abre("GET", "/miniatura?id=" + cod(id)))) {
            return Util.tudo(in, 8 << 20);
        }
    }

    /** Traz um arquivo e confere o SHA-256 do que chegou. */
    public void baixa(String id, String sha, OutputStream para, Andamento a) throws IOException {
        HttpsURLConnection c = abre("GET", "/arquivo?id=" + cod(id));
        try (InputStream in = resposta(c)) {
            long total = c.getContentLengthLong(), feito = 0;
            java.security.MessageDigest d = Util.sha();
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) {
                d.update(b, 0, n);
                para.write(b, 0, n);
                feito += n;
                if (a != null && !a.foi(feito, total)) {
                    c.disconnect();
                    throw new Parado();
                }
            }
            if (!Util.igual(sha, Util.hex(d.digest()))) throw new IOException("A cópia não ficou igual.");
        }
    }

    /** Manda um arquivo, continuando de onde parou. Só volta sem erro se o outro lado conferiu a cópia. */
    public JSONObject envia(File f, JSONObject dados, Andamento a) throws IOException, JSONException {
        String sha = dados.getString("sha");
        long tam = dados.getLong("tam");
        JSONObject s = situacao(sha, tam);
        if (s.has("pronto")) return new JSONObject().put("id", s.getString("pronto")).put("sha", sha);
        long inicio = s.getLong("tem");
        if (inicio > tam) inicio = 0;
        HttpsURLConnection c = abre("PUT", "/arquivo?inicio=" + inicio);
        c.setReadTimeout(15 * 60 * 1000); // conferir um vídeo grande no cartão demora
        c.setRequestProperty("X-Dados", Base64.getUrlEncoder().withoutPadding().encodeToString(dados.toString().getBytes(StandardCharsets.UTF_8)));
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(tam - inicio);
        try (FileInputStream in = new FileInputStream(f)) {
            in.getChannel().position(inicio);
            OutputStream o = c.getOutputStream();
            byte[] b = new byte[1 << 16];
            long feito = inicio;
            while (feito < tam) {
                int n = in.read(b, 0, (int) Math.min(b.length, tam - feito));
                if (n < 0) throw new IOException("O arquivo mudou durante o envio.");
                o.write(b, 0, n);
                feito += n;
                if (a != null && !a.foi(feito, tam)) {
                    c.disconnect();
                    throw new Parado();
                }
            }
            o.close();
        }
        JSONObject r = new JSONObject(texto(c));
        if (!Util.igual(sha, r.optString("sha"))) throw new IOException("A cópia não ficou igual.");
        return r;
    }
}
