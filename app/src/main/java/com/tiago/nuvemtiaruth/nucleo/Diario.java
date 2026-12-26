package com.tiago.nuvemtiaruth.nucleo;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tabela pequena guardada em um arquivo de linhas JSON. Cada mudança é uma linha nova no fim, então
 * uma queda de energia estraga no máximo a última linha, nunca o que já estava gravado.
 */
public final class Diario {
    private final File arquivo;
    private final Map<String, JSONObject> itens = new LinkedHashMap<>();
    private int linhas;

    public Diario(File arquivo) throws IOException {
        this.arquivo = arquivo;
        File novo = new File(arquivo.getPath() + ".novo");
        if (!arquivo.exists() && novo.exists()) novo.renameTo(arquivo);
        if (arquivo.exists()) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(arquivo), StandardCharsets.UTF_8))) {
                for (String l; (l = r.readLine()) != null; ) {
                    linhas++;
                    try {
                        JSONObject o = new JSONObject(l);
                        String id = o.getString("id");
                        if (o.optBoolean("sai")) itens.remove(id);
                        else itens.put(id, o);
                    } catch (JSONException cortada) {
                        // linha interrompida por falta de energia
                    }
                }
            }
        }
        if (linhas > 200 && linhas > itens.size() * 2) compacta();
    }

    public synchronized JSONObject pega(String id) {
        return itens.get(id);
    }

    public synchronized JSONObject[] todos() {
        return itens.values().toArray(new JSONObject[0]);
    }

    public synchronized void poe(JSONObject o) throws IOException {
        escreve(o.toString());
        itens.put(o.optString("id"), o);
        linhas++;
    }

    /** Muitas mudanças de uma vez, com uma gravação só. */
    public synchronized void poe(List<JSONObject> varios) throws IOException {
        if (varios.isEmpty()) return;
        StringBuilder s = new StringBuilder();
        for (JSONObject o : varios) s.append(s.length() > 0 ? "\n" : "").append(o);
        escreve(s.toString());
        for (JSONObject o : varios) itens.put(o.optString("id"), o);
        linhas += varios.size();
    }

    public synchronized void tira(Collection<String> ids) throws IOException {
        StringBuilder s = new StringBuilder();
        for (String id : ids) if (itens.remove(id) != null) {
            s.append(s.length() > 0 ? "\n" : "").append(fora(id));
            linhas++;
        }
        if (s.length() > 0) escreve(s.toString());
    }

    private static JSONObject fora(String id) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("sai", true);
        return new JSONObject(m);
    }

    public synchronized void tira(String id) throws IOException {
        tira(Collections.singleton(id));
    }

    private void escreve(String o) throws IOException {
        arquivo.getParentFile().mkdirs();
        boolean emenda = linhas > 0 && !terminaEmLinha();
        try (FileOutputStream f = new FileOutputStream(arquivo, true)) {
            f.write(((emenda ? "\n" : "") + o + "\n").getBytes(StandardCharsets.UTF_8));
            f.getFD().sync();
        }
    }

    private boolean terminaEmLinha() throws IOException {
        try (java.io.RandomAccessFile r = new java.io.RandomAccessFile(arquivo, "r")) {
            if (r.length() == 0) return true;
            r.seek(r.length() - 1);
            return r.read() == '\n';
        }
    }

    private void compacta() throws IOException {
        File novo = new File(arquivo.getPath() + ".novo");
        try (FileOutputStream f = new FileOutputStream(novo)) {
            for (JSONObject o : itens.values()) f.write((o + "\n").getBytes(StandardCharsets.UTF_8));
            f.getFD().sync();
        }
        if (!novo.renameTo(arquivo)) {
            // alguns cartões não trocam por cima
            if (arquivo.delete() && !novo.renameTo(arquivo)) throw new IOException("não consegui gravar o índice");
        }
        linhas = itens.size();
    }
}
