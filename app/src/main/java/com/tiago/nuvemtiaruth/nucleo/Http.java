package com.tiago.nuvemtiaruth.nucleo;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;

/** Servidor HTTP pequeno, que só existe dentro do TLS 1.3. Serve o app e, em outra porta, a página do computador. */
public final class Http {
    public static final class Pedido {
        public String metodo, caminho;
        public final Map<String, String> q = new HashMap<>(), cab = new HashMap<>();
        public InputStream corpo;
        public long tam;
        /** Impressão digital do certificado de quem pediu; null na porta do computador. */
        public String digital;
        public String ip;

        public JSONObject json() throws IOException {
            try {
                return new JSONObject(new String(Util.tudo(corpo, 1 << 20), StandardCharsets.UTF_8));
            } catch (org.json.JSONException e) {
                throw new IOException("pedido malformado");
            }
        }
    }

    public interface Escritor {
        void escreve(OutputStream o) throws IOException;
    }

    public static final class Resposta {
        int codigo = 200;
        long tam;
        InputStream corpo;
        Escritor escritor;
        final Map<String, String> cab = new LinkedHashMap<>();

        public static Resposta json(int codigo, Object j) {
            return bytes(codigo, "application/json; charset=utf-8", j.toString().getBytes(StandardCharsets.UTF_8));
        }

        public static Resposta erro(int codigo, String msg) {
            return json(codigo, new JSONObject(java.util.Collections.singletonMap("erro", msg)));
        }

        public static Resposta bytes(int codigo, String mime, byte[] b) {
            return fluxo(codigo, mime, new ByteArrayInputStream(b), b.length);
        }

        public static Resposta fluxo(int codigo, String mime, InputStream in, long tam) {
            Resposta r = new Resposta();
            r.codigo = codigo;
            r.corpo = in;
            r.tam = tam;
            r.cab.put("Content-Type", mime);
            return r;
        }

        /** Tamanho desconhecido (o .zip feito na hora): o fim é o fechamento da conexão. */
        public static Resposta escreve(String mime, Escritor e) {
            Resposta r = new Resposta();
            r.escritor = e;
            r.cab.put("Content-Type", mime);
            return r;
        }

        public Resposta com(String nome, String valor) {
            cab.put(nome, valor.replaceAll("[\\r\\n]", " "));
            return this;
        }
    }

    public interface Tratador {
        Resposta trata(Pedido p) throws Exception;
    }

    private final SSLServerSocket porta;
    private final Tratador tratador;
    private final boolean exigeCertificado;
    private final Set<SSLSocket> abertos = ConcurrentHashMap.newKeySet();
    private final ThreadPoolExecutor equipe = new ThreadPoolExecutor(0, 24, 20, TimeUnit.SECONDS, new SynchronousQueue<>());
    private volatile boolean vivo = true;

    public Http(SSLContext tls, int numero, boolean exigeCertificado, Tratador t) throws IOException {
        this.tratador = t;
        this.exigeCertificado = exigeCertificado;
        porta = (SSLServerSocket) tls.getServerSocketFactory().createServerSocket();
        porta.setReuseAddress(true);
        porta.setEnabledProtocols(Tls.VERSOES);
        porta.setNeedClientAuth(exigeCertificado);
        porta.bind(new InetSocketAddress(numero), 32);
        Thread a = new Thread(this::aceita, "http-" + numero);
        a.setDaemon(true);
        a.start();
    }

    public int numero() {
        return porta.getLocalPort();
    }

    public void fecha() {
        vivo = false;
        try {
            porta.close();
        } catch (IOException ignorado) { }
        for (SSLSocket s : abertos) fecha(s);
        equipe.shutdownNow();
    }

    private static void fecha(SSLSocket s) {
        try {
            s.close();
        } catch (IOException ignorado) { }
    }

    private void aceita() {
        while (vivo) {
            SSLSocket s;
            try {
                s = (SSLSocket) porta.accept();
            } catch (IOException e) {
                if (!vivo || porta.isClosed()) return;
                try {
                    Thread.sleep(200);
                } catch (InterruptedException i) {
                    return;
                }
                continue;
            }
            abertos.add(s);
            try {
                equipe.execute(() -> atende(s));
            } catch (RejectedExecutionException cheio) {
                abertos.remove(s);
                fecha(s);
            }
        }
    }

