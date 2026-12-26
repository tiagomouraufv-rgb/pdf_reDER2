package com.tiago.nuvemtiaruth.nucleo;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * O que chegou no celular da tia e o que ela decidiu sobre cada arquivo.
 * Decisão "d": vazio = ainda não viu; "deixar"; "enviar" = na fila; "guardado" = já na nuvem e ainda no celular.
 */
public final class Achados {
    public static final long VIDEO_LONGO = 3 * 60;
    /** Os grupos, na ordem em que aparecem: primeiro o que costuma ser descartado. */
    public static final String[] GRUPOS = {"Repetidas", "Mensagens", "Propaganda", "Vídeos longos", "Vídeos curtos", "Documentos e recibos", "PDF", "Word", "PowerPoint", "Excel", "Fotos de câmera", "Pessoas", "Outras fotos", "Áudios", "Outros", "Separando"};

    /** Sobe quando as regras de separação mudam: o que ela ainda não decidiu é olhado de novo. */
    public static final int REGRA = 3;

    public static boolean faltaOlhar(JSONObject o) {
        if (!o.optBoolean("visto")) return true;
        if (o.optInt("regra", 1) >= REGRA || !o.optString("d").isEmpty()) return false;
        if (o.optString("origem").equals("Câmera")) return true;
        // da regra 1 para a 2 só mudou o que era "Pessoas" ou "Outras fotos"
        return o.optInt("regra", 1) < 2 && (o.optString("estilo").equals("Pessoas") || o.optString("estilo").equals("Outras fotos"));
    }

    /** De onde veio, pelo caminho: o Telegram também guarda dentro de Pictures e de Download. */
    public static String origem(File f, String daPasta) {
        if (f.getPath().contains("/Screenshots/")) return "Print da tela";
        if (f.getPath().contains("/WhatsApp") && f.getPath().contains("/Sent/")) return "WhatsApp, enviada";
        return f.getPath().contains("/Telegram/") ? "Telegram" : daPasta;
    }

    public static final class Raiz {
        final File pasta;
        final String origem;

        public Raiz(File pasta, String origem) {
            this.pasta = pasta;
            this.origem = origem;
        }
    }

    private final Diario diario;
    private volatile Map<String, String> repetidas = Collections.emptyMap();

    public Achados(Diario diario) {
        this.diario = diario;
    }

    // ---------- procurar ----------

    /** Atualiza a lista com o que está nas pastas agora. Não lê o conteúdo, só nome, tamanho e data. */
    public void procura(List<Raiz> raizes, boolean audios, long agora) throws IOException, JSONException {
        Map<String, JSONObject> velhos = new HashMap<>();
        for (JSONObject o : diario.todos()) velhos.put(o.getString("id"), o);
        Set<String> vistos = new HashSet<>();
        List<JSONObject> novos = new ArrayList<>();
        for (Raiz r : raizes) anda(r.pasta, r.origem, audios, agora, 0, velhos, vistos, novos);
        List<String> sumiram = new ArrayList<>();
        // só esquece um arquivo quando a pasta-mãe responde: assim um cartão retirado não apaga as decisões
        for (Map.Entry<String, JSONObject> e : velhos.entrySet())
            if (!vistos.contains(e.getKey()) && !arquivo(e.getValue()).exists() && raizVive(raizes, e.getValue())) sumiram.add(e.getKey());
        diario.poe(novos);
        diario.tira(sumiram);
    }

    private static boolean raizVive(List<Raiz> raizes, JSONObject o) {
        for (Raiz r : raizes) if (o.optString("onde").startsWith(r.pasta.getPath() + "/")) return r.pasta.isDirectory();
        return true;
    }

