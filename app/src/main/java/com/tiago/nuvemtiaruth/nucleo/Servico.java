package com.tiago.nuvemtiaruth.nucleo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** O que o celular que guarda responde: ao app (porta com certificado) e ao computador (porta com código). */
public final class Servico {
    /** O que depende do Android. */
    public interface Aparelho {
        byte[] miniatura(File f, String tipo) throws IOException;
        byte[] pagina(String nome) throws IOException;
        void mudou(String frase);
        String nome();
    }

    private static final long DEZ_MIN = 10 * 60 * 1000;
    private static final long DUAS_HORAS = 2 * 60 * 60 * 1000;

    private final Nuvem nuvem;
    private final Diario amigos;
    private final Aparelho ap;
    // convite do QR code
    private String segredo;
    private long segredoAte;
    private int errosConvite;
    // computador
    private String codigoPc, sessaoPc;
    private long sessaoAte, codigoAte;
    private int errosPc;

    public Servico(Nuvem nuvem, Diario amigos, Aparelho ap) {
        this.nuvem = nuvem;
        this.amigos = amigos;
        this.ap = ap;
    }

    // ---------- convite ----------

    /** Senha nova a cada QR code: vale 10 minutos e um único uso. */
    public synchronized String novoSegredo() {
        segredo = Util.aleatorio(16);
        segredoAte = System.currentTimeMillis() + DEZ_MIN;
        errosConvite = 0;
        return segredo;
    }

    public synchronized boolean conviteAberto() {
        return segredo != null && System.currentTimeMillis() < segredoAte;
    }

    public synchronized void cancelaConvite() {
        segredo = null;
    }

    private synchronized boolean usaSegredo(String s) {
        if (!conviteAberto()) return false;
        if (Util.igual(segredo, s)) {
            segredo = null;
            return true;
        }
        if (++errosConvite >= 5) segredo = null;
        return false;
    }

    public JSONArray amigos() {
        JSONArray a = new JSONArray();
        for (JSONObject o : amigos.todos()) a.put(o);
        return a;
    }

    public void desconecta(String id) throws IOException {
        amigos.tira(id);
    }

    // ---------- porta do app ----------

    public Http.Resposta app(Http.Pedido p) throws Exception {
        try {
            if (p.metodo.equals("POST") && p.caminho.equals("/parear")) return pareia(p);
            JSONObject quem = amigos.pega(p.digital);
            if (quem == null) return Http.Resposta.erro(403, "Este celular não está conectado. Leia o QR code de novo.");
            return rotas(p, quem);
        } catch (Nuvem.Recusa r) {
            return Http.Resposta.erro(r.codigo, r.getMessage());
        }
    }

    private Http.Resposta pareia(Http.Pedido p) throws IOException, JSONException {
        JSONObject j = p.json();
        if (!usaSegredo(j.optString("segredo"))) return Http.Resposta.erro(403, "Este QR code já foi usado ou venceu. Gere outro no celular que guarda.");
        String nome = Util.nomeSeguro(j.optString("nome"));
        amigos.poe(new JSONObject().put("id", p.digital).put("nome", nome).put("desde", System.currentTimeMillis()));
        ap.mudou(nome + " conectado");
        return Http.Resposta.json(200, new JSONObject().put("nome", ap.nome()));
    }

