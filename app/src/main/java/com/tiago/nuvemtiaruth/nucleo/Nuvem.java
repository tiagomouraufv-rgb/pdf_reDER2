package com.tiago.nuvemtiaruth.nucleo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

/**
 * Os arquivos guardados, em pastas comuns: Tipo / Estilo / Mês / nome.
 * O cartão pode ser lido em qualquer computador, mesmo sem o app.
 */
public final class Nuvem {
    public static final long RESERVA = 300L << 20;
    public static final long DIAS30 = 30L * 24 * 3600 * 1000;

    public final File raiz;
    private final File interno, parciais, lixeira;
    private final Diario indice;
    private final Set<String> chegando = new HashSet<>();

    /** Falha com uma frase que a tela pode mostrar. */
    public static final class Recusa extends IOException {
        public final int codigo;

        public Recusa(int codigo, String msg) {
            super(msg);
            this.codigo = codigo;
        }
    }

    public Nuvem(File raiz) throws IOException {
        this.raiz = raiz;
        interno = new File(raiz, ".nuvem");
        parciais = new File(interno, "chegando");
        lixeira = new File(interno, "lixeira");
        parciais.mkdirs();
        lixeira.mkdirs();
        if (!parciais.isDirectory() || !lixeira.isDirectory()) throw new IOException("Não consegui gravar no cartão de memória.");
        indice = new Diario(new File(interno, "indice.jsonl"));
    }

    /** O cartão continua no lugar? Sem isso, nada é gravado (nunca cai em silêncio na memória interna). */
    public boolean presente() {
        return parciais.isDirectory() && parciais.canWrite();
    }

    private void exigePresente() throws Recusa {
        if (!presente()) throw new Recusa(503, "O cartão de memória não está no celular que guarda.");
    }

    // ---------- chegada ----------

    private File parcial(String sha) {
        return new File(parciais, sha + ".parte");
    }

    public JSONObject porSha(String sha) {
        for (JSONObject o : indice.todos())
            if (sha.equals(o.optString("sha")) && o.optLong("lixo") == 0 && arquivo(o).isFile()) return o;
        return null;
    }

    private void exigeEspaco(long falta) throws Recusa {
        if (raiz.getUsableSpace() - falta < RESERVA) throw new Recusa(507, "O cartão de memória está cheio.");
    }

    /** Onde o envio parou: quantos bytes já estão aqui, ou o arquivo pronto. */
    public JSONObject situacao(String sha, long tam) throws IOException, JSONException {
        exigePresente();
        JSONObject p = porSha(sha);
        if (p != null) return new JSONObject().put("pronto", p.getString("id"));
        long tem = parcial(sha).length();
        exigeEspaco(tam - tem);
        return new JSONObject().put("tem", tem);
    }

    /**
     * Recebe (ou continua) um arquivo. Só entra na nuvem depois que o SHA-256 do que foi lido
     * DE VOLTA do cartão bate com o do celular de origem.
     */
    public JSONObject recebe(JSONObject dados, long inicio, long tamCorpo, InputStream corpo) throws IOException, JSONException {
        exigePresente();
        String sha = dados.getString("sha");
        long tam = dados.getLong("tam");
        if (!Util.ehSha(sha) || tam < 0) throw new Recusa(400, "pedido malformado");
        synchronized (chegando) {
            if (!chegando.add(sha)) throw new Recusa(409, "Este arquivo já está chegando.");
        }
        try {
            JSONObject ja = porSha(sha);
            if (ja != null) return ja;
            File p = parcial(sha);
            long tem = p.length();
            if (inicio != tem || inicio + tamCorpo != tam) throw new Recusa(416, "continuar do byte " + tem);
            exigeEspaco(tam - tem);
            try (FileOutputStream f = new FileOutputStream(p, true)) {
                Util.copia(corpo, f);
                f.getFD().sync();
            }
            if (p.length() != tam || !sha.equals(Util.sha(p))) {
                p.delete();
                throw new Recusa(422, "A cópia não ficou igual. Vou tentar de novo.");
            }
            return guarda(p, dados, sha, tam);
        } finally {
            synchronized (chegando) {
                chegando.remove(sha);
            }
        }
    }

    private synchronized JSONObject guarda(File p, JSONObject d, String sha, long tam) throws IOException, JSONException {
        String nome = Util.nomeSeguro(d.optString("nome"));
        String tipo = Util.tipo(nome);
        long ms = d.optLong("ms", System.currentTimeMillis());
        String mes = Util.mes(nome, ms);
        String estilo = estilo(tipo, d.optString("estilo"));
        File destino = livre(pasta(tipo, estilo, mes), nome);
        if (!p.renameTo(destino)) throw new IOException("Não consegui gravar no cartão de memória.");
        destino.setLastModified(ms);
        JSONObject o = new JSONObject().put("id", Util.aleatorio(8)).put("nome", nome).put("tipo", tipo).put("estilo", estilo)
                .put("mes", mes).put("ms", ms).put("tam", tam).put("sha", sha).put("onde", relativo(destino))
                .put("origem", corta(d.optString("origem"), 60)).put("assunto", corta(d.optString("assunto"), 40)).put("chegou", System.currentTimeMillis());
        JSONObject previa = d.optJSONObject("previa");
        if (previa != null) o.put("previa", new JSONObject().put("titulo", corta(previa.optString("titulo"), 200))
                .put("info", corta(previa.optString("info"), 60)).put("texto", corta(previa.optString("texto"), 700)));
        indice.poe(o);
        return o;
    }