    private void atende(SSLSocket s) {
        try {
            s.setSoTimeout(30000);
            s.setTcpNoDelay(true);
            Tls.soSeguro(s);
            if (exigeCertificado) s.setNeedClientAuth(true);
            s.startHandshake();
            String digital = exigeCertificado ? Tls.digitalDoOutro(s.getSession()) : null;
            BufferedInputStream in = new BufferedInputStream(s.getInputStream(), 1 << 16);
            BufferedOutputStream out = new BufferedOutputStream(s.getOutputStream(), 1 << 16);
            while (vivo) {
                Pedido p = le(in);
                if (p == null) return;
                p.digital = digital;
                p.ip = s.getInetAddress().getHostAddress();
                Corpo corpo = new Corpo(in, p.tam);
                p.corpo = corpo;
                Resposta r;
                try {
                    r = tratador.trata(p);
                } catch (IllegalArgumentException | org.json.JSONException e) {
                    r = Resposta.erro(400, "pedido malformado");
                } catch (Exception e) {
                    if (corpo.quebrou) return;
                    r = Resposta.erro(500, String.valueOf(e.getMessage()));
                }
                boolean segue = corpo.resta == 0 && r.escritor == null && !"close".equalsIgnoreCase(p.cab.get("connection"));
                manda(out, r, segue, "HEAD".equals(p.metodo));
                if (!segue) return;
            }
        } catch (Exception ignorado) {
            // conexão caiu ou o outro lado não provou quem é: nada a responder
        } finally {
            abertos.remove(s);
            fecha(s);
        }
    }

    private static Pedido le(InputStream in) throws IOException {
        String linha = linha(in);
        if (linha == null || linha.isEmpty()) return null;
        String[] a = linha.split(" ");
        if (a.length != 3 || !a[2].startsWith("HTTP/1.")) throw new IOException("não é HTTP");
        Pedido p = new Pedido();
        p.metodo = a[0];
        int i = a[1].indexOf('?');
        p.caminho = i < 0 ? a[1] : a[1].substring(0, i);
        if (i >= 0) for (String par : a[1].substring(i + 1).split("&")) {
            int k = par.indexOf('=');
            if (k > 0) p.q.put(decod(par.substring(0, k)), decod(par.substring(k + 1)));
        }
        for (int n = 0; ; n++) {
            linha = linha(in);
            if (linha == null || n > 60) throw new IOException("cabeçalho incompleto");
            if (linha.isEmpty()) break;
            int k = linha.indexOf(':');
            if (k > 0) p.cab.put(linha.substring(0, k).trim().toLowerCase(Locale.ROOT), linha.substring(k + 1).trim());
        }
        if (p.cab.containsKey("transfer-encoding")) throw new IOException("sem suporte");
        String t = p.cab.get("content-length");
        p.tam = t == null ? 0 : Long.parseLong(t);
        if (p.tam < 0) throw new IOException("tamanho inválido");
        return p;
    }

    private static String decod(String s) throws IOException {
        return URLDecoder.decode(s, "UTF-8");
    }

    private static String linha(InputStream in) throws IOException {
        StringBuilder s = new StringBuilder();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c < 0) return s.length() == 0 ? null : s.toString();
            if (c != '\r') s.append((char) c);
            if (s.length() > 24000) throw new IOException("linha grande demais");
        }
        return s.toString();
    }

    private static void manda(OutputStream out, Resposta r, boolean segue, boolean soCabecalho) throws IOException {
        StringBuilder h = new StringBuilder("HTTP/1.1 " + r.codigo + " x\r\n");
        for (Map.Entry<String, String> e : r.cab.entrySet()) h.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
        if (r.escritor == null) h.append("Content-Length: ").append(r.tam).append("\r\n");
        h.append("X-Content-Type-Options: nosniff\r\nConnection: ").append(segue ? "keep-alive" : "close").append("\r\n\r\n");
        out.write(h.toString().getBytes(StandardCharsets.UTF_8));
        try (InputStream c = r.corpo) {
            if (!soCabecalho) {
                if (r.escritor != null) r.escritor.escreve(out);
                else {
                    byte[] b = new byte[1 << 16];
                    long falta = r.tam;
                    while (falta > 0) {
                        int n = c.read(b, 0, (int) Math.min(b.length, falta));
                        if (n < 0) throw new IOException("arquivo encolheu");
                        out.write(b, 0, n);
                        falta -= n;
                    }
                }
            }
        }
        out.flush();
    }

    /** O corpo do pedido, que nunca passa do tamanho anunciado e avisa se a conexão cair no meio. */
    private static final class Corpo extends InputStream {
        private final InputStream in;
        long resta;
        boolean quebrou;

        Corpo(InputStream in, long tam) {
            this.in = in;
            resta = tam;
        }

        @Override public int read() throws IOException {
            byte[] b = new byte[1];
            return read(b, 0, 1) < 0 ? -1 : b[0] & 255;
        }

        @Override public int read(byte[] b, int i, int n) throws IOException {
            if (resta <= 0) return -1;
            int l;
            try {
                l = in.read(b, i, (int) Math.min(n, resta));
            } catch (IOException e) {
                quebrou = true;
                throw e;
            }
            if (l < 0) {
                quebrou = true;
                throw new IOException("conexão interrompida");
            }
            resta -= l;
            return l;
        }
    }
}