    private Http.Resposta rotas(Http.Pedido p, JSONObject quem) throws Exception {
        String id = p.q.get("id");
        switch (p.metodo + " " + p.caminho) {
            case "GET /estado":
                return Http.Resposta.json(200, nuvem.estado().put("nome", ap.nome()));
            case "GET /lista":
                return Http.Resposta.json(200, nuvem.lista());
            case "GET /situacao": {
                String sha = p.q.get("sha");
                if (!Util.ehSha(sha)) throw new IllegalArgumentException();
                return Http.Resposta.json(200, nuvem.situacao(sha, Long.parseLong(p.q.getOrDefault("tam", "0"))));
            }
            case "PUT /arquivo": {
                JSONObject d = new JSONObject(new String(Base64.getUrlDecoder().decode(p.cab.getOrDefault("x-dados", "")), StandardCharsets.UTF_8));
                JSONObject o = nuvem.recebe(d, Long.parseLong(p.q.getOrDefault("inicio", "0")), p.tam, p.corpo);
                ap.mudou(o.getString("nome") + " guardado");
                return Http.Resposta.json(200, o);
            }
            case "GET /arquivo":
                return entrega(acha(id), false);
            case "GET /miniatura":
                return miniatura(acha(id));
            case "POST /lixo":
                return Http.Resposta.json(200, nuvem.lixo(id));
            case "POST /restaura":
                return Http.Resposta.json(200, nuvem.restaura(id));
            case "POST /organiza":
                return Http.Resposta.json(200, nuvem.organiza(id, p.q.get("estilo"), p.q.get("assunto")));
            case "POST /sair":
                amigos.tira(quem.getString("id"));
                return Http.Resposta.json(200, new JSONObject());
            default:
                return Http.Resposta.erro(404, "não existe");
        }
    }

    private JSONObject acha(String id) throws Nuvem.Recusa {
        JSONObject o = nuvem.item(id);
        if (o == null || !nuvem.arquivo(o).isFile()) throw new Nuvem.Recusa(404, "Este arquivo não está mais na nuvem.");
        return o;
    }

    private Http.Resposta entrega(JSONObject o, boolean baixar) throws IOException {
        File f = nuvem.arquivo(o);
        Http.Resposta r = Http.Resposta.fluxo(200, "application/octet-stream", new BufferedInputStream(new FileInputStream(f), 1 << 16), f.length());
        r.com("X-Sha", o.optString("sha"));
        return baixar ? r.com("Content-Disposition", "attachment; filename*=UTF-8''" + URLEncoder.encode(o.optString("nome"), "UTF-8").replace("+", "%20")) : r;
    }

    private Http.Resposta miniatura(JSONObject o) throws IOException {
        File m = nuvem.miniatura(o.optString("id"));
        byte[] b;
        if (m.isFile() && m.length() > 0) {
            try (InputStream in = new FileInputStream(m)) {
                b = Util.tudo(in, 4 << 20);
            }
        } else {
            b = ap.miniatura(nuvem.arquivo(o), o.optString("tipo"));
            if (b == null) return Http.Resposta.erro(404, "sem prévia");
            File t = new File(m.getPath() + Util.aleatorio(4));
            try (java.io.FileOutputStream f = new java.io.FileOutputStream(t)) {
                f.write(b);
            }
            if (!t.renameTo(m)) t.delete();
        }
        return Http.Resposta.bytes(200, "image/jpeg", b).com("Cache-Control", "private, max-age=86400");
    }

    // ---------- porta do computador: só leitura ----------