    private static String corta(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n);
    }

    private static String estilo(String tipo, String e) {
        if (tipo.equals("Vídeos")) return e.equals("Longos") ? e : "Curtos";
        if (!tipo.equals("Fotos")) return "";
        return Util.ESTILOS.indexOf(e) >= 0 && Util.ESTILOS.indexOf(e) <= Util.ESTILOS.indexOf("Outras fotos") ? e : "Outras fotos";
    }

    private File pasta(String tipo, String estilo, String mes) throws IOException {
        File d = new File(raiz, tipo);
        if (!estilo.isEmpty()) d = new File(d, estilo);
        d = new File(d, Util.pastaMes(mes));
        d.mkdirs();
        if (!d.isDirectory()) throw new IOException("Não consegui criar a pasta no cartão de memória.");
        return d;
    }

    private static File livre(File pasta, String nome) {
        File f = new File(pasta, nome);
        String ext = nome.lastIndexOf('.') > 0 ? nome.substring(nome.lastIndexOf('.')) : "";
        String base = nome.substring(0, nome.length() - ext.length());
        for (int i = 2; f.exists(); i++) f = new File(pasta, base + " (" + i + ")" + ext);
        return f;
    }

    private String relativo(File f) {
        return f.getPath().substring(raiz.getPath().length() + 1);
    }

    // ---------- consulta ----------

    public JSONObject item(String id) {
        return id == null ? null : indice.pega(id);
    }

    public File arquivo(JSONObject o) {
        return o.optLong("lixo") > 0 ? new File(lixeira, o.optString("id")) : new File(raiz, o.optString("onde"));
    }

    public JSONArray lista() {
        JSONArray a = new JSONArray();
        for (JSONObject o : indice.todos()) if (arquivo(o).isFile()) a.put(o);
        return a;
    }

    public File miniatura(String id) {
        File d = new File(interno, "miniaturas");
        d.mkdirs();
        return new File(d, id + ".jpg");
    }

    public JSONObject estado() throws JSONException {
        boolean ok = presente();
        int n = 0;
        if (ok) for (JSONObject o : indice.todos()) if (o.optLong("lixo") == 0) n++;
        return new JSONObject().put("cartao", ok).put("livre", ok ? raiz.getUsableSpace() : 0).put("total", ok ? raiz.getTotalSpace() : 0).put("n", n);
    }

    // ---------- organização ----------

    public synchronized JSONObject lixo(String id) throws IOException, JSONException {
        exigePresente();
        JSONObject o = acha(id);
        if (o.optLong("lixo") > 0) return o;
        File de = arquivo(o);
        JSONObject n = copia(o).put("lixo", System.currentTimeMillis());
        if (!de.renameTo(arquivo(n))) throw new IOException("Não consegui mover para a lixeira.");
        indice.poe(n);
        return n;
    }

    public synchronized JSONObject restaura(String id) throws IOException, JSONException {
        exigePresente();
        JSONObject o = acha(id);
        if (o.optLong("lixo") == 0) return o;
        return coloca(o, copia(o));
    }

    /** Ela corrigiu o estilo ou o assunto: o arquivo muda de pasta junto. */
    public synchronized JSONObject organiza(String id, String estilo, String assunto) throws IOException, JSONException {
        exigePresente();
        JSONObject o = acha(id);
        if (o.optLong("lixo") > 0) throw new Recusa(409, "O arquivo está na lixeira.");
        JSONObject n = copia(o);
        if (assunto != null) n.put("assunto", corta(assunto, 40));
        if (estilo == null || estilo(o.getString("tipo"), estilo).equals(o.optString("estilo"))) {
            indice.poe(n);
            return n;
        }
        return coloca(o, n.put("estilo", estilo(o.getString("tipo"), estilo)));
    }

    private JSONObject coloca(JSONObject de, JSONObject n) throws IOException, JSONException {
        File destino = livre(pasta(n.getString("tipo"), n.optString("estilo"), n.getString("mes")), n.getString("nome"));
        if (!arquivo(de).renameTo(destino)) throw new IOException("Não consegui mover o arquivo.");
        n.remove("lixo");
        n.put("onde", relativo(destino));
        indice.poe(n);
        return n;
    }

    private JSONObject acha(String id) throws Recusa {
        JSONObject o = item(id);
        if (o == null || !arquivo(o).isFile()) throw new Recusa(404, "Este arquivo não está mais na nuvem.");
        return o;
    }

    private static JSONObject copia(JSONObject o) throws JSONException {
        return new JSONObject(o.toString());
    }

    /** Lixeira com mais de 30 dias e pedaços de envios abandonados há mais de 30 dias. */
    public synchronized void faxina(long agora) throws IOException {
        if (!presente()) return;
        for (JSONObject o : indice.todos()) {
            if (o.optLong("lixo") > 0 && agora - o.optLong("lixo") > DIAS30) {
                File f = arquivo(o);
                if (!f.exists() || f.delete()) {
                    miniatura(o.optString("id")).delete();
                    indice.tira(o.optString("id"));
                }
            }
        }
        File[] l = parciais.listFiles();
        if (l != null) for (File f : l) if (agora - f.lastModified() > DIAS30) f.delete();
    }

    public InputStream abre(JSONObject o) throws IOException {
        return new FileInputStream(arquivo(o));
    }
}