    private void anda(File d, String origem, boolean audios, long agora, int fundo, Map<String, JSONObject> velhos, Set<String> vistos, List<JSONObject> novos) throws JSONException {
        File[] l = d.listFiles();
        if (l == null || fundo > 8) return;
        for (File f : l) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                // das enviadas, só as fotos: as tiradas dentro do WhatsApp ficam apenas ali
                if (n.equals("Sent") && !d.getName().endsWith("Images") || n.equals("Private") || n.contains("Stickers") || n.contains("Profile Photos") || n.contains("Wallpaper") || n.equals("Nuvem da Tia Ruth")) continue;
                if (!audios && (n.contains("Voice Notes") || n.contains("Audio"))) continue;
                anda(f, origem, audios, agora, fundo + 1, velhos, vistos, novos);
                continue;
            }
            String ext = Util.extensao(n);
            if (ext.equals("crdownload") || ext.equals("part") || ext.equals("tmp") || ext.equals("apk") || ext.equals("crypt14") || ext.equals("crypt15") || ext.equals("nomedia")) continue;
            String tipo = Util.tipo(n);
            if (tipo.equals("Áudios") && !audios) continue;
            long tam = f.length(), mod = f.lastModified();
            String id = id(f);
            vistos.add(id);
            if (tam == 0 || agora - mod >= 0 && agora - mod < 30000) continue; // ainda pode estar chegando
            JSONObject v = velhos.get(id);
            if (v != null && v.optLong("tam") == tam && v.optLong("mod") == mod) continue;
            novos.add(new JSONObject().put("id", id).put("onde", f.getPath()).put("nome", n).put("tam", tam).put("mod", mod)
                    .put("tipo", tipo).put("mes", Util.mes(n, mod)).put("origem", origem(f, origem)).put("estilo", "").put("assunto", "").put("d", ""));
        }
    }

    static String id(File f) {
        return Util.hex(Util.sha().digest(f.getPath().getBytes(java.nio.charset.StandardCharsets.UTF_8))).substring(0, 20);
    }

    public static File arquivo(JSONObject o) {
        return new File(o.optString("onde"));
    }

    /** Continua sendo o mesmo arquivo que foi visto? Confere antes de enviar e, de novo, antes de apagar. */
    public static boolean intacto(JSONObject o) {
        File f = arquivo(o);
        return f.isFile() && f.length() == o.optLong("tam") && f.lastModified() == o.optLong("mod");
    }

    // ---------- iguais ----------

    /** Acha cópias exatas: só calcula o SHA-256 de quem tem o mesmo tamanho de outro. */
    public void comparaIguais(Collection<JSONObject> naNuvem) throws IOException, JSONException {
        Map<Long, List<JSONObject>> porTamanho = new HashMap<>();
        for (JSONObject o : diario.todos()) porTamanho.computeIfAbsent(o.optLong("tam"), k -> new ArrayList<>()).add(o);
        Map<Long, Set<String>> nuvem = new HashMap<>();
        for (JSONObject o : naNuvem) if (o.optLong("lixo") == 0) nuvem.computeIfAbsent(o.optLong("tam"), k -> new HashSet<>()).add(o.optString("sha"));
        Map<String, String> r = new HashMap<>();
        for (Map.Entry<Long, List<JSONObject>> e : porTamanho.entrySet()) {
            Set<String> la = nuvem.getOrDefault(e.getKey(), Collections.emptySet());
            if (e.getValue().size() < 2 && la.isEmpty()) continue;
            Map<String, JSONObject> primeiro = new HashMap<>();
            List<JSONObject> l = new ArrayList<>(e.getValue());
            l.sort((a, b) -> Long.compare(a.optLong("mod"), b.optLong("mod")));
            for (JSONObject o : l) {
                if (!intacto(o)) continue;
                String sha = o.optString("sha");
                if (sha.isEmpty()) {
                    try {
                        sha = Util.sha(arquivo(o));
                    } catch (IOException sumiu) {
                        continue;
                    }
                    muda(o.getString("id"), "sha", sha);
                }
                if (la.contains(sha)) r.put(o.getString("id"), "Já está na nuvem");
                else if (primeiro.containsKey(sha)) r.put(o.getString("id"), "Igual a " + primeiro.get(sha).optString("nome"));
                else primeiro.put(sha, o);
            }
        }
        repetidas = r;
    }

    // ---------- consultar ----------

    public JSONObject pega(String id) {
        return diario.pega(id);
    }

    public JSONObject[] todos() {
        return diario.todos();
    }

    public String grupo(JSONObject o) {
        if (repetidas.containsKey(o.optString("id")) && !o.optString("d").equals("guardado")) return "Repetidas";
        String t = o.optString("tipo");
        if (t.equals("Vídeos")) return o.optString("estilo").equals("Longos") ? "Vídeos longos" : "Vídeos curtos";
        if (!t.equals("Fotos")) return t;
        if (!o.optBoolean("visto")) return "Separando";
        return o.optString("estilo").isEmpty() ? "Outras fotos" : o.optString("estilo");
    }

    public String motivo(String id) {
        return repetidas.get(id);
    }

    /** Só os novos, ou também o que ela já verificou e continua no celular. */
    public Map<String, List<JSONObject>> grupos(boolean tudo) {
        Map<String, List<JSONObject>> m = new LinkedHashMap<>();
        for (String g : GRUPOS) m.put(g, new ArrayList<>());
        for (JSONObject o : diario.todos()) {
            String d = o.optString("d");
            if (d.isEmpty() || tudo && !d.equals("enviar")) m.get(grupo(o)).add(o);
        }
        for (List<JSONObject> l : m.values()) l.sort((a, b) -> Long.compare(b.optLong("mod"), a.optLong("mod")));
        m.values().removeIf(List::isEmpty);
        return m;
    }

    public int novos() {
        int n = 0;
        for (JSONObject o : diario.todos()) if (o.optString("d").isEmpty()) n++;
        return n;
    }

    public List<JSONObject> fila() {
        List<JSONObject> l = new ArrayList<>();
        for (JSONObject o : diario.todos()) if (o.optString("d").equals("enviar")) l.add(o);
        return l;
    }

    // ---------- decidir ----------

    public synchronized JSONObject muda(String id, Object... pares) throws IOException, JSONException {
        JSONObject o = diario.pega(id);
        if (o == null) return null;
        JSONObject n = com(o, pares);
        diario.poe(n);
        return n;
    }

    private static JSONObject com(JSONObject o, Object... pares) throws JSONException {
        JSONObject n = new JSONObject(o.toString());
        for (int i = 0; i + 1 < pares.length; i += 2) n.put((String) pares[i], pares[i + 1]);
        return n;
    }

    public synchronized void decide(Collection<String> ids, String d, boolean tirar) throws IOException, JSONException {
        List<JSONObject> l = new ArrayList<>();
        for (String id : ids) {
            JSONObject o = diario.pega(id);
            if (o != null) l.add(com(o, "d", d, "tirar", tirar));
        }
        diario.poe(l);
    }

    /** Apaga do celular, sem mandar para a nuvem. Devolve quantos não conseguiu. */
    public synchronized int apaga(Collection<String> ids) throws IOException {
        List<String> foram = new ArrayList<>();
        int falhas = 0;
        for (String id : ids) {
            JSONObject o = diario.pega(id);
            if (o == null) continue;
            if (!arquivo(o).exists() || intacto(o) && arquivo(o).delete()) foram.add(id);
            else falhas++;
        }
        diario.tira(foram);
        return falhas;
    }

    /** A nuvem confirmou a cópia com este SHA. Só agora o arquivo pode sair do celular. */
    public synchronized void guardado(String id, String sha) throws IOException, JSONException {
        JSONObject o = diario.pega(id);
        if (o == null) return;
        if (o.optBoolean("tirar") && sha.equals(o.optString("sha")) && intacto(o) && arquivo(o).delete()) diario.tira(id);
        else muda(id, "d", "guardado");
    }
}