    /** Código de 8 letras e números, sem os que se confundem (0/O, 1/I). Serve para um único acesso. */
    public synchronized String abrePc() {
        String letras = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 8; i++) s.append(letras.charAt(Util.SORTE.nextInt(letras.length())));
        codigoPc = s.toString();
        codigoAte = System.currentTimeMillis() + DEZ_MIN;
        errosPc = 0;
        sessaoPc = null;
        return codigoPc;
    }

    public synchronized void fechaPc() {
        codigoPc = null;
        sessaoPc = null;
    }

    public synchronized boolean pcAberto() {
        long t = System.currentTimeMillis();
        return codigoPc != null && t < codigoAte || sessaoPc != null && t < sessaoAte;
    }

    private synchronized String entraPc(String codigo) {
        if (codigoPc == null || System.currentTimeMillis() > codigoAte) return null;
        String limpo = codigo.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (!Util.igual(codigoPc, limpo)) {
            if (++errosPc >= 5) codigoPc = null;
            return null;
        }
        codigoPc = null;
        sessaoAte = System.currentTimeMillis() + DUAS_HORAS;
        return sessaoPc = Util.aleatorio(32);
    }

    private synchronized boolean sessaoVale(String cookie) {
        if (sessaoPc == null || cookie == null || System.currentTimeMillis() > sessaoAte) return false;
        for (String c : cookie.split(";")) if (c.trim().startsWith("s=") && Util.igual(sessaoPc, c.trim().substring(2))) {
            sessaoAte = System.currentTimeMillis() + DUAS_HORAS;
            return true;
        }
        return false;
    }

    private static final String CSP = "default-src 'none'; img-src 'self'; style-src 'self' 'unsafe-inline'; script-src 'self'; connect-src 'self'; form-action 'none'; frame-ancestors 'none'; base-uri 'none'";

    public Http.Resposta pc(Http.Pedido p) throws Exception {
        try {
            return rotasPc(p).com("Content-Security-Policy", CSP).com("Referrer-Policy", "no-referrer");
        } catch (Nuvem.Recusa r) {
            return Http.Resposta.erro(r.codigo, r.getMessage());
        }
    }

    private Http.Resposta rotasPc(Http.Pedido p) throws Exception {
        String rota = p.metodo + " " + p.caminho;
        switch (rota) {
            case "GET /":
                return Http.Resposta.bytes(200, "text/html; charset=utf-8", ap.pagina("pc.html"));
            case "GET /pc.js":
                return Http.Resposta.bytes(200, "text/javascript; charset=utf-8", ap.pagina("pc.js"));
            case "GET /icone.jpg":
                return Http.Resposta.bytes(200, "image/jpeg", ap.pagina("icone.jpg"));
            case "POST /entrar": {
                String s = entraPc(p.json().optString("codigo"));
                if (s == null) return Http.Resposta.erro(403, "Código errado ou vencido. Gere outro no celular que guarda.");
                ap.mudou("Computador conectado");
                return Http.Resposta.json(200, new JSONObject()).com("Set-Cookie", "s=" + s + "; Secure; HttpOnly; SameSite=Strict; Path=/");
            }
            default:
        }
        if (!sessaoVale(p.cab.get("cookie"))) return Http.Resposta.erro(403, "Digite o código.");
        switch (rota) {
            case "GET /lista": {
                JSONArray a = nuvem.lista(), b = new JSONArray();
                for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optLong("lixo") == 0) b.put(a.getJSONObject(i));
                return Http.Resposta.json(200, b);
            }
            case "GET /miniatura":
                return miniatura(acha(p.q.get("id")));
            case "GET /arquivo":
                return entrega(acha(p.q.get("id")), true);
            case "GET /tudo.zip": {
                String tipo = p.q.get("tipo"), estilo = p.q.get("estilo"), mes = p.q.get("mes");
                return Http.Resposta.escreve("application/zip", o -> {
                    try (ZipOutputStream z = new ZipOutputStream(o, StandardCharsets.UTF_8)) {
                        z.setLevel(Deflater.NO_COMPRESSION);
                        JSONArray a = nuvem.lista();
                        for (int i = 0; i < a.length(); i++) {
                            JSONObject x = a.optJSONObject(i);
                            if (x.optLong("lixo") > 0 || tipo != null && !tipo.equals(x.optString("tipo")) || estilo != null && !estilo.equals(x.optString("estilo")) || mes != null && !mes.equals(x.optString("mes"))) continue;
                            ZipEntry e = new ZipEntry(x.optString("onde"));
                            e.setTime(x.optLong("ms"));
                            z.putNextEntry(e);
                            try (InputStream in = nuvem.abre(x)) {
                                Util.copia(in, z);
                            }
                            z.closeEntry();
                        }
                    }
                }).com("Content-Disposition", "attachment; filename=\"nuvem-da-tia-ruth.zip\"");
            }
            default:
                return Http.Resposta.erro(404, "não existe");
        }
    }
}
